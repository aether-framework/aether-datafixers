#!/usr/bin/env python3
# Copyright (c) 2026 Splatgames.de Software and Contributors
# Licensed under the Apache License, Version 2.0. See LICENSE.
"""Copy compiled samples and their data files into the Writerside module.

Usage:
  extract-snippets.py [SOURCE_FILE ...]
  extract-snippets.py --check
  extract-snippets.py --self-test

Sources are the test sources of the examples, the Spring Boot starter, and the command-line tool, below MODULE/src/test:
  java/de/splatgames/aether/datafixers/NAME/docs/**   regions between // @start region="id" and // @end
  resources/docs/**                                   every file, copied with its path
NAME is examples, spring, or cli. Region ids and data file paths are unique over all three modules.

Regions go to docs/codeSnippets/regions/ID.EXT, data files to docs/codeSnippets/samples/PATH. A data file may hold
regions as well, with '# @start region="id"' or '<!-- @start region="id" -->'; the marker lines are left out of the copy.

Without arguments the whole tree is copied and snippets without a source are deleted. With source files only the snippets
of these files are written. Writers may run the command at the same time: it takes a lock and replaces files atomically.

The command exits with 0 on success, 1 when --check finds drift, and 2 when a source is malformed. A malformed source does
not stop the others: their snippets are written, and the fault is reported.
"""
from __future__ import annotations

import argparse
from dataclasses import dataclass
import fcntl
import hashlib
import os
from pathlib import Path
import re
import sys
import tempfile

PACKAGES = {
    "aether-datafixers-examples": "examples", "aether-datafixers-spring-boot-starter": "spring", "aether-datafixers-cli": "cli",
}
JAVA_SOURCES = [f"{module}/src/test/java/de/splatgames/aether/datafixers/{name}/docs" for module, name in PACKAGES.items()]
DATA_SOURCES = [f"{module}/src/test/resources/docs" for module in PACKAGES]
TARGET = "docs/codeSnippets"
START_RE = re.compile(r'^\s*(?://|#|<!--)\s*@start region="?([A-Za-z0-9-]+)"?\s*(?:-->)?\s*$')
END_RE = re.compile(r'^\s*(?://|#|<!--)\s*@end(?:\s+region="?([A-Za-z0-9-]+)"?)?\s*(?:-->)?\s*$')
MARKER_RE = re.compile(r"^\s*(?://|#|<!--)\s*@(?:start|end)\b")
MARKED_DATA = {".yaml", ".yml", ".properties", ".toml", ".sh", ".xml"}


@dataclass(frozen=True)
class Snippet:
    """One generated snippet and the source file it comes from."""

    path: str
    source: Path
    content: str


def repository_root() -> Path:
    """Return the repository root containing the extractor."""
    return Path(__file__).resolve().parents[2]


def normalize(lines: list[str]) -> str:
    """Remove common indentation, trailing blanks, repeated blank lines, and blank lines at both ends."""
    collapsed: list[str] = []
    for line in (line.rstrip() for line in lines):
        if line or (collapsed and collapsed[-1]):
            collapsed.append(line)
    while collapsed and not collapsed[-1]:
        collapsed.pop()
    if not collapsed:
        return ""
    indentation = min(len(line) - len(line.lstrip(" ")) for line in collapsed if line)
    return "\n".join(line[indentation:] for line in collapsed) + "\n"


def read_utf8(path: Path) -> str:
    """Read one source as strict UTF-8."""
    try:
        return path.read_bytes().decode("utf-8", errors="strict")
    except (OSError, UnicodeError) as error:
        raise ValueError(f"{path}: cannot read as UTF-8: {error}") from error


def regions_of(path: Path) -> list[Snippet]:
    """Return the marked regions of one source file."""
    found: list[Snippet] = []
    current: str | None = None
    start = 0
    body: list[str] = []
    for number, line in enumerate(read_utf8(path).splitlines(), start=1):
        if opening := START_RE.match(line):
            if current is not None:
                raise ValueError(f"{path}:{number}: region {opening[1]!r} starts inside {current!r}")
            current, start, body = opening[1], number, []
        elif closing := END_RE.match(line):
            if current is None:
                raise ValueError(f"{path}:{number}: @end without @start")
            if closing[1] and closing[1] != current:
                raise ValueError(f"{path}:{number}: @end names {closing[1]!r}, open is {current!r}")
            content = normalize(body)
            if not content:
                raise ValueError(f"{path}:{start}: region {current!r} is empty")
            found.append(Snippet(f"regions/{current}{path.suffix}", path, content))
            current = None
        elif MARKER_RE.match(line):
            raise ValueError(f"{path}:{number}: malformed region marker: {line.strip()}")
        elif current is not None:
            body.append(line)
    if current is not None:
        raise ValueError(f"{path}:{start}: region {current!r} has no @end")
    return found


