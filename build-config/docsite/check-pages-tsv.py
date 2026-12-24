#!/usr/bin/env python3
# Copyright (c) 2026 Splatgames.de Software and Contributors
# Licensed under the Apache License, Version 2.0. See LICENSE.
"""Validate the documentation page inventory.

Usage:
  check-pages-tsv.py [PAGES.tsv] [--root DIR]
  check-pages-tsv.py --self-test

A page counts as written when its topic file exists; the columns state and commit are not read.
The command exits with 0 for a valid inventory, 1 for validation findings, and 2 for malformed input.
"""
from __future__ import annotations

import argparse
from collections import Counter
from dataclasses import dataclass
from pathlib import Path, PurePosixPath
import re
import sys
import tempfile

COLUMNS = (
    "id", "section", "group", "order", "file", "kind", "title", "stage", "state", "commit",
    "min_words", "max_words", "label", "sources", "depends",
)
SECTION_PREFIXES = {
    "get-started": "GS", "migrations": "MG", "operate": "OP", "test": "TS", "types": "TY", "reference": "RF",
}
SECTIONS = tuple(SECTION_PREFIXES)
# The widest word bounds a page of each kind may ask for.
BOUNDS = {
    "hub": (0, 150),
    "quickstart": (250, 600),
    "tutorial": (300, 1300),
    "howto": (200, 900),
    "concept": (400, 1400),
    "reference": (None, None),
    "troubleshooting": (None, None),
    "example": (400, 1000),
    "upgrade": (200, 1400),
}
BANNED_TITLES = {
    "overview", "introduction", "about", "basics", "general", "details", "miscellaneous", "summary", "best practices",
}
FILE_RE = re.compile(r"^(" + "|".join(SECTIONS) + r")/[a-z0-9-]+\.topic$")
ID_RE = re.compile(r"^(" + "|".join(SECTION_PREFIXES.values()) + r")-[a-z0-9-]+$")
STAGE_RE = re.compile(r"^A[0-9]{2}$")
TITLE_WORD_RE = re.compile(r"[A-Za-z0-9]+(?:['’-][A-Za-z0-9]+)*")


@dataclass(frozen=True)
class Row:
    """One inventory row with its line number."""

    values: dict[str, str]
    line: int

    def __getitem__(self, key: str) -> str:
        return self.values[key]


@dataclass(frozen=True)
class Finding:
    """One validation finding."""

    line: int
    rule: str
    message: str
    warning: bool = False


def repository_root() -> Path:
    """Return the repository root containing the validator."""
    return Path(__file__).resolve().parents[2]


def parse_table(path: Path) -> list[Row]:
    """Parse the strict tab-separated inventory."""
    try:
        lines = path.read_text(encoding="utf-8").splitlines()
    except (OSError, UnicodeError) as error:
        raise ValueError(f"cannot read {path}: {error}") from error
    if not lines or tuple(lines[0].split("\t")) != COLUMNS:
        raise ValueError(f"header must be: {' '.join(COLUMNS)}")
    rows: list[Row] = []
    for number, line in enumerate(lines[1:], start=2):
        if not line:
            continue
        cells = line.split("\t")
        if len(cells) != len(COLUMNS):
            raise ValueError(f"line {number}: {len(cells)} columns, expected {len(COLUMNS)}")
        if any(cell == "" for cell in cells):
            raise ValueError(f"line {number}: empty cell; use '-' for no value")
        rows.append(Row(dict(zip(COLUMNS, cells, strict=True)), number))
    return rows


def read_proper_nouns(root: Path) -> set[str]:
    """Read the words that keep their capital letter inside a title."""
    path = root / "build-config/docsite/words/proper-nouns.txt"
    if not path.is_file():
        return set()
    lines = path.read_text(encoding="utf-8").splitlines()
    return {line.strip() for line in lines if line.strip() and not line.startswith("#")}


