#!/usr/bin/env python3
# Copyright (c) 2026 Splatgames.de Software and Contributors
# Licensed under the Apache License, Version 2.0. See LICENSE.
"""Build, assemble, and verify the self-contained Writerside site.

Usage:
  build-site.py [--out DIR] [--keep] [--lock-wait SECONDS]
  build-site.py --self-test

The command exits with 0 after a clean site, 1 after a gate failure, and 2 for malformed arguments or inputs.
"""
from __future__ import annotations

import argparse
from contextlib import redirect_stderr
import fcntl
from functools import partial
from html import escape, unescape
from html.parser import HTMLParser
import io
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import signal
import subprocess
import sys
import tempfile
import time
from urllib.parse import urlsplit
import xml.etree.ElementTree as ET
import zipfile

LOCK_NAME = "datafixers-writerside.lock"
LOCK_TIMEOUT_SECONDS = 900
BUILD_TIMEOUT_SECONDS = 1_500
PRODUCT = "docs/datafixers"
WEB_ARCHIVE = "webHelpDATAFIXERS2-all.zip"
SEARCH_ARCHIVE = "algolia-indexes-DATAFIXERS.zip"
ABSOLUTE_RE = re.compile(r"^[A-Za-z][A-Za-z0-9+.-]*:|^//")
CSS_URL_RE = re.compile(r"url\(\s*(['\"]?)(.*?)\1\s*\)", re.IGNORECASE | re.DOTALL)
CSP_NAME = "Content-Security-Policy"
DNS_PREFETCH_NAME = "x-dns-prefetch-control"
FORBIDDEN_CONFIG_KEYS = {
    "searchAlgoliaId", "searchAlgoliaApiKey", "searchAlgoliaIndexName", "feedbackUrl", "versionsService",
}
BASE_RE = re.compile(r"https://[A-Za-z0-9.-]+(?:/[A-Za-z0-9._-]+)*")
SITE_NAME = "Aether Datafixers"
# The names a robots directive can have: the general one, or that of a crawler such as googlebot or googlebot-news.
ROBOTS_NAME_RE = re.compile(r"robots|[a-z-]*bot(?:-[a-z]+)?", re.IGNORECASE)
STRUCTURED_DATA_CONTEXT = "http://schema.org"
LANDING_PAGE = "index.html"
START_PAGE = "home.html"
LANDING_REFRESH = f"0; url={START_PAGE}"
DESCRIPTION_LENGTH = (70, 160)
SITEMAP_NAMESPACE = {"s": "http://www.sitemaps.org/schemas/sitemap/0.9"}
FONT_SUFFIXES = {".ttf", ".otf", ".woff", ".woff2", ".eot"}


class BuildInterrupted(Exception):
    """Signal the bounded build cleanup path after an external interruption."""


class SiteHtml(HTMLParser):
    """Collect the security-relevant structure of one built HTML file."""

    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self.tags: list[tuple[str, dict[str, str | None]]] = []
        self.csp_values: list[str] = []
        self.dns_prefetch_values: list[str] = []
        self.robots: list[str] = []
        self.titles: list[str] = []
        self.headings: list[str] = []
        self.structured_data: list[str] = []
        self.anchors: list[str] = []
        self.style_blocks: list[str] = []
        self._open_tags: list[str] = []

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        values = dict(attrs)
        lowered = tag.lower()
        self._open_tags.append(lowered)
        self.tags.append((lowered, values))
        if lowered == "meta" and (values.get("http-equiv") or "").lower() == CSP_NAME.lower():
            self.csp_values.append(values.get("content") or "")
        if lowered == "meta" and (values.get("http-equiv") or "").lower() == DNS_PREFETCH_NAME:
            self.dns_prefetch_values.append(values.get("content") or "")
        if lowered == "meta" and ROBOTS_NAME_RE.fullmatch((values.get("name") or "").strip()):
            self.robots.append(values.get("content") or "")
        if lowered == "title" and "head" in self._open_tags:
            self.titles.append("")
        if lowered == "h2":
            self.headings.append("")
        if lowered == "script" and (values.get("type") or "").lower() == "application/ld+json":
            self.structured_data.append("")
        if lowered == "a" and values.get("href") is not None:
            self.anchors.append(values["href"] or "")

    def handle_startendtag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        self.tags.append((tag.lower(), dict(attrs)))

    def handle_endtag(self, tag: str) -> None:
        lowered = tag.lower()
        for index in range(len(self._open_tags) - 1, -1, -1):
            if self._open_tags[index] == lowered:
                del self._open_tags[index:]
                break

    def named_metadata(self, name: str) -> list[str]:
        """Return the contents of every meta element with this name or property."""
        return [
            values.get("content") or "" for tag, values in self.tags
            if tag == "meta" and name in {(values.get("name") or "").lower(), (values.get("property") or "").lower()}
        ]

    def canonical_addresses(self) -> list[str]:
        """Return the targets of every canonical link."""
        return [
            values.get("href") or "" for tag, values in self.tags
            if tag == "link" and (values.get("rel") or "").lower() == "canonical"
        ]

    def refresh_targets(self) -> list[str]:
        """Return the contents of every meta refresh."""
        return [
            values.get("content") or "" for tag, values in self.tags
            if tag == "meta" and (values.get("http-equiv") or "").lower() == "refresh"
        ]

    def handle_data(self, data: str) -> None:
        if not self._open_tags:
            return
        if self._open_tags[-1] == "style":
            self.style_blocks.append(data)
        if self._open_tags[-1] == "title" and "head" in self._open_tags:
            self.titles[-1] += data
        if self._open_tags[-1] == "h2":
            self.headings[-1] += data
        if self._open_tags[-1] == "script" and (self.tags[-1][1].get("type") or "").lower() == "application/ld+json":
            self.structured_data[-1] += data


def repository_root() -> Path:
    """Return the repository root containing this script."""
    return Path(__file__).resolve().parents[2]


def fail(message: str, log: Path | None = None) -> int:
    """Print one failure and, when available, the tail of the builder log."""
    print(f"build-site: {message}", file=sys.stderr)
    if log is not None and log.is_file():
        lines = log.read_text(encoding="utf-8", errors="replace").splitlines()
        if lines:
            print("--- builder log (last 40 lines) ---", file=sys.stderr)
            print("\n".join(lines[-40:]), file=sys.stderr)
    return 1


def acquire_lock(lock_file: object, timeout: float = LOCK_TIMEOUT_SECONDS) -> bool:
    """Acquire the machine-wide Writerside lock within the bounded wait."""
    deadline = time.monotonic() + timeout
    while True:
        try:
            fcntl.flock(lock_file, fcntl.LOCK_EX | fcntl.LOCK_NB)
            return True
        except BlockingIOError:
            if time.monotonic() >= deadline:
                return False
            time.sleep(min(2.0, max(0.0, deadline - time.monotonic())))


def find_artifact(directory: Path, name: str) -> Path | None:
    """Find one named builder artifact below an output directory."""
    matches = sorted(directory.rglob(name))
    return matches[0] if len(matches) == 1 else None


def load_json(path: Path) -> object:
    """Read one strict UTF-8 JSON file."""
    try:
        return json.loads(path.read_text(encoding="utf-8", errors="strict"))
    except (OSError, UnicodeError, json.JSONDecodeError) as error:
        raise ValueError(f"cannot read {path}: {error}") from error


def report_findings(report: Path) -> list[tuple[str, str]]:
    """Return errors for a missing or non-clean Writerside report."""
    try:
        payload = load_json(report)
    except ValueError as error:
        return [("site-report", str(error))]
    if not isinstance(payload, dict):
        return [("site-report", "report.json is not an object")]
    findings: list[tuple[str, str]] = []
    for kind, field in (("error", "testsErrors"), ("warning", "testsWarnings")):
        values = payload.get(field)
        if values != {}:
            findings.append(("site-report", f"Writerside report contains {kind}s or has the wrong shape: {values}"))
    return findings