def snippets_of(root: Path, path: Path) -> list[Snippet]:
    """Return everything one source file contributes."""
    data = next((root / folder for folder in DATA_SOURCES if path.is_relative_to(root / folder)), None)
    if data is None:
        return regions_of(path)
    marked = path.suffix in MARKED_DATA
    found = regions_of(path) if marked else []
    lines = read_utf8(path).splitlines()
    content = "\n".join(line for line in lines if not (marked and MARKER_RE.match(line))).rstrip("\n") + "\n"
    if not content.strip():
        raise ValueError(f"{path}: data file is empty")
    relative = path.relative_to(data).as_posix()
    return [*found, Snippet(f"samples/{relative}", path, content)]


def source_files(root: Path) -> list[Path]:
    """Return every source file in a stable order."""
    return [
        *(path for folder in JAVA_SOURCES for path in sorted((root / folder).rglob("*.java"))),
        *(
            path for folder in DATA_SOURCES for path in sorted((root / folder).rglob("*"))
            if path.is_file() and not path.name.startswith(".")
        ),
    ]


def extract(root: Path) -> tuple[dict[str, Snippet], list[str]]:
    """Return the snippets of all sound sources and the faults."""
    snippets: dict[str, Snippet] = {}
    seen: dict[str, Snippet] = {}
    faults: list[str] = []
    for path in source_files(root):
        try:
            members = snippets_of(root, path)
        except ValueError as error:
            faults.append(str(error))
            continue
        for snippet in members:
            # The id must be unique over every extension: a page names it, and a file system may ignore case.
            key = re.sub(r"\.[a-z]+$", "", snippet.path.casefold()) if snippet.path.startswith("regions/") else snippet.path.casefold()
            if other := seen.get(key):
                faults.append(f"{path}: {snippet.path} is already defined in {other.source}")
                continue
            seen[key] = snippet
            snippets[snippet.path] = snippet
    return snippets, faults


def existing_snippets(root: Path) -> set[str]:
    """Return the snippet files in the module."""
    target = root / TARGET
    return {
        path.relative_to(target).as_posix()
        for folder in ("regions", "samples") for path in (target / folder).rglob("*")
        if path.is_file() and not path.name.startswith(".")
    }


def drift(root: Path, snippets: dict[str, Snippet]) -> list[str]:
    """Describe every difference between the sources and the module."""
    existing = existing_snippets(root)
    found = [f"{name} has no source" for name in sorted(existing - set(snippets))]
    for name, snippet in sorted(snippets.items()):
        if name not in existing:
            found.append(f"{name} is not extracted yet")
        elif (root / TARGET / name).read_bytes() != snippet.content.encode("utf-8"):
            found.append(f"{name} differs from {snippet.source.name}")
    return found


def write(path: Path, content: str) -> bool:
    """Replace one file atomically; return whether it changed."""
    data = content.encode("utf-8")
    if path.is_file() and path.read_bytes() == data:
        return False
    path.parent.mkdir(parents=True, exist_ok=True)
    handle, temporary = tempfile.mkstemp(prefix=".snippet-", dir=path.parent)
    with os.fdopen(handle, "wb") as stream:
        stream.write(data)
    os.chmod(temporary, 0o644)
    os.replace(temporary, path)
    return True


def run(root: Path, sources: list[Path]) -> int:
    """Extract under a lock."""
    key = hashlib.sha256(str(root).encode()).hexdigest()[:12]
    with open(Path(tempfile.gettempdir()) / f"datafixers-snippets-{key}.lock", "a+b") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        snippets, faults = extract(root)
        if sources:
            wanted = {path.resolve() for path in sources}
            known = set(source_files(root))
            faults = [fault for fault in faults if any(fault.startswith(str(path)) for path in wanted)]
            faults += [f"{path}: is no .java file or data file below a docs folder of the test sources" for path in sorted(wanted - known)]
            snippets = {name: snippet for name, snippet in snippets.items() if snippet.source in wanted}
        changed = sum(write(root / TARGET / name, snippet.content) for name, snippet in snippets.items())
        removed = 0
        # With a broken source its old snippets must stay, so nothing is deleted then.
        if not sources and not faults:
            for name in existing_snippets(root) - set(snippets):
                (root / TARGET / name).unlink()
                removed += 1
    for fault in faults:
        print(f"extract-snippets: {fault}", file=sys.stderr)
    print(f"extract-snippets: {len(snippets)} snippets, {changed} written, {removed} deleted, {len(faults)} faults")
    return 2 if faults else 0