def title_findings(row: Row, proper_nouns: set[str]) -> list[Finding]:
    """Check title length, sentence case, banned titles, and the form of a how-to title."""
    title = row["title"]
    words = TITLE_WORD_RE.findall(title)
    found: list[Finding] = []
    if len(title) > 60 or len(words) > 9:
        found.append(Finding(row.line, "title", "title exceeds 60 characters or 9 words"))
    if title.lower() in BANNED_TITLES or title.endswith((".", ":", "!")):
        found.append(Finding(row.line, "title", f"banned title form {title!r}"))
    for word in words[1:]:
        if word[0].isupper() and word not in proper_nouns and not (word.isupper() and len(word) <= 6):
            found.append(Finding(row.line, "title", f"title is not sentence case at {word!r}"))
            break
    if row["kind"] == "howto" and words and (words[0] in {"A", "An", "The", "How"} or words[0].endswith("ing")):
        found.append(Finding(row.line, "title", "how-to title must start with an imperative verb"))
    return found


def bounds_findings(row: Row) -> list[Finding]:
    """Check the word bounds of a page against those of its kind."""
    values: list[int | None] = []
    for field in ("min_words", "max_words"):
        if row[field] != "-" and not row[field].isdigit():
            return [Finding(row.line, "bounds", f"{field} must be an integer or '-'")]
        values.append(None if row[field] == "-" else int(row[field]))
    low, high = values
    minimum, maximum = BOUNDS.get(row["kind"], (None, None))
    if (minimum is not None and low is not None and low < minimum) or (maximum is not None and high is not None and high > maximum):
        return [Finding(row.line, "bounds", f"word bounds leave the {row['kind']} range {minimum} to {maximum}")]
    if low is not None and high is not None and low > high:
        return [Finding(row.line, "bounds", "min_words must not exceed max_words")]
    return []


def depends_findings(rows: list[Row]) -> list[Finding]:
    """Check that dependencies name pages and form no cycle."""
    graph = {row["id"]: [] if row["depends"] == "-" else row["depends"].split(";") for row in rows}
    found = [
        Finding(row.line, "depends", f"unknown dependency {name!r}")
        for row in rows for name in graph[row["id"]] if name not in graph
    ]
    remaining = {page: {name for name in names if name in graph} for page, names in graph.items()}
    while free := {page for page, names in remaining.items() if not names}:
        remaining = {page: names - free for page, names in remaining.items() if page not in free}
    if remaining:
        found.append(Finding(next(row.line for row in rows if row["id"] in remaining), "depends", f"dependency cycle among {sorted(remaining)}"))
    return found


def search_case_findings(rows: list[Row], root: Path) -> list[Finding]:
    """Check that every search case expects a planned page."""
    path = root / "build-config/docsite/search-cases.tsv"
    if not path.is_file():
        return []
    pages = {PurePosixPath(row["file"]).stem + ".html" for row in rows}
    lines = path.read_text(encoding="utf-8").splitlines()[1:]
    return [
        Finding(1, "search-cases", f"search-cases.tsv:{number}: no page {line!r}")
        for number, line in enumerate(lines, start=2) if line and line.split("\t")[-1].split("#")[0] not in pages
    ]