def stop_builder_group(process: subprocess.Popen[bytes]) -> None:
    """Request builder cleanup, then reap exactly the process group if it does not exit."""
    try:
        os.killpg(process.pid, signal.SIGTERM)
    except ProcessLookupError:
        return
    try:
        process.wait(timeout=10)
        return
    except subprocess.TimeoutExpired:
        pass
    try:
        os.killpg(process.pid, signal.SIGKILL)
    except ProcessLookupError:
        return
    try:
        process.wait(timeout=10)
    except subprocess.TimeoutExpired:
        pass


def run_builder(
    root: Path,
    scratch: Path,
    builder: str,
    timeout: float = BUILD_TIMEOUT_SECONDS,
) -> tuple[int, Path, Path]:
    """Stage the module, invoke Writerside, and return status, output directory, and log."""
    source = scratch / "src"
    output = scratch / "out"
    log = scratch / "build.log"
    source.mkdir(parents=True)
    shutil.copytree(root / "docs", source / "docs")

    properties = scratch / "idea.properties"
    properties.write_text(
        "\n".join(
            (
                f"idea.system.path={scratch / 'ide/system'}",
                f"idea.config.path={scratch / 'ide/config'}",
                f"idea.plugins.path={scratch / 'ide/config/plugins'}",
                f"idea.log.path={scratch / 'ide/system/log'}",
                "",
            )
        ),
        encoding="utf-8",
    )
    environment = os.environ.copy()
    environment["IDEA_PROPERTIES"] = str(properties)
    environment["WRITERSIDE_SOURCE_DIR"] = str(source)

    try:
        with log.open("wb") as stream:
            process = subprocess.Popen(
                [builder, PRODUCT, str(output)],
                env=environment,
                stdout=stream,
                stderr=subprocess.STDOUT,
                start_new_session=True,
            )
            try:
                return_code = process.wait(timeout=timeout)
            except subprocess.TimeoutExpired:
                stop_builder_group(process)
                if process.poll() is None:
                    return fail("the killed builder process group did not exit", log), output, log
                return fail(f"the builder did not finish in {timeout:g} s", log), output, log
            except BuildInterrupted:
                stop_builder_group(process)
                raise
    except OSError as error:
        return fail(f"cannot start {builder}: {error}", log), output, log

    report = find_artifact(output, "report.json") if output.exists() else None
    archive = find_artifact(output, WEB_ARCHIVE) if output.exists() else None
    search_archive = find_artifact(output, SEARCH_ARCHIVE) if output.exists() else None
    if return_code not in (0, 255):
        return fail(f"the builder exited with status {return_code}", log), output, log
    if report is None:
        return fail("the builder did not write one report.json", log), output, log
    if archive is None:
        return fail(f"the builder did not write {WEB_ARCHIVE}", log), output, log
    if search_archive is None:
        return fail(f"the builder did not write {SEARCH_ARCHIVE}", log), output, log
    findings = report_findings(report)
    if findings:
        for _, message in findings:
            print(f"build-site: {message}", file=sys.stderr)
        return fail("the Writerside report is not clean", log), output, log
    return 0, output, log


def safe_extract(archive: Path, destination: Path) -> None:
    """Extract a zip archive after rejecting absolute and parent paths."""
    destination.mkdir(parents=True, exist_ok=False)
    with zipfile.ZipFile(archive) as zipped:
        for info in zipped.infolist():
            member = PurePosixPath(info.filename)
            if member.is_absolute() or ".." in member.parts:
                raise ValueError(f"{archive}: unsafe member {info.filename!r}")
        zipped.extractall(destination)


def search_records(archive: Path) -> list[dict[str, object]]:
    """Read every Algolia record from the builder archive."""
    records: list[dict[str, object]] = []
    required = {"objectID", "url", "pageTitle", "mainTitle", "breadcrumbs", "parent", "content"}
    with zipfile.ZipFile(archive) as zipped:
        for name in sorted(zipped.namelist()):
            if not name.endswith(".json"):
                continue
            try:
                value = json.loads(zipped.read(name).decode("utf-8", errors="strict"))
            except (UnicodeError, json.JSONDecodeError) as error:
                raise ValueError(f"{archive}:{name}: invalid JSON: {error}") from error
            candidates = value if isinstance(value, list) else [value]
            for candidate in candidates:
                if not isinstance(candidate, dict) or not required.issubset(candidate):
                    missing = sorted(required - set(candidate) if isinstance(candidate, dict) else required)
                    raise ValueError(f"{archive}:{name}: search record lacks fields {missing}")
                records.append(candidate)
    if not records:
        raise ValueError(f"{archive}: contains no search records")
    return records


def clean_search_text(content: str) -> str:
    """Remove diagram sources and builder markup from searchable text."""
    without_diagrams = re.sub(r"@startuml.*?@enduml", " ", content, flags=re.DOTALL | re.IGNORECASE)
    without_bold = re.sub(r"</?b>", "", without_diagrams, flags=re.IGNORECASE)
    return re.sub(r"\s+", " ", unescape(without_bold)).strip()


def build_search_index(archive: Path) -> list[dict[str, str]]:
    """Convert builder search records to the compact browser index."""
    converted: list[tuple[str, bool, str, dict[str, str]]] = []
    for record in search_records(archive):
        source_url = str(record["url"])
        url = source_url.rsplit("/", 1)[-1]
        page_file = url.split("#", 1)[0]
        title = str(record["pageTitle"])
        main_title = str(record["mainTitle"])
        if "#" not in url and title != main_title:
            title = main_title
        item = {
            "id": str(record["objectID"]),
            "url": url,
            "title": title,
            "page": main_title,
            "crumbs": str(record["breadcrumbs"]).replace("///", " / "),
            "parent": str(record["parent"]),
            "text": clean_search_text(str(record["content"])),
        }
        converted.append((page_file, "#" in url, url, item))
    converted.sort(key=lambda entry: (entry[0], entry[1], entry[2]))
    return [entry[3] for entry in converted]


def write_search_index(site: Path, archive: Path) -> None:
    """Write the deterministic compact search index into the bundle."""
    target = site / "static/search-index.json"
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(
        json.dumps(build_search_index(archive), ensure_ascii=False, separators=(",", ":")) + "\n",
        encoding="utf-8",
        newline="\n",
    )


def published_base(root: Path) -> str:
    """Return the address the site is published at; the build profile is the only place that names it."""
    path = root / "docs/cfg/buildprofiles.xml"
    try:
        base = (ET.parse(path).getroot().findtext("variables/web-root") or "").strip()
    except (OSError, ET.ParseError) as error:
        raise ValueError(f"cannot read {path}: {error}") from error
    if not BASE_RE.fullmatch(base):
        raise ValueError(f"{path}: web-root must be an https address without a slash at its end, got {base!r}")
    return base


def topic_pages(site: Path) -> list[Path]:
    """Return every built topic page, which is every page at the top level except the landing page."""
    return [path for path in sorted(site.glob("*.html")) if path.name != LANDING_PAGE]


def replace_expected(text: str, old: str, new: str, count: int, name: str) -> str:
    """Replace text of the builder, and fail when a new builder version writes something else."""
    if text.count(old) != count:
        raise ValueError(f"{name}: expected {old!r} {count} times, found {text.count(old)}")
    return text.replace(old, new)


