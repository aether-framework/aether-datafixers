#!/usr/bin/env python3
# Copyright (c) 2026 Splatgames.de Software and Contributors
# Licensed under the Apache License, Version 2.0. See LICENSE.
"""Generate the Writerside instance tree from the page inventory.

Usage:
  gen-tree.py [--check] [--root DIR]
  gen-tree.py --self-test

The command exits with 0 on success, 1 when --check finds drift, and 2 for malformed input.
"""
from __future__ import annotations

import argparse
from collections import OrderedDict
from dataclasses import dataclass
from pathlib import Path
import sys
import tempfile
from xml.sax.saxutils import quoteattr

COLUMNS = (
    "id", "section", "group", "order", "file", "kind", "title", "stage", "state", "commit",
    "min_words", "max_words", "label", "sources", "depends",
)
SECTIONS = OrderedDict(
    (
        ("get-started", "Get started"),
        ("migrations", "Change your data"),
        ("operate", "Run it in your application"),
        ("test", "Test and check"),
        ("types", "Types, codecs, and optics"),
        ("reference", "Reference"),
    )
)


@dataclass(frozen=True)
class Page:
    """The inventory fields needed to generate the tree."""

    section: str
    group: str
    order: int
    file: str
    title: str
    kind: str

    @property
    def topic(self) -> str:
        """Return the globally unique topic file name used by Writerside."""
        return Path(self.file).name


def repository_root() -> Path:
    """Return the repository root containing the generator."""
    return Path(__file__).resolve().parents[2]


def read_pages(path: Path) -> list[Page]:
    """Read page rows from a strict inventory."""
    try:
        lines = path.read_text(encoding="utf-8").splitlines()
    except (OSError, UnicodeError) as error:
        raise ValueError(f"cannot read {path}: {error}") from error
    if not lines or tuple(lines[0].split("\t")) != COLUMNS:
        raise ValueError("unexpected PAGES.tsv header")
    pages: list[Page] = []
    for line_number, line in enumerate(lines[1:], start=2):
        if not line:
            continue
        cells = line.split("\t")
        if len(cells) != len(COLUMNS):
            raise ValueError(f"line {line_number}: expected {len(COLUMNS)} columns")
        row = dict(zip(COLUMNS, cells, strict=True))
        try:
            order = int(row["order"])
        except ValueError as error:
            raise ValueError(f"line {line_number}: order is not an integer") from error
        pages.append(Page(row["section"], row["group"], order, row["file"], row["title"], row["kind"]))
    return pages


def generate_tree(pages: list[Page], existing: set[str]) -> str:
    """Render the instance tree for topics that exist."""
    lines = [
        '<?xml version="1.0" encoding="UTF-8"?>',
        '<!DOCTYPE instance-profile SYSTEM "https://resources.jetbrains.com/writerside/1.0/product-profile.dtd">',
        '<instance-profile id="datafixers" name="Aether Datafixers" start-page="home.topic">',
    ]
    for section, section_title in SECTIONS.items():
        members = sorted((page for page in pages if page.section == section), key=lambda page: page.order)
        existing_members = [page for page in members if page.file in existing]
        if not existing_members:
            continue
        hub = next((page for page in members if page.kind == "hub" and page.order == 0), None)
        attributes: list[str] = []
        if hub is not None and hub.file in existing:
            attributes.append(f"topic={quoteattr(hub.topic)}")
            if hub.title != section_title:
                attributes.append(f"toc-title={quoteattr(section_title)}")
        else:
            attributes.append(f"toc-title={quoteattr(section_title)}")
        lines.append("    <toc-element " + " ".join(attributes) + ">")

        direct = [page for page in existing_members if page.group == "-" and page is not hub]
        groups: OrderedDict[str, list[Page]] = OrderedDict()
        for page in existing_members:
            if page.group != "-":
                groups.setdefault(page.group, []).append(page)
        entries: list[tuple[int, str, Page | tuple[str, list[Page]]]] = []
        entries.extend((page.order, "page", page) for page in direct)
        entries.extend((group_pages[0].order, "group", (group, group_pages)) for group, group_pages in groups.items())
        for _, entry_kind, value in sorted(entries, key=lambda entry: entry[0]):
            if entry_kind == "page":
                page = value
                assert isinstance(page, Page)
                lines.append(f"        <toc-element topic={quoteattr(page.topic)}/>")
            else:
                group, group_pages = value
                assert isinstance(group, str)
                lines.append(f"        <toc-element toc-title={quoteattr(group)}>")
                for page in group_pages:
                    lines.append(f"            <toc-element topic={quoteattr(page.topic)}/>")
                lines.append("        </toc-element>")
        lines.append("    </toc-element>")
    lines.append("</instance-profile>")
    return "\n".join(lines) + "\n"