def validate_pages(rows: list[Row], root: Path) -> list[Finding]:
    """Validate page rows against the inventory contract."""
    if not rows:
        return [Finding(1, "rows", "inventory has no rows")]
    findings: list[Finding] = []
    for name, key in (
        ("id", lambda row: row["id"]), ("file name", lambda row: PurePosixPath(row["file"]).name.casefold()),
        ("title", lambda row: row["title"].casefold()),
    ):
        counts = Counter(key(row) for row in rows)
        findings.extend(Finding(row.line, "uniqueness", f"duplicate {name} {key(row)!r}") for row in rows if counts[key(row)] > 1)

    proper_nouns = read_proper_nouns(root)
    section_index = 0
    previous: dict[str, int] = {}
    groups: dict[tuple[str, str], list[int]] = {}
    for position, row in enumerate(rows):
        section = row["section"]
        if section not in SECTIONS:
            findings.append(Finding(row.line, "tree-sections", f"unknown section {section!r}"))
            continue
        if SECTIONS.index(section) < section_index:
            findings.append(Finding(row.line, "tree-sections", "sections are not in the required order"))
        section_index = max(section_index, SECTIONS.index(section))
        if not ID_RE.fullmatch(row["id"]) or not row["id"].startswith(SECTION_PREFIXES[section] + "-"):
            findings.append(Finding(row.line, "id", f"invalid page id {row['id']!r} for section {section}"))
        if not FILE_RE.fullmatch(row["file"]) or not row["file"].startswith(section + "/"):
            findings.append(Finding(row.line, "tree-depth", f"invalid topic path {row['file']!r}"))
        if row["kind"] not in BOUNDS:
            findings.append(Finding(row.line, "kind-one", f"unknown kind {row['kind']!r}"))
        if not STAGE_RE.fullmatch(row["stage"]):
            findings.append(Finding(row.line, "vocabulary", f"invalid writing area {row['stage']!r}"))
        if not row["order"].isdigit():
            findings.append(Finding(row.line, "order", "order must be a non-negative integer"))
        else:
            if int(row["order"]) <= previous.get(section, -1):
                findings.append(Finding(row.line, "order", "order must increase strictly inside a section"))
            previous[section] = int(row["order"])
        findings.extend(title_findings(row, proper_nouns))
        findings.extend(bounds_findings(row))
        if row["group"] != "-":
            groups.setdefault((section, row["group"]), []).append(position)

    for section in SECTIONS:
        hubs = [row for row in rows if row["section"] == section and (row["kind"], row["group"], row["order"]) == ("hub", "-", "0")]
        if len(hubs) != 1:
            findings.append(Finding(1, "tree-sections", f"section {section!r} must have exactly one hub with order 0"))
    for (section, group), positions in groups.items():
        line = rows[positions[0]].line
        if positions != list(range(positions[0], positions[-1] + 1)):
            findings.append(Finding(line, "groups", f"group {group!r} is not contiguous"))
        if not 2 <= len(positions) <= 12:
            findings.append(Finding(line, "tree-breadth", f"group {group!r} has {len(positions)} pages", True))
    for section in SECTIONS:
        members = [row for row in rows if row["section"] == section and row["order"] != "0"]
        entries = sum(row["group"] == "-" for row in members) + len({row["group"] for row in members} - {"-"})
        if not 2 <= entries <= 9:
            findings.append(Finding(1, "tree-breadth", f"section {section!r} has {entries} entries", True))

    findings.extend(depends_findings(rows))
    findings.extend(search_case_findings(rows, root))
    topics = root / "docs/topics"
    inventoried = {row["file"] for row in rows}
    for path in sorted(topics.rglob("*.topic")):
        name = path.relative_to(topics).as_posix()
        if path.name != "lib.topic" and name not in inventoried:
            findings.append(Finding(1, "tree-reachable", f"topic has no inventory row: {name}"))
    return findings