def hub_groups(value: object, title: str = "") -> list[tuple[str, list[tuple[str, str, str]]]]:
    """Return the groups of a hub page in their order: the title, and address, title and description of every link."""
    if isinstance(value, list):
        links = [
            (str(item["url"]), str(item.get("title") or ""), str(item.get("description") or ""))
            for item in value if isinstance(item, dict) and "url" in item
        ]
        nested = [
            group for item in value if not (isinstance(item, dict) and "url" in item) for group in hub_groups(item, title)
        ]
        return ([(title, links)] if links else []) + nested
    if isinstance(value, dict):
        own_title = str(value.get("title") or "")
        return [group for item in value.values() for group in hub_groups(item, own_title)]
    return []


def hub_data(site: Path, page: SiteHtml) -> dict[str, object] | None:
    """Return the data a hub page draws its cards from, or nothing for every other page."""
    names = [values.get("data-topic") for tag, values in page.tags if tag == "body" and values.get("data-topic")]
    if not names:
        return None
    data = load_json(site / str(names[0]))
    if not isinstance(data, dict):
        raise ValueError(f"{names[0]} is not an object")
    for field in ("title", "subtitle"):
        if not isinstance(data.get(field), str) or not data[field]:
            raise ValueError(f"{names[0]} has no {field}")
    return data


def card_groups(data: dict[str, object]) -> list[tuple[str, list[tuple[str, str, str]]]]:
    """Return the groups of a hub page; the title of the page itself is the title of none of them."""
    return hub_groups(list(data.values()))


def static_hub_text(data: dict[str, object]) -> str:
    """Return the text and the links of a hub page for readers without scripts; a script draws the cards."""
    groups: list[str] = []
    for group_title, links in card_groups(data):
        heading = f"<h2>{escape(group_title)}</h2>" if group_title else ""
        items = "".join(
            f'<li><a href="{escape(url)}">{escape(title)}</a>{": " if description else ""}{escape(description)}</li>'
            for url, title, description in links
        )
        groups.append(f"{heading}<ul>{items}</ul>")
    return (
        f'<noscript><h1>{escape(str(data["title"]))}</h1><p>{escape(str(data["subtitle"]))}</p>'
        f'{"".join(groups)}</noscript>'
    )


def finish_metadata(site: Path, base: str) -> None:
    """Correct the page addresses, repeat the description for shared links, and drop the empty metadata.

    The builder puts the instance path and the version between the web root and the file name, where nothing is
    published. It writes the description into one element and leaves the copies for shared links empty. Only the head
    is changed, because the text of a page can quote the same markup. A hub page also gets its text without scripts.
    """
    version_prefix = re.compile(re.escape(base) + r"//[^/\s\"<]+/")
    sitemap = site / "sitemap.xml"
    sitemap.write_text(
        version_prefix.sub(base + "/", sitemap.read_text(encoding="utf-8")), encoding="utf-8", newline="\n",
    )
    for path in topic_pages(site):
        text = version_prefix.sub(base + "/", path.read_text(encoding="utf-8"))
        parsed = parse_html(path)
        descriptions = parsed.named_metadata("description")
        if len(descriptions) != 1:
            raise ValueError(f"{path.name}: expected one description, found {len(descriptions)}")
        # A description that is wrapped in the topic keeps its line break and indentation in the page.
        description = " ".join(descriptions[0].split())
        attribute = escape(description, quote=True)
        head, head_end, body = text.partition("</head>")
        head, described = re.subn(
            r'<meta name="description" content="[^"]*">',
            lambda _: f'<meta name="description" content="{attribute}">', head,
        )
        if described != 1:
            raise ValueError(f"{path.name}: the description element has an unexpected form")
        data = json.dumps(description, ensure_ascii=False).replace("<", "\\u003c")
        for old, new in (
            ('<meta property="og:description" content="">', f'<meta property="og:description" content="{attribute}">'),
            ('<meta name="twitter:description" content="">', f'<meta name="twitter:description" content="{attribute}">'),
            ('"description": "",', f'"description": {data},'),
            # The site has no preview image, so a shared link uses the small card, and nothing names an empty image.
            ('"summary_large_image"', '"summary"'),
            ('<meta property="og:site_name" content="Aether Datafixers Help">',
             f'<meta property="og:site_name" content="{SITE_NAME}">'),
            ('    "@type": "WebSite",\n', f'    "@context": "{STRUCTURED_DATA_CONTEXT}",\n    "@type": "WebSite",\n'),
            ('    "name": "Aether Datafixers Help"\n', f'    "name": "{SITE_NAME}"\n'),
            ('    "image": "",\n', ""),
            ('<meta name="image" content="">', ""),
            ('<meta property="og:image" content="">', ""),
            ('<meta name="twitter:image:src" content="">', ""),
            ('<meta name="twitter:site" content="">', ""),
            ('<meta name="twitter:creator" content="">', ""),
        ):
            head = replace_expected(head, old, new, 1, path.name)
        hub = hub_data(site, parsed)
        if hub is not None:
            body = replace_expected(body, "</body>", static_hub_text(hub) + "</body>", 1, path.name)
        path.write_text(head + head_end + body, encoding="utf-8", newline="\n")


def patch_vendor_files(site: Path, csp_tag: str, base: str) -> None:
    """Remove unused vendor files, the external CSS URL, and the scripted redirect."""
    app_css = site / "frontend/app.css"
    css = app_css.read_text(encoding="utf-8")
    external = "url(https://resources.jetbrains.com/help/img/grazie-browser-extension/grazie_logo.png)"
    if css.count(external) != 1:
        raise ValueError("frontend/app.css does not contain exactly one expected Grazie URL")
    css = css.replace(external, "none")
    if re.search(r"url\(\s*['\"]?(?:https?:|//)", css, flags=re.IGNORECASE):
        raise ValueError("frontend/app.css still contains an absolute URL")
    app_css.write_text(css, encoding="utf-8", newline="\n")

    removed = ("frontend/preview.css", "frontend/preview.js", "frontend/index.html")
    searchable = [
        path for path in site.rglob("*")
        if path.is_file() and path.suffix.lower() in {".html", ".js", ".css"}
        and path.relative_to(site).as_posix() not in removed
    ]
    reference_tokens = {
        "frontend/preview.css": ("preview.css",),
        "frontend/preview.js": ("preview.js",),
        "frontend/index.html": ("frontend/index.html",),
    }
    for relative, tokens in reference_tokens.items():
        for path in searchable:
            text = path.read_text(encoding="utf-8", errors="replace")
            if any(token in text for token in tokens):
                raise ValueError(f"{path.relative_to(site)} references removed vendor file {relative}")
    for relative in removed:
        target = site / relative
        if target.is_file():
            target.unlink()

    landing = (
        "<!doctype html>\n<html lang=\"en-US\"><head><meta charset=\"utf-8\">\n"
        + csp_tag + "\n"
        + "<title>Aether Datafixers documentation</title>\n"
        + f'<link rel="canonical" href="{base}/{START_PAGE}">\n'
        + f'<meta http-equiv="refresh" content="{LANDING_REFRESH}">\n'
        + f'</head><body><a href="{START_PAGE}">Open Aether Datafixers documentation</a></body></html>\n'
    )
    (site / LANDING_PAGE).write_text(landing, encoding="utf-8", newline="\n")


def parse_html(path: Path) -> SiteHtml:
    """Parse one HTML file for site checks."""
    parser = SiteHtml()
    parser.feed(path.read_text(encoding="utf-8", errors="strict"))
    parser.close()
    return parser


def expected_page_files(root: Path) -> set[str]:
    """Read HTML names required by done and generated inventory rows."""
    path = root / "build-config/docsite/PAGES.tsv"
    lines = path.read_text(encoding="utf-8").splitlines()
    if not lines:
        raise ValueError(f"{path}: empty inventory")
    columns = lines[0].split("\t")
    required = {"file", "state"}
    if not required.issubset(columns):
        raise ValueError(f"{path}: missing file or state column")
    files: set[str] = set()
    for line_number, line in enumerate(lines[1:], start=2):
        if not line:
            continue
        cells = line.split("\t")
        if len(cells) != len(columns):
            raise ValueError(f"{path}:{line_number}: wrong column count")
        row = dict(zip(columns, cells, strict=True))
        if row["state"] in {"done", "generated"}:
            files.add(Path(row["file"]).with_suffix(".html").name)
    return files