def write_or_check(root: Path, check: bool) -> int:
    """Write the generated tree or compare it with the committed copy."""
    pages_path = root / "build-config/docsite/PAGES.tsv"
    target = root / "docs/datafixers.tree"
    pages = read_pages(pages_path)
    topics = root / "docs/topics"
    existing = {
        path.relative_to(topics).as_posix()
        for path in topics.rglob("*.topic")
        if path.name != "lib.topic"
    }
    generated = generate_tree(pages, existing)
    if check:
        actual = target.read_bytes().decode("utf-8", errors="strict") if target.is_file() else None
        if actual != generated:
            print(f"gen-tree: {target} differs from generated content", file=sys.stderr)
            return 1
        return 0
    target.write_text(generated, encoding="utf-8")
    print(f"gen-tree: wrote {target}")
    return 0


def self_test() -> int:
    """Check hub titles, title-only sections, absent topics, and empty groups."""
    pages = [
        Page("get-started", "-", 0, "get-started/home.topic", "Aether Datafixers", "hub"),
        Page("get-started", "Tutorial", 10, "get-started/one.topic", "One", "tutorial"),
        Page("get-started", "Tutorial", 20, "get-started/two.topic", "Two", "tutorial"),
        Page("migrations", "-", 0, "migrations/migrations.topic", "Change your data", "hub"),
        Page("migrations", "Fields", 10, "migrations/rename-a-field.topic", "Rename a field", "howto"),
        Page("reference", "-", 0, "reference/reference.topic", "Reference", "hub"),
    ]
    generated = generate_tree(
        pages,
        {"get-started/home.topic", "migrations/rename-a-field.topic", "reference/reference.topic"},
    )
    expected_fragments = (
        '<toc-element topic="home.topic" toc-title="Get started">',
        '<toc-element toc-title="Change your data">',
        '<toc-element topic="rename-a-field.topic"/>',
        '<toc-element topic="reference.topic">',
    )
    for fragment in expected_fragments:
        if fragment not in generated:
            raise AssertionError(f"missing generated fragment: {fragment}")
    if "two.topic" in generated or 'toc-title="Tutorial"' in generated:
        raise AssertionError("missing topic or one-page empty group was emitted incorrectly")
    with tempfile.TemporaryDirectory(prefix="docsite-tree-selftest-") as temporary:
        target = Path(temporary) / "datafixers.tree"
        target.write_text(generated, encoding="utf-8")
        if target.read_bytes().decode("utf-8", errors="strict") != generated:
            raise AssertionError("tree round trip changed content")
    print("gen-tree: self-test passed")
    return 0


def parse_args(arguments: list[str]) -> argparse.Namespace:
    """Parse command-line arguments."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path)
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--self-test", action="store_true")
    return parser.parse_args(arguments)


def main(arguments: list[str]) -> int:
    """Run tree generation or its self-test."""
    options = parse_args(arguments)
    if options.self_test:
        return self_test()
    root = (options.root or repository_root()).resolve()
    try:
        return write_or_check(root, options.check)
    except (OSError, UnicodeError, ValueError) as error:
        print(f"gen-tree: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