def self_test() -> int:
    """Check that a valid inventory passes and that each kind of fault is found."""
    with tempfile.TemporaryDirectory(prefix="docsite-tsv-selftest-") as temporary:
        root = Path(temporary)
        baseline: list[Row] = []
        for section, prefix in SECTION_PREFIXES.items():
            for entry in range(4):
                values = dict.fromkeys(COLUMNS, "-")
                values.update(
                    id=f"{prefix}-entry-{entry}", section=section, order=str(entry * 10), stage="A01",
                    file=f"{section}/{section}-{entry}.topic", kind="reference" if entry else "hub",
                    title=f"Entry {entry} of {section}",
                )
                baseline.append(Row(values, len(baseline) + 2))
        if findings := validate_pages(baseline, root):
            raise AssertionError(f"valid inventory failed: {findings}")

        def changed(*updates: tuple[int, dict[str, str]]) -> list[Row]:
            rows = [Row(dict(row.values), row.line) for row in baseline]
            for position, values in updates:
                rows[position].values.update(values)
            return rows

        cases = (
            ("rows", []),
            ("uniqueness", changed((1, {"id": "GS-entry-2"}))),
            ("uniqueness", changed((5, {"file": "migrations/get-started-1.topic"}))),
            ("uniqueness", changed((1, {"title": "Entry 2 of get-started"}))),
            ("tree-sections", [*baseline[4:], *baseline[:4]]),
            ("tree-sections", changed((1, {"section": "kits"}))),
            ("tree-sections", changed((0, {"order": "5"}))),
            ("id", changed((1, {"id": "MG-entry-9"}))),
            ("tree-depth", changed((1, {"file": "get-started/UPPER.topic"}))),
            ("kind-one", changed((1, {"kind": "unknown"}))),
            ("vocabulary", changed((1, {"stage": "DOC1"}))),
            ("order", changed((2, {"order": "10"}))),
            ("order", changed((2, {"order": "x"}))),
            ("title", changed((1, {"title": "Overview"}))),
            ("title", changed((1, {"title": "A Title of a page"}))),
            ("title", changed((1, {"title": "Renaming a field", "kind": "howto"}))),
            ("bounds", changed((0, {"max_words": "151"}))),
            ("bounds", changed((1, {"min_words": "900", "max_words": "10"}))),
            ("bounds", changed((1, {"min_words": "many"}))),
            ("groups", changed((1, {"group": "Split"}), (3, {"group": "Split"}))),
            ("tree-breadth", changed((1, {"group": "Short"}))),
            ("depends", changed((1, {"depends": "GS-gone"}))),
            ("depends", changed((1, {"depends": "GS-entry-2"}), (2, {"depends": "GS-entry-1"}))),
        )
        for expected, rows in cases:
            actual = {finding.rule for finding in validate_pages(rows, root)}
            if expected not in actual:
                raise AssertionError(f"{expected} fault was not found: {actual}")
        extra = root / "docs/topics/test/extra.topic"
        extra.parent.mkdir(parents=True)
        extra.write_text("<topic/>\n", encoding="utf-8")
        if {finding.rule for finding in validate_pages(baseline, root)} != {"tree-reachable"}:
            raise AssertionError("a topic without an inventory row was accepted")
        extra.unlink()
        cases_path = root / "build-config/docsite/search-cases.tsv"
        cases_path.parent.mkdir(parents=True)
        cases_path.write_text("query\texpected first url\nold\ttest-1.html#a\ngone\tgone.html\n", encoding="utf-8")
        if [finding.rule for finding in validate_pages(baseline, root)] != ["search-cases"]:
            raise AssertionError("a search case without a page was judged wrongly")
        table = root / "PAGES.tsv"
        for text in ("wrong\theader\n", "\t".join(COLUMNS) + "\nshort\trow\n", "\t".join(COLUMNS) + "\n" + "\t" * 14 + "\n"):
            table.write_text(text, encoding="utf-8")
            try:
                parse_table(table)
            except ValueError:
                continue
            raise AssertionError(f"malformed table was accepted: {text!r}")
    print("check-pages-tsv: self-test passed")
    return 0


def parse_args(arguments: list[str]) -> argparse.Namespace:
    """Parse command-line arguments."""
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("pages", nargs="?", type=Path)
    parser.add_argument("--root", type=Path)
    parser.add_argument("--self-test", action="store_true")
    return parser.parse_args(arguments)


def main(arguments: list[str]) -> int:
    """Run inventory validation or its self-test."""
    options = parse_args(arguments)
    if options.self_test:
        return self_test()
    root = (options.root or repository_root()).resolve()
    pages_path = (options.pages or root / "build-config/docsite/PAGES.tsv").resolve()
    try:
        rows = parse_table(pages_path)
    except ValueError as error:
        print(f"check-pages-tsv: {error}", file=sys.stderr)
        return 2
    findings = validate_pages(rows, root)
    for finding in findings:
        print(f"{pages_path}:{finding.line}: [{'warn' if finding.warning else 'gate'}] inventory-{finding.rule}: {finding.message}")
    gates = sum(not finding.warning for finding in findings)
    print(f"check-pages-tsv: {gates} gate findings, {len(findings) - gates} warnings, {len(rows)} pages")
    return 1 if gates else 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