def check_csp(site: Path, expected: str) -> list[tuple[str, str]]:
    """Check exactly one expected CSP meta element in every page."""
    findings: list[tuple[str, str]] = []
    for path in sorted(site.rglob("*.html")):
        parsed = parse_html(path)
        if parsed.csp_values != [expected]:
            findings.append(("site-csp", f"{path.relative_to(site)} has CSP values {parsed.csp_values!r}"))
    return findings


def check_dns_prefetch(site: Path) -> list[tuple[str, str]]:
    """Require browsers to leave external-link DNS resolution until a click."""
    findings: list[tuple[str, str]] = []
    for path in sorted(site.rglob("*.html")):
        values = parse_html(path).dns_prefetch_values
        if values != ["off"]:
            findings.append(("site-dns-prefetch", f"{path.relative_to(site)} has DNS-prefetch values {values!r}"))
    return findings


def check_origin_html(site: Path, base: str) -> list[tuple[str, str]]:
    """Reject active HTML and inline CSS that can leave the bundle or run inline."""
    findings: list[tuple[str, str]] = []
    remote_attributes = {"src", "srcset", "poster", "data", "action"}
    banned_tags = {"iframe", "object", "embed", "base"}
    for path in sorted(site.rglob("*.html")):
        parsed = parse_html(path)
        relative = path.relative_to(site)
        for tag, attrs in parsed.tags:
            if tag in banned_tags:
                findings.append(("site-origin-html", f"{relative} contains <{tag}>"))
            for name in attrs:
                if name.lower().startswith("on"):
                    findings.append(("site-origin-html", f"{relative} contains event attribute {name}"))
            for name in remote_attributes:
                value = attrs.get(name)
                if not value:
                    continue
                values = [value]
                if name == "srcset":
                    values = [candidate.strip().split(None, 1)[0] for candidate in value.split(",") if candidate.strip()]
                if any(ABSOLUTE_RE.match(candidate.strip()) for candidate in values):
                    findings.append(("site-origin-html", f"{relative} has absolute {name}={value!r}"))
            for name in ("href", "xlink:href"):
                value = attrs.get(name)
                # A canonical link is a statement about the page; no browser loads it.
                if tag == "link" and (attrs.get("rel") or "").lower() == "canonical" and (value or "").startswith(base + "/"):
                    continue
                if value and (name == "xlink:href" or tag in {"link", "image"}) and ABSOLUTE_RE.match(value.strip()):
                    findings.append(("site-origin-html", f"{relative} has absolute {name}={value!r}"))
            if (
                tag == "meta" and (attrs.get("http-equiv") or "").lower() == "refresh"
                and (relative.as_posix() != LANDING_PAGE or attrs.get("content") != LANDING_REFRESH)
            ):
                findings.append(("site-origin-html", f"{relative} contains meta refresh"))
            if tag == "script" and not attrs.get("src"):
                script_type = (attrs.get("type") or "").lower()
                if script_type not in {"application/json", "application/ld+json"}:
                    findings.append(("site-origin-html", f"{relative} contains inline executable script"))
            style = attrs.get("style") or ""
            if any(ABSOLUTE_RE.match(match.group(2).strip()) for match in CSS_URL_RE.finditer(style)):
                findings.append(("site-origin-html", f"{relative} has an absolute URL in a style attribute"))
        for style in parsed.style_blocks:
            if any(ABSOLUTE_RE.match(match.group(2).strip()) for match in CSS_URL_RE.finditer(style)):
                findings.append(("site-origin-html", f"{relative} has an absolute URL in an inline style block"))
    return findings


def check_links(site: Path, allowed_hosts: set[str]) -> list[tuple[str, str]]:
    """Allow only listed hosts in external anchor links."""
    findings: list[tuple[str, str]] = []
    for path in sorted(site.rglob("*.html")):
        for href in parse_html(path).anchors:
            href = href.strip()
            if not ABSOLUTE_RE.match(href):
                continue
            parsed = urlsplit(href)
            if parsed.hostname not in allowed_hosts:
                findings.append(("site-links", f"{path.relative_to(site)} links to unlisted host {parsed.hostname!r}"))
    return findings


def check_css(site: Path) -> list[tuple[str, str]]:
    """Check CSS imports and every local URL target."""
    findings: list[tuple[str, str]] = []
    for path in sorted(site.rglob("*.css")):
        text = path.read_text(encoding="utf-8", errors="strict")
        relative = path.relative_to(site)
        if re.search(r"@import\b", text, flags=re.IGNORECASE):
            findings.append(("site-origin-css", f"{relative} contains @import"))
        for match in CSS_URL_RE.finditer(text):
            value = match.group(2).strip()
            if value.startswith("data:") or value.startswith(("#", "%23")):
                continue
            if ABSOLUTE_RE.match(value):
                findings.append(("site-origin-css", f"{relative} contains absolute URL {value!r}"))
                continue
            target = (path.parent / value.split("?", 1)[0].split("#", 1)[0]).resolve()
            try:
                target.relative_to(site.resolve())
            except ValueError:
                findings.append(("site-origin-css", f"{relative} URL escapes the bundle: {value!r}"))
                continue
            if not target.exists():
                findings.append(("site-origin-css", f"{relative} URL target is missing: {value!r}"))
    return findings


def check_fonts(site: Path) -> list[tuple[str, str]]:
    """Check the exact bundled font set and @font-face targets."""
    findings: list[tuple[str, str]] = []
    fonts = {
        path.relative_to(site).as_posix()
        for path in site.rglob("*")
        if path.is_file() and path.suffix.lower() in FONT_SUFFIXES
    }
    if len(fonts) != 18 or any(not re.fullmatch(r"frontend/Montserrat-.*\.ttf", font) for font in fonts):
        findings.append(("site-fonts", f"unexpected font set: {sorted(fonts)}"))
    referenced: set[str] = set()
    for css in site.rglob("*.css"):
        text = css.read_text(encoding="utf-8", errors="strict")
        for match in CSS_URL_RE.finditer(text):
            value = match.group(2).strip().split("?", 1)[0].split("#", 1)[0]
            if Path(value).suffix.lower() in FONT_SUFFIXES and not ABSOLUTE_RE.match(value):
                target = (css.parent / value).resolve()
                try:
                    referenced.add(target.relative_to(site.resolve()).as_posix())
                except ValueError:
                    findings.append(("site-fonts", f"font URL escapes bundle in {css.relative_to(site)}: {value}"))
    if referenced != fonts:
        findings.append(("site-fonts", f"font references differ: files={sorted(fonts)}, refs={sorted(referenced)}"))
    return findings


def check_config(site: Path) -> list[tuple[str, str]]:
    """Check privacy and search fields in the generated front-end configuration."""
    path = site / "config.json"
    try:
        config = load_json(path)
    except ValueError as error:
        return [("site-config", str(error))]
    if not isinstance(config, dict):
        return [("site-config", "config.json is not an object")]
    expected = {
        "productId": "",
        "feedbackWidget": False,
        "searchService": "custom",
        "searchServiceUrl": "datafixers-search",
    }
    findings = [
        ("site-config", f"config.json {key} is {config.get(key)!r}, expected {value!r}")
        for key, value in expected.items()
        if config.get(key) != value
    ]
    for key in FORBIDDEN_CONFIG_KEYS:
        if key in config:
            findings.append(("site-config", f"config.json contains forbidden key {key}"))
    return findings