def self_test() -> int:
    """Exercise markers, normalization, data files, faults, partial runs, deletion, and drift."""
    with tempfile.TemporaryDirectory(prefix="docsite-snippets-selftest-") as temporary:
        root = Path(temporary).resolve()
        java, data, target = root / JAVA_SOURCES[0], root / DATA_SOURCES[0], root / TARGET
        java.mkdir(parents=True)
        (data / "a").mkdir(parents=True)
        first = java / "First.java"
        first.write_text(
            'class First {\n    // @start region="first-a"\n    void a() {\n\n\n        b();   \n    }\n    // @end\n}\n',
            encoding="utf-8",
        )
        (data / "a/old.json").write_text('{"a": 1}\n\n', encoding="utf-8")
        (data / "a/app.yaml").write_text('x: 1\n# @start region="part"\na:\n  b: 1\n# @end\n', encoding="utf-8")
        (data / "a/pom.xml").write_text('<a>\n  <!-- @start region="dep" -->\n  <b/>\n  <!-- @end -->\n</a>\n', encoding="utf-8")
        if run(root, []) != 0:
            raise AssertionError("sound sources were rejected")
        for name, expected in (
            ("regions/first-a.java", "void a() {\n\n    b();\n}\n"), ("samples/a/old.json", '{"a": 1}\n'),
            ("regions/part.yaml", "a:\n  b: 1\n"), ("samples/a/app.yaml", "x: 1\na:\n  b: 1\n"),
            ("regions/dep.xml", "<b/>\n"), ("samples/a/pom.xml", "<a>\n  <b/>\n</a>\n"),
        ):
            if (target / name).read_text(encoding="utf-8") != expected:
                raise AssertionError(f"{name}: unexpected content")
        if drift(root, extract(root)[0]):
            raise AssertionError("fresh snippets were reported as drift")
        spring = root / DATA_SOURCES[1] / "spring/application.yaml"
        spring.parent.mkdir(parents=True)
        spring.write_text("a: 1\n", encoding="utf-8")
        if run(root, [spring]) != 0 or not (target / "samples/spring/application.yaml").is_file():
            raise AssertionError("a data file of another module was not copied")
        second = java / "Second.java"
        for text, message in (
            ('// @start region="FIRST-A"\nx\n// @end\n', "already defined"), ('// @start region="q"\nx\n', "no @end"),
            ("// @end\n", "without @start"), ('// @start region="q"\n// @end\n', "is empty"),
            ('// @start region="q"\n// @start region="r"\n// @end\n', "starts inside"),
            ("// @start area=q\n", "malformed"), ('// @start region="q"\nx\n// @end region="r"\n', "@end names"),
        ):
            second.write_text(text, encoding="utf-8")
            faults = extract(root)[1]
            if len(faults) != 1 or message not in faults[0]:
                raise AssertionError(f"expected a fault with {message!r}, got {faults}")
        # A broken file of somebody else neither stops a partial run nor deletes snippets.
        first.write_text('// @start region="first-b"\nb();\n// @end\n', encoding="utf-8")
        if run(root, [first]) != 0 or not (target / "regions/first-b.java").is_file():
            raise AssertionError("a partial run failed because of another file")
        if run(root, []) != 2 or not (target / "regions/first-a.java").is_file():
            raise AssertionError("a run with a broken source deleted snippets")
        second.unlink()
        if drift(root, extract(root)[0]) != ["regions/first-a.java has no source"]:
            raise AssertionError("stale snippet was not reported")
        if run(root, []) != 0 or (target / "regions/first-a.java").exists():
            raise AssertionError("stale snippet was not deleted")
    print("extract-snippets: self-test passed")
    return 0


def parse_args(arguments: list[str]) -> argparse.Namespace:
    """Parse command-line arguments."""
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("sources", nargs="*", type=Path, metavar="SOURCE_FILE")
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--self-test", action="store_true")
    parser.add_argument("--root", type=Path)
    return parser.parse_args(arguments)


def main(arguments: list[str]) -> int:
    """Run extraction, the drift check, or the self-test."""
    options = parse_args(arguments)
    if options.self_test:
        return self_test()
    root = (options.root or repository_root()).resolve()
    if not options.check:
        return run(root, options.sources)
    snippets, faults = extract(root)
    for message in [*faults, *drift(root, snippets)]:
        print(f"extract-snippets: {message}", file=sys.stderr)
    return 2 if faults else 1 if drift(root, snippets) else 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