def check_robots(site: Path) -> list[tuple[str, str]]:
    """Reject every robots directive that keeps a page out of search results."""
    findings: list[tuple[str, str]] = []
    for path in sorted(site.rglob("*.html")):
        directives = {part.strip().lower() for value in parse_html(path).robots for part in value.split(",")}
        if directives & {"noindex", "none"}:
            findings.append(("site-robots", f"{path.relative_to(site)} keeps search engines out: {sorted(directives)}"))
    return findings


def check_descriptions(site: Path) -> list[tuple[str, str]]:
    """Require one description per topic page, of a useful length, unique, and the same for shared links."""
    findings: list[tuple[str, str]] = []
    shortest, longest = DESCRIPTION_LENGTH
    seen: dict[str, str] = {}
    for path in topic_pages(site):
        parsed = parse_html(path)
        values = parsed.named_metadata("description")
        if len(values) != 1 or not shortest <= len(values[0]) <= longest:
            findings.append(("site-description", f"{path.name} needs one description of {shortest} to {longest} characters: {values}"))
            continue
        if values[0] != " ".join(values[0].split()):
            findings.append(("site-description", f"{path.name} has a description with line breaks or repeated spaces"))
        if values[0] in seen:
            findings.append(("site-description", f"{path.name} has the description of {seen[values[0]]}"))
        seen.setdefault(values[0], path.name)
        for name in ("og:description", "twitter:description"):
            if parsed.named_metadata(name) != values:
                findings.append(("site-description", f"{path.name} has another {name}"))
        for tag, attrs in parsed.tags:
            if tag == "meta" and "content" in attrs and not attrs["content"]:
                findings.append(("site-description", f"{path.name} has an empty meta element {attrs}"))
    return findings


def check_titles(site: Path) -> list[tuple[str, str]]:
    """Require one title per topic page, the same for shared links, and the name of the site."""
    findings: list[tuple[str, str]] = []
    for path in topic_pages(site):
        parsed = parse_html(path)
        if len(parsed.titles) != 1 or not parsed.titles[0].strip():
            findings.append(("site-title", f"{path.name} needs one title that is not empty: {parsed.titles}"))
        for name, expected in (
            ("og:title", parsed.titles), ("twitter:title", parsed.titles), ("og:site_name", [SITE_NAME]),
        ):
            if parsed.named_metadata(name) != expected:
                findings.append((
                    "site-title", f"{path.name} has {name} {parsed.named_metadata(name)}, expected {expected}",
                ))
    return findings


def check_structured_data(site: Path, base: str) -> list[tuple[str, str]]:
    """Require the two schema.org blocks of every topic page, for the page and for the site, with exact values."""
    findings: list[tuple[str, str]] = []
    for path in topic_pages(site):
        parsed = parse_html(path)
        expected = [
            {
                "@context": STRUCTURED_DATA_CONTEXT, "@type": "WebPage",
                "@id": f"{base}/{path.name}#webpage", "url": f"{base}/{path.name}",
                "name": "".join(parsed.titles), "description": "".join(parsed.named_metadata("description")),
                "inLanguage": "en-US",
            },
            {
                "@context": STRUCTURED_DATA_CONTEXT, "@type": "WebSite",
                "@id": f"{base}/#website", "url": f"{base}/", "name": SITE_NAME,
            },
        ]
        try:
            actual = [json.loads(block) for block in parsed.structured_data]
        except json.JSONDecodeError as error:
            findings.append(("site-structured-data", f"{path.name} has structured data that is not JSON: {error}"))
            continue
        if actual != expected:
            findings.append(("site-structured-data", f"{path.name} has {actual}, expected {expected}"))
    return findings


def check_hub_text(site: Path) -> list[tuple[str, str]]:
    """Require every link and group title of a hub page in the page itself, where it can be read without running a script."""
    findings: list[tuple[str, str]] = []
    for path in topic_pages(site):
        parsed = parse_html(path)
        try:
            data = hub_data(site, parsed)
        except ValueError as error:
            findings.append(("site-hub-text", f"{path.name}: {error}"))
            continue
        groups = card_groups(data) if data is not None else []
        missing = sorted({url for _, links in groups for url, _, _ in links} - set(parsed.anchors))
        missing += sorted({title for title, _ in groups if title} - set(parsed.headings))
        if missing:
            findings.append(("site-hub-text", f"{path.name} shows links or group titles only with a script: {missing}"))
    return findings


def check_addresses(site: Path, base: str) -> list[tuple[str, str]]:
    """Require the published address of each page as its canonical link and its shared address."""
    findings: list[tuple[str, str]] = []
    for path in topic_pages(site):
        parsed = parse_html(path)
        expected = [f"{base}/{path.name}"]
        for name, values in (
            ("canonical link", parsed.canonical_addresses()), ("og:url", parsed.named_metadata("og:url")),
        ):
            if values != expected:
                findings.append(("site-address", f"{path.name} has {name} {values}, expected {expected}"))
        if f"{base}//" in path.read_text(encoding="utf-8"):
            findings.append(("site-address", f"{path.name} holds an address with an empty path segment"))
    return findings


def check_sitemap(site: Path, base: str) -> list[tuple[str, str]]:
    """Require a sitemap that lists the published address of every topic page once, and nothing else."""
    try:
        sitemap = ET.parse(site / "sitemap.xml").getroot()
    except (OSError, ET.ParseError) as error:
        return [("site-sitemap", f"cannot read sitemap.xml: {error}")]
    actual = sorted((element.text or "").strip() for element in sitemap.findall("s:url/s:loc", SITEMAP_NAMESPACE))
    expected = sorted(f"{base}/{path.name}" for path in topic_pages(site))
    if actual != expected:
        difference = sorted(set(actual) ^ set(expected)) or "repeated addresses"
        return [("site-sitemap", f"sitemap.xml differs from the topic pages: {difference}")]
    return []


def check_landing(site: Path, base: str) -> list[tuple[str, str]]:
    """Require a landing page that leads to the start page at once, without a script, and keeps the link."""
    path = site / LANDING_PAGE
    if not path.is_file():
        return [("site-landing", f"{LANDING_PAGE} is missing")]
    parsed = parse_html(path)
    if (
        parsed.refresh_targets() != [LANDING_REFRESH]
        or parsed.canonical_addresses() != [f"{base}/{START_PAGE}"]
        or parsed.anchors != [START_PAGE]
        or any(tag == "script" for tag, _ in parsed.tags)
    ):
        return [("site-landing", f"{LANDING_PAGE} does not lead to {START_PAGE}")]
    return []


def check_search(root: Path, site: Path, cases: Path | None = None) -> list[tuple[str, str]]:
    """Run the shipped matching logic under Node against the assembled index, with the real search cases by default."""
    node = shutil.which("node")
    if node is None:
        return [("site-search", "node is required for the search test")]
    command = [node, str(root / "build-config/docsite/search-test.js"), str(site / "static/search-index.json")]
    if cases is not None:
        command.append(str(cases))
    try:
        completed = subprocess.run(
            command,
            cwd=root,
            capture_output=True,
            text=True,
            timeout=60,
            check=False,
        )
    except subprocess.TimeoutExpired:
        return [("site-search", "search test did not finish in 60 s")]
    if completed.returncode != 0:
        output = (completed.stdout + completed.stderr).strip()
        return [("site-search", f"search test failed: {output}")]
    # A page that exists but ranks low for its query is a question for the writers, not a broken site.
    for line in completed.stdout.splitlines():
        if ": warning: " in line and cases is None:
            print(line)
    return []


def check_pages(site: Path, required: set[str]) -> list[tuple[str, str]]:
    """Require every completed inventory page in the bundle."""
    missing = sorted(name for name in required if not (site / name).is_file())
    return [("site-pages", f"missing completed page {name}") for name in missing]


def run_site_checks(
    root: Path,
    site: Path,
    report: Path,
    csp_content: str,
    required_pages: set[str] | None = None,
    include_search: bool = True,
    search_cases: Path | None = None,
) -> list[tuple[str, str]]:
    """Run every assembled-site check and return tagged findings."""
    base = published_base(root)
    findings = report_findings(report)
    for path in sorted(site.rglob("*.html")):
        text = path.read_text(encoding="utf-8", errors="replace")
        if any(marker in text for marker in ("Dot Executable", "Dot executable", "Cannot find Graphviz")):
            findings.append(("site-dot", f"{path.relative_to(site)} contains a diagram error"))
    findings.extend(check_csp(site, csp_content))
    findings.extend(check_dns_prefetch(site))
    findings.extend(check_origin_html(site, base))
    hosts_path = root / "build-config/docsite/link-hosts.txt"
    allowed_hosts = {
        line.strip() for line in hosts_path.read_text(encoding="utf-8").splitlines()
        if line.strip() and not line.lstrip().startswith("#")
    }
    findings.extend(check_links(site, allowed_hosts))
    findings.extend(check_css(site))
    findings.extend(check_fonts(site))
    findings.extend(check_config(site))
    findings.extend(check_robots(site))
    findings.extend(check_descriptions(site))
    findings.extend(check_titles(site))
    findings.extend(check_structured_data(site, base))
    findings.extend(check_hub_text(site))
    findings.extend(check_addresses(site, base))
    findings.extend(check_sitemap(site, base))
    findings.extend(check_landing(site, base))
    if include_search:
        findings.extend(check_search(root, site, search_cases))
    findings.extend(check_pages(site, required_pages if required_pages is not None else expected_page_files(root)))
    return findings


def csp_values(root: Path) -> tuple[str, str]:
    """Return the exact CSP tag and its content attribute."""
    path = root / "docs/cfg/head.html"
    tag = path.read_text(encoding="utf-8").strip()
    parser = SiteHtml()
    parser.feed(tag)
    if len(parser.csp_values) != 1:
        raise ValueError(f"{path}: expected exactly one CSP meta element")
    return tag, parser.csp_values[0]


def assemble_site(root: Path, output: Path, scratch: Path) -> tuple[Path, Path]:
    """Unpack, patch, index, and verify the builder output."""
    web_archive = find_artifact(output, WEB_ARCHIVE)
    search_archive = find_artifact(output, SEARCH_ARCHIVE)
    report = find_artifact(output, "report.json")
    if web_archive is None or search_archive is None or report is None:
        raise ValueError("builder output is incomplete")
    site = scratch / "site"
    safe_extract(web_archive, site)
    write_search_index(site, search_archive)
    csp_tag, csp_content = csp_values(root)
    base = published_base(root)
    finish_metadata(site, base)
    patch_vendor_files(site, csp_tag, base)
    findings = run_site_checks(root, site, report, csp_content)
    if findings:
        for check, message in findings:
            print(f"build-site: [{check}] {message}", file=sys.stderr)
        raise ValueError(f"assembled site has {len(findings)} findings")
    return site, report


def prepare_destination(destination: Path) -> None:
    """Create an absent output directory or accept an empty one."""
    if destination.exists():
        if not destination.is_dir() or any(destination.iterdir()):
            raise ValueError(f"output directory is not empty: {destination}")
    else:
        destination.mkdir(parents=True)


def self_test() -> int:
    """Exercise assembled-site checks, bounded locking, timeout, and cleanup helpers."""
    root = repository_root()
    _, csp_content = csp_values(root)
    published = published_base(root)
    with tempfile.TemporaryDirectory(prefix="docsite-build-selftest-") as temporary:
        base = Path(temporary)
        fixture_root = root / "build-config/docsite/selftest"

        def copy_fixture(source: Path, target: Path) -> None:
            # The fixtures name no published address: it stands in the build profile only.
            shutil.copytree(source, target)
            for path in (*(target / "site").glob("*.html"), target / "site/sitemap.xml"):
                path.write_text(path.read_text(encoding="utf-8").replace("@BASE@", published), encoding="utf-8")

        # The fixture site holds four pages, so it is checked with search cases of its own.
        fixture_checks = partial(run_site_checks, search_cases=fixture_root / "search-cases.tsv")
        passing = base / "site-pass"
        copy_fixture(fixture_root / "site-pass", passing)
        passing_findings = fixture_checks(
            root, passing / "site", passing / "report.json", csp_content, {"home.html"}, include_search=True,
        )
        if passing_findings:
            raise AssertionError(f"passing site fixture failed: {passing_findings}")
        # A search case that names a page the site does not hold is a finding.
        gone_cases = base / "gone-cases.tsv"
        gone_cases.write_text("query\texpected first url\nglossary\tgone.html\n", encoding="utf-8")
        strict_findings = run_site_checks(
            root, passing / "site", passing / "report.json", csp_content, {"home.html"}, search_cases=gone_cases,
        )
        if [check for check, _ in strict_findings] != ["site-search"] or "is not in the site" not in strict_findings[0][1]:
            raise AssertionError(f"a page missing from the real search cases was accepted: {strict_findings}")
        case_manifest = fixture_root / "site-cases.tsv"
        manifest_lines = case_manifest.read_text(encoding="utf-8").splitlines()
        if not manifest_lines or manifest_lines[0] != "case\texpected check":
            raise AssertionError("selftest/site-cases.tsv has an unexpected header")
        registered_cases = [tuple(line.split("\t")) for line in manifest_lines[1:] if line]
        if any(len(case) != 2 for case in registered_cases):
            raise AssertionError("selftest/site-cases.tsv has a malformed row")
        for case_name, expected in registered_cases:
            case = base / f"site-fail-{case_name}"
            copy_fixture(fixture_root / f"site-fail-{case_name}", case)
            findings = fixture_checks(
                root, case / "site", case / "report.json", csp_content, {"home.html"}, include_search=True,
            )
            actual = {check for check, _ in findings}
            if actual != {expected}:
                raise AssertionError(f"{case_name}: expected only {expected}, got {findings}")
        origin_case = base / "site-fail-origin-components"
        copy_fixture(fixture_root / "site-pass", origin_case)
        origin_page = origin_case / "site/home.html"
        origin_page.write_text(
            origin_page.read_text(encoding="utf-8").replace(
                "</body>", '<img srcset="local.png 1x, https://cdn.example.org/image.png 2x"><svg><image href="https://cdn.example.org/vector.svg"/></svg></body>'
            ),
            encoding="utf-8",
        )
        origin_findings = fixture_checks(root, origin_case / "site", origin_case / "report.json", csp_content, {"home.html"})
        if {check for check, _ in origin_findings} != {"site-origin-html"}:
            raise AssertionError(f"srcset and SVG origin checks failed: {origin_findings}")
        inline_origin = base / "site-fail-inline-origin"
        copy_fixture(fixture_root / "site-pass", inline_origin)
        inline_page = inline_origin / "site/home.html"
        inline_page.write_text(
            inline_page.read_text(encoding="utf-8").replace(
                "</head>",
                '<style>@font-face{src:url(https://fonts.example.org/font.woff2)}</style>'
                '<meta http-equiv="refresh" content="0; url=https://tracker.example.org/x"></head>',
            ).replace(
                "</body>",
                '<div style="background:url(https://tracker.example.org/pixel)"></div>'
                '<svg><image xlink:href="https://tracker.example.org/vector.svg"/></svg></body>',
            ),
            encoding="utf-8",
        )
        inline_findings = fixture_checks(root, inline_origin / "site", inline_origin / "report.json", csp_content, {"home.html"})
        if {check for check, _ in inline_findings} != {"site-origin-html"}:
            raise AssertionError(f"inline origin checks failed: {inline_findings}")
        dns_case = base / "site-fail-dns-prefetch"
        copy_fixture(fixture_root / "site-pass", dns_case)
        dns_page = dns_case / "site/home.html"
        dns_page.write_text(dns_page.read_text(encoding="utf-8").replace(' content="off">', ' content="on">', 1), encoding="utf-8")
        dns_findings = fixture_checks(root, dns_case / "site", dns_case / "report.json", csp_content, {"home.html"})
        if {check for check, _ in dns_findings} != {"site-dns-prefetch"}:
            raise AssertionError(f"DNS-prefetch check failed: {dns_findings}")
        link_case = base / "site-fail-space-link"
        copy_fixture(fixture_root / "site-pass", link_case)
        link_page = link_case / "site/home.html"
        link_page.write_text(
            link_page.read_text(encoding="utf-8").replace("</body>", '<a href=" https://evil.example.org/">outside</a></body>'),
            encoding="utf-8",
        )
        link_findings = fixture_checks(root, link_case / "site", link_case / "report.json", csp_content, {"home.html"})
        if {check for check, _ in link_findings} != {"site-links"}:
            raise AssertionError(f"space-prefixed external link was accepted: {link_findings}")

        for number, (file, old, new, expected) in enumerate((
            ("home.html", '<meta name="description"', '<meta name="other"', "site-description site-structured-data"),
            ("home.html", 'property="og:description" content="Read', 'property="og:description" content="Write', "site-description"),
            ("home.html", "</head>", '<meta property="og:image" content=""></head>', "site-description"),
            ("home.html", 'name="twitter:description" content="Read', 'name="twitter:description" content="Write', "site-description"),
            ("home.html", "<title>Sample | Aether Datafixers</title>", "<title></title>", "site-title site-structured-data"),
            ("home.html", "<title>Sample | Aether Datafixers</title>", "", "site-title site-structured-data"),
            ("home.html", "</title>", "</title><title>Second</title>", "site-title site-structured-data"),
            ("home.html", 'property="og:title" content="Sample', 'property="og:title" content="Other', "site-title"),
            ("home.html", 'name="twitter:title" content="Sample', 'name="twitter:title" content="Other', "site-title"),
            ("home.html", 'property="og:site_name" content="Aether Datafixers"', 'property="og:site_name" content="Aether Datafixers Help"', "site-title"),
            ("home.html", '"name": "Aether Datafixers"}', '"name": "Aether Datafixers Help"}', "site-structured-data"),
            ("home.html", '"name": "Sample | Aether Datafixers"', '"name": "Sample"', "site-structured-data"),
            ("home.html", '"description": "Read', '"description": "Write', "site-structured-data"),
            ("home.html", f'"url": "{published}/home.html"', f'"url": "{published}/gone.html"', "site-structured-data"),
            ("home.html", f'"@id": "{published}/home.html#webpage"', '"@id": "#webpage"', "site-structured-data"),
            ("home.html", '{"@context": "http://schema.org", "@type": "WebSite"', '{"@type": "WebSite"', "site-structured-data"),
            ("home.html", '"name": "Aether Datafixers"}', '"name": "Aether Datafixers",}', "site-structured-data"),
            ("home.html", "<body>", '<body data-topic="starting-page-home.json">', "site-hub-text"),
            ("home.html", f'rel="canonical" href="{published}/', f'rel="canonical" href="{published}/0.1.0/', "site-address"),
            ("home.html", f'og:url" content="{published}/', 'og:url" content="/', "site-address"),
            ("home.html", "</head>", '<meta name="robots" content="nofollow, NOINDEX"></head>', "site-robots"),
            ("home.html", "</head>", '<meta name="googlebot" content="noindex"></head>', "site-robots"),
            ("home.html", "</head>", '<meta name="bingbot" content="none"></head>', "site-robots"),
            ("home.html", "</head>", '<meta name="keywords" content="all, none"></head>', ""),
            ("home.html", "</head>", '<meta http-equiv="refresh" content="0; url=home.html"></head>', "site-origin-html"),
            ("sitemap.xml", "/home.html", "/gone.html", "site-sitemap"),
            ("sitemap.xml", "</urlset>", "", "site-sitemap"),
            ("sitemap.xml", "</urlset>", f"<url><loc>{published}/gone.html</loc></url></urlset>", "site-sitemap"),
            ("sitemap.xml", "</urlset>", f"<url><loc>{published}/home.html</loc></url></urlset>", "site-sitemap"),
            ("index.html", f'rel="canonical" href="{published}/home.html"', f'rel="canonical" href="{published}/gone.html"', "site-landing"),
            ("index.html", "</body>", '<script src="static/datafixers-search.js"></script></body>', "site-landing"),
            ("index.html", '<meta http-equiv="refresh" content="0; url=home.html">', "", "site-landing"),
        )):
            found_case = base / f"site-fail-findable-{number}"
            copy_fixture(fixture_root / "site-pass", found_case)
            changed = found_case / "site" / file
            before = changed.read_text(encoding="utf-8")
            if before.count(old) != 1:
                raise AssertionError(f"fixture {file} does not hold {old!r} once")
            changed.write_text(before.replace(old, new), encoding="utf-8")
            case_findings = fixture_checks(root, found_case / "site", found_case / "report.json", csp_content, {"home.html"})
            if {check for check, _ in case_findings} != set(expected.split()):
                raise AssertionError(f"{file} with {new!r}: expected only {expected}, got {case_findings}")

        sample = "Read one tested value of a sample file and see which type the reader gives to it."
        for text in ("Read one value.", f"{sample} {sample}"):
            length_case = base / f"site-fail-description-{len(text)}"
            copy_fixture(fixture_root / "site-pass", length_case)
            length_page = length_case / "site/home.html"
            length_page.write_text(length_page.read_text(encoding="utf-8").replace(sample, text), encoding="utf-8")
            length_findings = fixture_checks(root, length_case / "site", length_case / "report.json", csp_content, {"home.html"})
            if [check for check, _ in length_findings] != ["site-description"]:
                raise AssertionError(f"a description of {len(text)} characters was accepted: {length_findings}")
        untitled_case = base / "site-fail-untitled"
        copy_fixture(fixture_root / "site-pass", untitled_case)
        untitled_page = untitled_case / "site/home.html"
        untitled_page.write_text(untitled_page.read_text(encoding="utf-8").replace("Sample | Aether Datafixers", ""), encoding="utf-8")
        if [check for check, _ in check_titles(untitled_case / "site")] != ["site-title"]:
            raise AssertionError("a page whose titles are all empty was accepted")
        repeated_case = base / "site-fail-repeated-description"
        copy_fixture(fixture_root / "site-pass", repeated_case)
        for file in ("home.html", "sitemap.xml"):
            text = (repeated_case / "site" / file).read_text(encoding="utf-8")
            if file == "sitemap.xml":
                entry = f"<url><loc>{published}/home.html</loc></url>"
                text = text.replace(entry, entry + entry.replace("home.html", "second.html"))
            else:
                text, file = text.replace(f"{published}/home.html", f"{published}/second.html"), "second.html"
            (repeated_case / "site" / file).write_text(text, encoding="utf-8")
        repeated_findings = fixture_checks(root, repeated_case / "site", repeated_case / "report.json", csp_content, {"home.html"})
        if [(check, "has the description of home.html" in message) for check, message in repeated_findings] != [("site-description", True)]:
            raise AssertionError(f"a repeated description was accepted: {repeated_findings}")

        # A page as the builder writes it, whose text quotes the metadata that is corrected in the head.
        raw_case = base / "raw-metadata"
        copy_fixture(fixture_root / "raw-metadata", raw_case)
        finish_metadata(raw_case / "site", published)
        raw_findings = [
            *check_descriptions(raw_case / "site"), *check_titles(raw_case / "site"), *check_hub_text(raw_case / "site"),
            *check_structured_data(raw_case / "site", published), *check_addresses(raw_case / "site", published),
            *check_sitemap(raw_case / "site", published),
        ]
        raw_text = (raw_case / "site/hub.html").read_text(encoding="utf-8")
        if raw_findings or '<code>    "description": "",</code>' not in raw_text or "<p>Pick a sample.</p>" not in raw_text:
            raise AssertionError(f"the metadata of a built page was not finished: {raw_findings}\n{raw_text}")
        grouped = '<ul><li><a href="first.html">First &amp; last</a>: Read both.</li></ul><h2>More</h2><ul><li><a href="second.html">'
        if grouped not in raw_text:
            raise AssertionError(f"the links of a hub page are not grouped: {raw_text}")
        (raw_case / "site/hub.html").write_text(raw_text.replace("<h2>More</h2>", ""), encoding="utf-8")
        if [check for check, _ in check_hub_text(raw_case / "site")] != ["site-hub-text"]:
            raise AssertionError("a hub page without the title of a group was accepted")
        for field in ("title", "subtitle"):
            hub_json = raw_case / "site/starting-page-hub.json"
            complete = hub_json.read_text(encoding="utf-8")
            hub_json.write_text(json.dumps({**json.loads(complete), field: ""}), encoding="utf-8")
            untitled = check_hub_text(raw_case / "site")
            hub_json.write_text(complete, encoding="utf-8")
            if [message for _, message in untitled] != [f"hub.html: starting-page-hub.json has no {field}"]:
                raise AssertionError(f"hub data without a {field} was accepted: {untitled}")

        lock = base / "lock"
        with lock.open("a+b") as first, lock.open("a+b") as second:
            if not acquire_lock(first, 0.01):
                raise AssertionError("first self-test lock was not acquired")
            if acquire_lock(second, 0.05):
                raise AssertionError("second self-test lock ignored the held lock")
            fcntl.flock(first, fcntl.LOCK_UN)

        held = base / "held-lock"
        held.mkdir()
        with (held / LOCK_NAME).open("a+b") as holder:
            fcntl.flock(holder, fcntl.LOCK_EX | fcntl.LOCK_NB)
            started = time.monotonic()
            refused = subprocess.run(
                [sys.executable, str(Path(__file__).resolve()), "--lock-wait", "0"],
                env={**os.environ, "TMPDIR": str(held)}, capture_output=True, text=True, timeout=60, check=False,
            )
            if refused.returncode != 1 or LOCK_NAME not in refused.stderr or time.monotonic() - started > 30:
                raise AssertionError(f"a held lock did not fail the build at once: {refused}")

        child_pid_file = base / "builder-child.pid"
        stub = base / "slow-builder.py"
        stub.write_text(
            "#!/usr/bin/env python3\n"
            "import pathlib\nimport subprocess\nimport sys\nimport time\n"
            "child = subprocess.Popen([sys.executable, '-c', 'import time; time.sleep(30)'])\n"
            f"pathlib.Path({str(child_pid_file)!r}).write_text(str(child.pid), encoding='utf-8')\n"
            "time.sleep(30)\n",
            encoding="utf-8",
        )
        stub.chmod(0o755)
        fake_root = base / "fake-root"
        (fake_root / "docs").mkdir(parents=True)
        scratch = base / "timeout-scratch"
        scratch.mkdir()
        sentinel = subprocess.Popen(
            [sys.executable, "-c", "import time; time.sleep(5)"],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            start_new_session=True,
        )
        try:
            started = time.monotonic()
            expected_error = io.StringIO()
            with redirect_stderr(expected_error):
                status, _, _ = run_builder(fake_root, scratch, str(stub), timeout=0.1)
            if status != 1 or time.monotonic() - started > 5:
                raise AssertionError("builder timeout was not bounded")
            if not child_pid_file.is_file():
                raise AssertionError("builder child did not start before the timeout")
            child_pid = int(child_pid_file.read_text(encoding="utf-8"))
            time.sleep(0.05)
            stat = Path(f"/proc/{child_pid}/stat")
            if stat.is_file() and stat.read_text(encoding="utf-8").split()[2] != "Z":
                raise AssertionError("builder timeout left a child process running")
            if sentinel.poll() is not None:
                raise AssertionError("builder timeout touched a process outside its process group")
        finally:
            sentinel.terminate()
            sentinel.wait(timeout=5)

        failing = base / "failing-builder.py"
        failing.write_text("#!/usr/bin/env python3\nraise SystemExit(7)\n", encoding="utf-8")
        failing.chmod(0o755)
        owned_temp = base / "owned-temp"
        owned_temp.mkdir()
        environment = os.environ.copy()
        environment["TMPDIR"] = str(owned_temp)
        completed = subprocess.run(
            [sys.executable, str(Path(__file__).resolve()), "--builder", str(failing)],
            cwd=root,
            env=environment,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            timeout=30,
            check=False,
        )
        if completed.returncode != 1 or list(owned_temp.glob("datafixers-docs-*")):
            raise AssertionError("failed build left its exact scratch directory behind")
    print("build-site: self-test passed")
    return 0


def parse_args(arguments: list[str]) -> argparse.Namespace:
    """Parse command-line arguments."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, help="directory that receives site, report.json, and build.log")
    parser.add_argument("--keep", action="store_true", help="keep the exact scratch directory and print its path")
    parser.add_argument(
        "--lock-wait", type=float, default=LOCK_TIMEOUT_SECONDS, metavar="SECONDS",
        help="seconds to wait for another documentation build (default %(default)g); 0 fails at once",
    )
    parser.add_argument("--builder", default="writerside", help=argparse.SUPPRESS)
    parser.add_argument("--self-test", action="store_true", help="run deterministic tests without Writerside")
    return parser.parse_args(arguments)


def main(arguments: list[str]) -> int:
    """Run the isolated documentation build or its self-test."""
    options = parse_args(arguments)
    if options.self_test:
        return self_test()
    root = repository_root()
    lock_path = Path(tempfile.gettempdir()) / LOCK_NAME
    lock_path.parent.mkdir(parents=True, exist_ok=True)

    def interrupt(_signum: int, _frame: object) -> None:
        raise BuildInterrupted()

    previous_term = signal.signal(signal.SIGTERM, interrupt)
    previous_int = signal.signal(signal.SIGINT, interrupt)
    try:
        with lock_path.open("a+b") as lock_file:
            if not acquire_lock(lock_file, max(0.0, options.lock_wait)):
                return fail(f"another documentation build holds the lock {lock_path}")
            scratch = Path(tempfile.mkdtemp(prefix="datafixers-docs-"))
            try:
                status, output, log = run_builder(root, scratch, options.builder)
                if status != 0:
                    return status
                try:
                    site, report = assemble_site(root, output, scratch)
                    if options.out is not None:
                        destination = options.out.resolve()
                        prepare_destination(destination)
                        shutil.move(str(site), str(destination / "site"))
                        shutil.copy2(report, destination / "report.json")
                        shutil.copy2(log, destination / "build.log")
                except (OSError, UnicodeError, ValueError, zipfile.BadZipFile) as error:
                    return fail(str(error), log)
                return 0
            except BuildInterrupted:
                return fail("documentation build was interrupted")
            finally:
                if options.keep:
                    print(f"build-site: kept scratch directory {scratch}")
                else:
                    shutil.rmtree(scratch)
                fcntl.flock(lock_file, fcntl.LOCK_UN)
    finally:
        signal.signal(signal.SIGTERM, previous_term)
        signal.signal(signal.SIGINT, previous_int)


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
