#!/usr/bin/env python3
# Copyright (c) 2026 Splatgames.de Software and Contributors
# Licensed under the Apache License, Version 2.0. See LICENSE.
"""Check Writerside topics, generated inputs, prose, links, and code includes.

Usage:
  check-pages.py [--complete] [--build]
  check-pages.py --page ID
  check-pages.py --area A03
  check-pages.py --measure ID
  check-pages.py --self-test

Without a page or an area the whole site is checked. A link to a page that is planned in PAGES.tsv but not written yet is
a warning; with --complete it is a finding, and so is every page that is missing or that no other page links to. --build
also runs the site builder.

The command exits with 0 after a clean check, 1 for gate findings, and 2 for malformed inputs.
"""
from __future__ import annotations

import argparse
from collections import Counter
from functools import cache
import importlib.util
from dataclasses import dataclass, field
from pathlib import Path, PurePosixPath
import re
import statistics
import subprocess
import sys
import tempfile
from typing import Iterator
from urllib.parse import urlsplit
import xml.etree.ElementTree as ET
from xml.parsers import expat

WORD_RE = re.compile(r"[A-Za-z0-9]+(?:['’-][A-Za-z0-9]+)*")
ENTITY_RE = re.compile(r"&([A-Za-z][A-Za-z0-9._-]*);")
RAW_XML_BLOCK_RE = re.compile(r"<!\[CDATA\[.*?]]>|<!--.*?-->", re.DOTALL)
# The site's own design choices: they live in docs/cfg/buildprofiles.xml, docs/v.list and docs/images/logo.svg, and the
# checks below hold only their form, so a changed colour, download page, banner or API host is a change of one file.
COLOR_RE = re.compile(r"#[0-9A-Fa-f]{6}")
BRANDED_PROFILE_FORMS = {
    "primary-color": COLOR_RE,
    "link-color": COLOR_RE,
    "link-color-dark": COLOR_RE,
    "web-root": re.compile(r"https://[A-Za-z0-9.-]+(?:/[A-Za-z0-9._-]+)*"),
    "download-page": re.compile(r"https://[A-Za-z0-9.-]+/\S*"),
    "download-title": re.compile(r"\S.*"),
}
PROJECT_MODULES = "aether-datafixers-*"
BOM_POM = "aether-datafixers-bom/pom.xml"
ACRONYM_RE = re.compile(r"\b[A-Z]{2,6}s?\b")
VARIABLE_RE = re.compile(r"%[A-Za-z][A-Za-z0-9_-]*%")
TOPIC_PATH_RE = re.compile(r".+/[^/]+\.topic(?:#[^#]+)?$")
SUPPRESSION_RE = re.compile(r"^\s*gate:\s*allow\s+([a-z0-9-]+)\s+-\s+(.+?)\s*$")
SCHEME_RE = re.compile(r"^[A-Za-z][A-Za-z0-9+.-]*:|^//")
TOPIC_REFERENCE_ATTRIBUTES = {"href", "from"}
INLINE_PLACEHOLDERS = {"code", "path", "shortcut", "control", "ui-path", "math"}
PAYLOADS = {
    "hub": {"section-starting-page"},
    "quickstart": {"code-block", "compare"},
    "tutorial": {"code-block", "compare", "procedure"},
    "howto": {"code-block", "compare", "procedure"},
    "concept": {"table", "code-block", "compare"},
    "reference": {"table", "deflist"},
    "troubleshooting": {"chapter"},
    "example": {"code-block", "compare", "table"},
    "upgrade": {"code-block", "compare", "table"},
}
PAYLOAD_LIMITS = {
    "hub": 40, "quickstart": 100, "tutorial": 100, "howto": 150, "concept": 200,
    "reference": 60, "troubleshooting": 60, "example": 150, "upgrade": 150,
}
BANNED_TITLES = {
    "overview", "introduction", "about", "basics", "general", "details", "miscellaneous", "summary", "conclusion",
    "best practices", "key takeaways", "next steps", "complete example",
}
CODE_LANGUAGES = {
    "java", "xml", "kotlin", "groovy", "json", "yaml", "toml", "properties", "shell", "console", "plain text", "plantuml",
}
# Short commands, build files, settings, and messages may be typed into a page. Java and JSON never may.
TYPED_LANGUAGES = {"shell", "console", "xml", "kotlin", "groovy", "yaml", "properties", "plain text"}
TYPED_LINES = 15
BANNED_ELEMENTS = {"br", "format", "inline-frame", "video", "api-doc"}
BOXES = {"note", "tip", "warning"}
BLOCKS = {"list", "deflist", "table", "code-block", "compare", "tabs", "procedure", "img", "plantuml"}
FULL_RULE_IDS = {
    "tree-sections", "tree-depth", "tree-breadth", "tree-order", "tree-reachable", "kind-one", "title-banned", "title-form", "hub-prose", "hub-cards", "tutorial-next",
    "concept-payload", "size-upper", "size-lower", "size-entry", "payload-distance", "lead-size",
    "lead-announce", "summary-present", "closing-seealso", "closing-next", "sentence-length",
    "sentence-median", "paragraph-size", "paragraph-run", "chapter-prose", "code-density", "block-intro",
    "block-adjacent", "paragraph-single", "concept-paragraphs", "chapter-content", "bold-run",
    "word-address", "word-first-person", "word-future", "word-passive", "word-filler", "word-timeless",
    "word-latin", "word-contraction", "word-may", "word-self-reference", "word-reader-first",
    "word-synonym", "word-acronym", "word-marks", "word-locator", "word-british", "planning",
    "tooltip-first", "heading-case", "heading-size", "heading-form", "heading-depth",
    "heading-single-child", "heading-text-between", "heading-unique", "heading-clean", "heading-front",
    "list-size", "list-depth", "list-item", "list-parallel", "list-deflist", "procedure-required",
    "procedure-title", "step-verb", "step-count", "step-size", "table-header", "table-empty", "table-cell",
    "table-columns", "table-series", "box-count", "box-size", "box-position", "link-text", "link-once",
    "link-count", "link-place", "link-api", "link-href-path", "seealso-category", "code-lang", "code-src", "code-lines",
    "code-width", "code-output", "code-noise", "code-names", "code-literals",
    "code-tabs", "diagram-language", "diagram-layout", "diagram-nodes", "diagram-label", "diagram-skin",
    "image-alt", "compare-form", "markup-format", "markup-name", "markup-ids", "markup-banned",
    "markup-schema", "markup-entity", "profile", "variables", "undefined-variable",
    "web-description",
}
WARNING_RULES = {
    "title-form", "tree-breadth", "size-lower", "sentence-median", "word-address", "word-passive",
    "word-reader-first", "word-synonym", "tooltip-first", "heading-form", "heading-front", "list-parallel",
    "step-verb", "step-count", "table-series", "code-output", "diagram-label", "concept-payload",
}
# Set once by main: the file names of planned pages without a topic, and whether every page must be there.
UNWRITTEN: set[str] = set()
COMPLETE = False
GLOBAL_RULE_IDS = {
    "kind-one", "markup-format", "profile", "tree-breadth", "tree-depth", "tree-order", "tree-reachable",
    "tree-sections", "variables", "web-description",
}
# What a search engine shows below the title: shorter says too little, longer is cut off.
WEB_DESCRIPTION_LENGTH = (70, 160)
UNSUPPRESSIBLE_PREFIXES = ("markup", "code-src", "planning", "site-")


@dataclass
class Comment:
    """One XML comment at its source line."""

    text: str
    line: int


@dataclass
class Node:
    """One parsed XML element with ordered mixed content and source position."""

    tag: str
    attrs: dict[str, str]
    line: int
    parent: Node | None = None
    parts: list[str | Node | Comment] = field(default_factory=list)

    @property
    def children(self) -> list[Node]:
        """Return direct element children."""
        return [part for part in self.parts if isinstance(part, Node)]


@dataclass(frozen=True)
class Page:
    """One page-inventory row."""

    id: str
    section: str
    group: str
    order: int
    file: str
    kind: str
    title: str
    stage: str
    state: str
    commit: str
    min_words: int | None
    max_words: int | None
    label: str
    sources: str
    depends: str
    line: int


@dataclass(frozen=True)
class Finding:
    """One page-gate or warning result."""

    path: Path
    line: int
    rule: str
    message: str
    warning: bool = False


@dataclass
class Document:
    """A parsed topic and its inventory context."""

    path: Path
    root: Node
    comments: list[Comment]
    entities: list[tuple[int, str]]
    page: Page | None
    generated: bool


class MalformedInput(ValueError):
    """A malformed input that prevents reliable checking."""


class TopicParser:
    """Parse a topic with Expat while retaining source lines and comments."""

    def parse(self, path: Path) -> tuple[Node, list[Comment], list[tuple[int, str]]]:
        """Parse one strict UTF-8 topic without loading its external document type."""
        try:
            text = path.read_text(encoding="utf-8", errors="strict")
        except (OSError, UnicodeError) as error:
            raise MalformedInput(f"{path}: cannot read as UTF-8: {error}") from error
        entities: list[tuple[int, str]] = []

        def rewrite_markup(chunk: str, offset: int) -> str:
            def replace_entity(match: re.Match[str]) -> str:
                name = match.group(1)
                if name in {"amp", "lt", "gt", "apos", "quot"}:
                    return match.group(0)
                entities.append((text.count("\n", 0, offset + match.start()) + 1, name))
                return "&amp;" + name + ";"

            return ENTITY_RE.sub(replace_entity, chunk)

        pieces: list[str] = []
        position = 0
        for raw_block in RAW_XML_BLOCK_RE.finditer(text):
            pieces.append(rewrite_markup(text[position:raw_block.start()], position))
            pieces.append(raw_block.group(0))
            position = raw_block.end()
        pieces.append(rewrite_markup(text[position:], position))
        parse_text = "".join(pieces)
        parser = expat.ParserCreate()
        parser.SetParamEntityParsing(expat.XML_PARAM_ENTITY_PARSING_NEVER)
        stack: list[Node] = []
        roots: list[Node] = []
        comments: list[Comment] = []

        def start(name: str, attrs: dict[str, str]) -> None:
            parent = stack[-1] if stack else None
            node = Node(name, dict(attrs), parser.CurrentLineNumber, parent)
            if parent is None:
                roots.append(node)
            else:
                parent.parts.append(node)
            stack.append(node)

        def end(_name: str) -> None:
            stack.pop()

        def data(value: str) -> None:
            if stack and value:
                if stack[-1].parts and isinstance(stack[-1].parts[-1], str):
                    stack[-1].parts[-1] += value
                else:
                    stack[-1].parts.append(value)

        def comment(value: str) -> None:
            item = Comment(value, parser.CurrentLineNumber)
            comments.append(item)
            if stack:
                stack[-1].parts.append(item)

        parser.StartElementHandler = start
        parser.EndElementHandler = end
        parser.CharacterDataHandler = data
        parser.CommentHandler = comment
        parser.ExternalEntityRefHandler = lambda *unused: 1
        try:
            parser.Parse(parse_text, True)
        except expat.ExpatError as error:
            raise MalformedInput(f"{path}:{error.lineno}: malformed XML: {error}") from error
        if len(roots) != 1:
            raise MalformedInput(f"{path}: expected one root element")
        return roots[0], comments, entities



# The path below the documentation host where the API documentation is published.
API_PATH = "/java/aether/datafixers"

def repository_root() -> Path:
    """Return the repository root containing this script."""
    return Path(__file__).resolve().parents[2]


def read_list(path: Path) -> list[str]:
    """Read non-comment entries from a word-list file."""
    try:
        return [
            line.strip() for line in path.read_text(encoding="utf-8", errors="strict").splitlines()
            if line.strip() and not line.lstrip().startswith("#")
        ]
    except (OSError, UnicodeError) as error:
        raise MalformedInput(f"{path}: cannot read word list: {error}") from error


def read_mapping(path: Path, header: tuple[str, str] | None = None) -> list[tuple[str, str]]:
    """Read a strict two-column tab-separated word mapping."""
    lines = read_list(path)
    if header is not None:
        if not lines or tuple(lines.pop(0).split("\t")) != header:
            raise MalformedInput(f"{path}: unexpected header")
    values: list[tuple[str, str]] = []
    for line_number, line in enumerate(lines, start=2 if header else 1):
        cells = line.split("\t")
        if len(cells) != 2 or not all(cells):
            raise MalformedInput(f"{path}:{line_number}: expected two non-empty cells")
        values.append((cells[0], cells[1]))
    return values


def read_pages(root: Path) -> list[Page]:
    """Read strict page rows needed by the content gate."""
    path = root / "build-config/docsite/PAGES.tsv"
    try:
        lines = path.read_text(encoding="utf-8", errors="strict").splitlines()
    except (OSError, UnicodeError) as error:
        raise MalformedInput(f"{path}: cannot read inventory: {error}") from error
    expected = (
        "id", "section", "group", "order", "file", "kind", "title", "stage", "state", "commit",
        "min_words", "max_words", "label", "sources", "depends",
    )
    if not lines or tuple(lines[0].split("\t")) != expected:
        raise MalformedInput(f"{path}: unexpected header")
    pages: list[Page] = []
    for line_number, line in enumerate(lines[1:], start=2):
        if not line:
            continue
        cells = line.split("\t")
        if len(cells) != len(expected):
            raise MalformedInput(f"{path}:{line_number}: expected {len(expected)} cells")
        row = dict(zip(expected, cells, strict=True))
        try:
            pages.append(
                Page(
                    row["id"], row["section"], row["group"], int(row["order"]), row["file"], row["kind"],
                    row["title"], row["stage"], row["state"], row["commit"],
                    None if row["min_words"] == "-" else int(row["min_words"]),
                    None if row["max_words"] == "-" else int(row["max_words"]),
                    row["label"], row["sources"], row["depends"], line_number,
                )
            )
        except ValueError as error:
            raise MalformedInput(f"{path}:{line_number}: invalid integer: {error}") from error
    return pages


def walk(node: Node) -> Iterator[Node]:
    """Yield an element and every descendant in document order."""
    yield node
    for child in node.children:
        yield from walk(child)


def ancestors(node: Node) -> Iterator[Node]:
    """Yield element ancestors from the parent outward."""
    value = node.parent
    while value is not None:
        yield value
        value = value.parent


def verbatim_text(node: Node) -> str:
    """Return element text without changing whitespace."""
    pieces: list[str] = []
    for part in node.parts:
        if isinstance(part, str):
            pieces.append(part)
        elif isinstance(part, Node):
            pieces.append(verbatim_text(part))
    return "".join(pieces)


def raw_text(node: Node, *, placeholders: bool = False) -> str:
    """Return element text, optionally replacing inline code-like elements."""
    pieces: list[str] = []
    for part in node.parts:
        if isinstance(part, str):
            pieces.append(part)
        elif isinstance(part, Node):
            if placeholders and part.tag in INLINE_PLACEHOLDERS:
                pieces.append(" X ")
            else:
                pieces.append(raw_text(part, placeholders=placeholders))
    return re.sub(r"\s+", " ", "".join(pieces)).strip()


def words(text: str) -> list[str]:
    """Return prose words under the site definition."""
    return WORD_RE.findall(VARIABLE_RE.sub(" X ", text))


def sentences(text: str) -> list[str]:
    """Split prose sentences while preserving versions and initials."""
    value = re.sub(
        r"(?<=\d)\.(?=\d)", "\u2024",
        re.sub(r"\b([A-Z])\.(?=\s+[A-Z])", lambda match: match.group(1) + "\u2024", text.strip()),
    )
    pieces = re.split(r"(?<=[.!?])\s+(?=[A-Z0-9X])", value)
    return [piece.replace("\u2024", ".").strip() for piece in pieces if piece.strip()]


PROSE_BARE_CONTAINERS = {"li", "step", "def", "td", "th", "note", "tip", "warning", "chapter"}
PROSE_EXCLUDED_CONTAINERS = {"code-block", "seealso", "section-starting-page", "link-summary", "card-summary", "web-summary", "title"}
PROSE_BLOCK_CHILDREN = {"p", "list", "deflist", "table", "procedure", "code-block", "compare", "tabs", "chapter", "img"}


def prose_node_text(node: Node) -> str:
    """Return one prose unit without its nested structural blocks."""
    pieces: list[str] = []
    for part in node.parts:
        if isinstance(part, str):
            pieces.append(part)
        elif isinstance(part, Node) and part.tag in INLINE_PLACEHOLDERS:
            pieces.append(" X ")
        elif isinstance(part, Node) and part.tag not in PROSE_BLOCK_CHILDREN and part.tag not in PROSE_EXCLUDED_CONTAINERS:
            pieces.append(prose_node_text(part))
    return re.sub(r"\s+", " ", "".join(pieces)).strip()


def container_prose_text(node: Node) -> str:
    """Return direct prose for a mixed container, including its paragraph children."""
    pieces = [prose_node_text(node)]
    pieces.extend(raw_text(child, placeholders=True) for child in find_children(node, "p"))
    return re.sub(r"\s+", " ", " ".join(piece for piece in pieces if piece)).strip()


def has_bare_prose(node: Node) -> bool:
    """Return whether one prose container owns text outside paragraph children."""
    return bool(prose_node_text(node))


def prose_nodes(document: Document) -> list[Node]:
    """Return paragraphs and bare text-bearing blocks that count as prose."""
    result: list[Node] = []
    for node in walk(document.root):
        if any(parent.tag in PROSE_EXCLUDED_CONTAINERS for parent in ancestors(node)):
            continue
        if node.tag == "p" or (node.tag in PROSE_BARE_CONTAINERS and has_bare_prose(node)):
            result.append(node)
    return result


def prose_text(document: Document) -> str:
    """Return every prose unit in document order."""
    return " ".join(prose_node_text(node) for node in prose_nodes(document))


def direct_element_parts(node: Node) -> list[Node]:
    """Return direct child elements in order."""
    return [part for part in node.parts if isinstance(part, Node)]


def preceding_element(node: Node) -> Node | None:
    """Return the previous sibling element."""
    if node.parent is None:
        return None
    siblings = direct_element_parts(node.parent)
    position = next(index for index, sibling in enumerate(siblings) if sibling is node)
    return siblings[position - 1] if position > 0 else None


def find_children(node: Node, tag: str) -> list[Node]:
    """Return direct child elements with one tag."""
    return [child for child in node.children if child.tag == tag]


def suppression_for(node: Node, rule: str) -> tuple[bool, str | None]:
    """Return whether the direct preceding comment suppresses one rule."""
    if node.parent is None:
        return False, None
    parts = node.parent.parts
    index = next((position for position, part in enumerate(parts) if part is node), None)
    if index is None:
        return False, None
    for part in reversed(parts[:index]):
        if isinstance(part, str) and not part.strip():
            continue
        if isinstance(part, Comment):
            match = SUPPRESSION_RE.match(part.text)
            if match and match.group(1) == rule:
                return True, match.group(2)
        break
    return False, None


class Schema:
    """The element vocabulary and required attributes from the vendored topic schema."""

    NS = "{http://www.w3.org/2001/XMLSchema}"

    def __init__(self, path: Path) -> None:
        try:
            root = ET.parse(path).getroot()
        except (OSError, ET.ParseError) as error:
            raise MalformedInput(f"{path}: cannot parse schema: {error}") from error
        self.elements = {
            element.attrib["name"]
            for element in root.iter(self.NS + "element")
            if "name" in element.attrib
        }
        self.global_elements = {
            element.attrib["name"]: element
            for element in root.findall(self.NS + "element")
            if "name" in element.attrib
        }
        self.types = {
            element.attrib["name"]: element
            for element in root.findall(self.NS + "complexType")
            if "name" in element.attrib
        }
        self.groups = {
            element.attrib["name"]: element
            for element in root.findall(self.NS + "attributeGroup")
            if "name" in element.attrib
        }
        declarations: dict[str, list[ET.Element]] = {}
        for element in root.iter(self.NS + "element"):
            if "name" in element.attrib:
                declarations.setdefault(element.attrib["name"], []).append(element)
        self.attributes = {
            name: set().union(*(self._attributes_of(declaration, set()) for declaration in members))
            for name, members in declarations.items()
        }
        self.required = {name: self._required_for(declaration, set()) for name, declaration in self.global_elements.items()}

    def _attributes_of(self, declaration: ET.Element, seen: set[int]) -> set[str]:
        """Collect the attributes an element declares itself or takes from its type, base type, and attribute groups."""
        if id(declaration) in seen:
            return set()
        seen.add(id(declaration))
        found: set[str] = set()
        linked = [self.types.get(declaration.attrib.get("type", ""))]
        # Attributes of child elements declared inside this one belong to them, not to this element.
        pending = list(declaration)
        while pending:
            node = pending.pop()
            if node.tag == self.NS + "element":
                continue
            if node.tag == self.NS + "attribute":
                found.add(node.attrib.get("name") or node.attrib.get("ref", ""))
            elif node.tag == self.NS + "attributeGroup":
                linked.append(self.groups.get(node.attrib.get("ref", "")))
            elif node.tag in {self.NS + "extension", self.NS + "restriction"}:
                linked.append(self.types.get(node.attrib.get("base", "")))
            pending.extend(node)
        for target in linked:
            if target is not None:
                found |= self._attributes_of(target, seen)
        return found

    def _required_for(self, declaration: ET.Element, seen: set[int]) -> set[str]:
        """Collect required attributes through named types and attribute groups."""
        if id(declaration) in seen:
            return set()
        seen = set(seen)
        seen.add(id(declaration))
        required = {
            attribute.attrib.get("name") or attribute.attrib.get("ref", "")
            for attribute in declaration.iter(self.NS + "attribute")
            if attribute.attrib.get("use") == "required"
        }
        required.discard("")
        type_name = declaration.attrib.get("type")
        if type_name in self.types:
            required.update(self._required_for(self.types[type_name], seen))
        for extension in declaration.iter(self.NS + "extension"):
            base = extension.attrib.get("base")
            if base in self.types:
                required.update(self._required_for(self.types[base], seen))
        for group in declaration.iter(self.NS + "attributeGroup"):
            reference = group.attrib.get("ref")
            if reference in self.groups:
                required.update(self._required_for(self.groups[reference], seen))
        return required


def finding(document: Document, node: Node, rule: str, message: str, warning: bool | None = None) -> Finding:
    """Construct one finding, applying a valid local suppression when permitted."""
    is_warning = rule in WARNING_RULES if warning is None else warning
    suppressed, reason = suppression_for(node, rule)
    if suppressed:
        if len(reason or "") < 15:
            return Finding(document.path, node.line, "suppression", f"suppression for {rule} needs a 15-character reason")
        if rule.startswith(UNSUPPRESSIBLE_PREFIXES):
            return Finding(document.path, node.line, "suppression", f"{rule} cannot be suppressed")
        return Finding(document.path, node.line, rule, f"suppressed: {message}; reason: {reason}", True)
    return Finding(document.path, node.line, rule, message, is_warning)


def load_generator_module(path: Path, name: str) -> object:
    """Load one hyphenated generator script as an isolated Python module."""
    specification = importlib.util.spec_from_file_location(name, path)
    if specification is None or specification.loader is None:
        raise ImportError(f"cannot load {path}")
    # Writers run this in parallel in their working tree; no compiled copy of a script may stay behind there.
    sys.dont_write_bytecode = True
    module = importlib.util.module_from_spec(specification)
    sys.modules[name] = module
    specification.loader.exec_module(module)
    return module


@cache
def registered_generated_topics(root: Path) -> dict[str, str]:
    """Return generated topic paths and their required generator markers."""
    if not (root / "docs/topics").is_dir():
        return {}
    try:
        glossary_generator = load_generator_module(
            root / "build-config/docsite/gen-glossary.py", "docsite_gen_glossary",
        )
        glossary = {"reference/glossary.topic": glossary_generator.render(glossary_generator.read_terms(root))}
    except (ImportError, OSError, ValueError) as error:
        raise MalformedInput(f"cannot determine generated topics: {error}") from error
    outputs = glossary
    markers: dict[str, str] = {}
    for relative, content in outputs.items():
        match = re.search(r"<!--\s*(Generated by build-config/docsite/.+?\.py\. Do not edit\.)\s*-->", content)
        if match is None:
            raise MalformedInput(f"registered generator output {relative} has no generator marker")
        markers[relative] = match.group(1)
    return markers


def parse_documents(root: Path, pages: list[Page], broken: list[Finding]) -> list[Document]:
    """Parse every topic and attach its inventory and generator context; a malformed topic becomes a finding."""
    parser = TopicParser()
    by_file = {page.file: page for page in pages}
    documents: list[Document] = []
    topics = root / "docs/topics"

    def registered() -> dict[str, str]:
        """Return the generator registry, computed only once a generated row asks for it."""
        return registered_generated_topics(root)

    for path in sorted(topics.rglob("*.topic")):
        relative = path.relative_to(topics).as_posix()
        try:
            root_node, comments, entities = parser.parse(path)
        except MalformedInput as error:
            broken.append(Finding(path, 1, "markup-format", str(error)))
            continue
        page = by_file.get(relative)
        marker = comments[0].text.strip() if comments else ""
        generated = page is not None and page.state == "generated" and registered().get(relative) == marker
        documents.append(Document(path, root_node, comments, entities, page, generated))
    return documents


def replace_variables(value: str, variables: dict[str, str]) -> str:
    """Apply the local variables passed by one include element."""
    result = value
    for name, replacement in variables.items():
        result = result.replace("%" + name + "%", replacement)
    return result


def clone_expanded(
    node: Node,
    parent: Node | None,
    documents: dict[str, Document],
    variables: dict[str, str] | None = None,
    source_line: int | None = None,
    shared: bool = False,
) -> Node:
    """Clone one tree while replacing library includes with their snippet contents."""
    values = variables or {}
    attrs = {name: replace_variables(value, values) for name, value in node.attrs.items()}
    if shared:
        attrs["_shared-source"] = "true"
    clone = Node(node.tag, attrs, source_line or node.line, parent)
    for part in node.parts:
        if isinstance(part, str):
            clone.parts.append(replace_variables(part, values))
        elif isinstance(part, Comment):
            clone.parts.append(Comment(part.text, source_line or part.line))
        elif part.tag == "include":
            source = documents.get(PurePosixPath(part.attrs.get("from", "")).name)
            element_id = part.attrs.get("element-id")
            snippet = None if source is None else next(
                (candidate for candidate in walk(source.root) if candidate.attrs.get("id") == element_id), None
            )
            passed = {
                child.attrs.get("name", ""): child.attrs.get("value", "")
                for child in find_children(part, "var")
                if child.attrs.get("name")
            }
            if snippet is None:
                clone.parts.append(clone_expanded(part, clone, documents, values, source_line, shared))
                continue
            for content in snippet.parts:
                if isinstance(content, str):
                    if content.strip():
                        clone.parts.append(replace_variables(content, passed))
                elif isinstance(content, Comment):
                    clone.parts.append(Comment(content.text, part.line))
                else:
                    clone.parts.append(clone_expanded(content, clone, documents, passed, part.line, True))
        else:
            clone.parts.append(clone_expanded(part, clone, documents, values, source_line, shared))
    return clone


def expanded_document(document: Document, documents: list[Document]) -> Document:
    """Return a content-walk copy with library includes resolved before checking."""
    by_name = {candidate.path.name: candidate for candidate in documents}
    expanded = clone_expanded(document.root, None, by_name)
    return Document(document.path, expanded, document.comments, document.entities, document.page, document.generated)


def validate_schema(document: Document, schema: Schema) -> list[Finding]:
    """Check XML entities, element names, and required attributes."""
    found = [
        Finding(document.path, line, "markup-entity", f"named entity &{name}; is not allowed")
        for line, name in document.entities
    ]
    for node in walk(document.root):
        if node.tag not in schema.elements:
            found.append(finding(document, node, "markup-schema", f"unknown element <{node.tag}>", False))
            continue
        known = schema.attributes[node.tag]
        for attribute in node.attrs:
            if attribute not in known and not attribute.startswith(("xmlns", "xsi:", "xml:")):
                found.append(finding(document, node, "markup-schema", f"<{node.tag}> has no attribute {attribute}", False))
        for attribute in sorted(schema.required.get(node.tag, set()) - set(node.attrs)):
            found.append(finding(document, node, "markup-schema", f"<{node.tag}> needs attribute {attribute}", False))
    return found


def validate_markup(document: Document, root: Path) -> list[Finding]:
    """Check file identity, stable identifiers, banned markup, labels, and planning references."""
    found: list[Finding] = []
    node = document.root
    name = document.path.stem
    if document.path.suffix != ".topic" or not re.fullmatch(r"[a-z0-9-]+", name):
        found.append(finding(document, node, "markup-name", "topic file name must contain lower-case letters, digits, and dashes", False))
    if node.tag != "topic" or node.attrs.get("id") != name:
        found.append(finding(document, node, "markup-name", f"topic id must equal file name {name!r}", False))
    identifiers: dict[str, Node] = {}
    for child in walk(node):
        identifier = child.attrs.get("id")
        if child.tag in {"chapter", "procedure", "def"} and not identifier:
            found.append(finding(document, child, "markup-ids", f"<{child.tag}> needs an id", False))
        if identifier:
            if identifier in identifiers:
                found.append(finding(document, child, "markup-ids", f"duplicate id {identifier!r}", False))
            identifiers[identifier] = child
        if child.tag in BANNED_ELEMENTS:
            found.append(finding(document, child, "markup-banned", f"<{child.tag}> is not allowed", False))
        if child.tag in {"img", "code-block", "a"}:
            source = child.attrs.get("src") or child.attrs.get("href") or ""
            if child.tag != "a" and SCHEME_RE.match(source):
                found.append(finding(document, child, "markup-banned", f"remote source {source!r} is not allowed", False))
        if "include-lines" in child.attrs or "include-symbol" in child.attrs:
            found.append(finding(document, child, "markup-banned", "include-lines and include-symbol are not allowed", False))
        if child.tag == "include":
            source_name = PurePosixPath(child.attrs.get("from", "")).name
            source_paths = list((root / "docs/topics").rglob(source_name)) if source_name else []
            element_id = child.attrs.get("element-id")
            if len(source_paths) != 1 or not element_id:
                found.append(finding(document, child, "markup-schema", "include source and element-id must resolve once", False))
            elif not re.search(r'\bid="' + re.escape(element_id) + r'"', source_paths[0].read_text(encoding="utf-8")):
                found.append(finding(document, child, "markup-schema", f"include element {element_id!r} does not exist", False))
    source_text = document.path.read_text(encoding="utf-8", errors="strict")
    authored_text = source_text.replace('xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"', "")
    # A configuration sample may hold an http: value as data; only text outside code may not name the scheme.
    authored_text = re.sub(r"<!\[CDATA\[.*?\]\]>", "", authored_text, flags=re.DOTALL)
    authored_text = re.sub(r"<code>[^<]*</code>", "", authored_text)
    if "http:" in authored_text:
        found.append(finding(document, node, "markup-banned", "http: is not allowed", False))
    marker = document.comments[0].text.strip() if document.comments else ""
    has_marker = marker.startswith("Generated by build-config/docsite/")
    try:
        relative_topic = document.path.relative_to(root / "docs/topics").as_posix()
    except ValueError:
        relative_topic = ""
    # The registry runs the generators; a topic that neither carries a marker nor is inventoried as generated
    # never needs it, so a tree without generated pages is checked without them.
    is_generated_row = document.page is not None and document.page.state == "generated"
    registered_marker = registered_generated_topics(root).get(relative_topic) if has_marker or is_generated_row else None
    if document.page is not None and (document.page.state == "generated") != has_marker:
        found.append(finding(document, node, "markup-schema", "generated state and generated marker must agree", False))
    if has_marker and marker != registered_marker:
        found.append(finding(document, node, "markup-schema", "generated marker is not produced for this topic", False))
    if document.page is not None and document.page.state == "generated" and marker != registered_marker:
        found.append(finding(document, node, "markup-schema", "generated topic does not match a registered generator", False))
    planning_patterns = read_list(root / "build-config/docsite/words/planning.txt")
    for pattern in planning_patterns:
        match = re.search(pattern, source_text, re.IGNORECASE if pattern.islower() else 0)
        if match:
            line = source_text.count("\n", 0, match.start()) + 1
            found.append(Finding(document.path, line, "planning", f"planning reference {match.group(0)!r}"))
    return found


def heading_of(node: Node) -> str:
    """Return a heading from its attribute or its title child, without the code in it."""
    if "title" in node.attrs:
        return node.attrs["title"]
    title = next(iter(find_children(node, "title")), None)
    return "" if title is None else " ".join(raw_text(title, placeholders=True).replace(" X ", " ").removesuffix(" X").split())


def validate_titles(document: Document, root: Path) -> list[Finding]:
    """Check page and structural heading forms."""
    found: list[Finding] = []
    proper = set(read_list(root / "build-config/docsite/words/proper-nouns.txt"))
    allowed_acronyms = {line.split("\t", 1)[0] for line in read_list(root / "build-config/docsite/words/acronyms.txt")}
    title_nodes: list[tuple[Node, str]] = [(document.root, document.root.attrs.get("title", ""))]
    title_nodes.extend((node, heading_of(node)) for node in walk(document.root) if node.tag in {"chapter", "procedure"})
    seen: dict[str, Node] = {}
    if document.page is not None:
        page_title = document.root.attrs.get("title", "")
        page_words = words(page_title)
        wrong_form = document.page.kind == "howto" and page_words and (
            page_words[0] in {"A", "An", "The", "How"} or page_words[0].endswith("ing")
        )
        if wrong_form:
            found.append(finding(document, document.root, "title-form", f"title form does not fit {document.page.kind}"))
    for node, title in title_nodes:
        title_words = words(title)
        # A troubleshooting heading is the message or the symptom as the reader sees it.
        literal = document.page is not None and document.page.kind == "troubleshooting" and node is not document.root
        if title.casefold() in BANNED_TITLES:
            found.append(finding(document, node, "title-banned", f"banned title {title!r}", False))
        longest, most_words = (110, 18) if literal else (60, 9)
        if len(title) > longest or len(title_words) > most_words:
            found.append(finding(document, node, "heading-size", f"heading exceeds {longest} characters or {most_words} words", False))
        if (title.endswith((".", ":", "!")) and not literal) or any(isinstance(part, Node) for part in node.parts if node.tag == "title"):
            found.append(finding(document, node, "heading-clean", f"unclean heading {title!r}", False))
        for position, word in enumerate([] if literal else title_words):
            starts_lower = position == 0 and word[:1].islower()
            starts_upper = position > 0 and word[:1].isupper()
            if (starts_lower or starts_upper) and word not in proper and word.rstrip("s") not in allowed_acronyms:
                found.append(finding(document, node, "heading-case", f"heading is not sentence case at {word!r}", False))
                break
        key = title.casefold()
        if node.tag in {"chapter", "procedure"} and key:
            if key in seen:
                found.append(finding(document, node, "heading-unique", f"duplicate heading {title!r}", False))
            seen[key] = node
        if title.startswith(("How to ", "Using ", "Working with ", "About ", "Understanding ")):
            found.append(finding(document, node, "heading-front", f"heading starts weakly: {title!r}"))
        if node.tag in {"chapter", "procedure"} and title_words:
            first = title_words[0]
            kind = document.page.kind if document.page else ""
            verbs = set(read_list(root / "build-config/docsite/words/verbs.txt"))
            task_kind = kind in {"howto", "tutorial", "quickstart"} or node.tag == "procedure"
            if (task_kind and (first in {"A", "An", "The"} or first.endswith("ing"))) or (
                kind in {"concept", "reference"} and first in verbs
            ):
                found.append(finding(document, node, "heading-form", f"heading form does not fit {kind}"))
    chapters = [node for node in walk(document.root) if node.tag == "chapter"]
    for chapter in chapters:
        depth = sum(1 for parent in ancestors(chapter) if parent.tag == "chapter") + 1
        if depth > 2:
            found.append(finding(document, chapter, "heading-depth", "chapter nesting exceeds two levels", False))
        subchapters = find_children(chapter, "chapter")
        if len(subchapters) == 1:
            found.append(finding(document, chapter, "heading-single-child", "chapter has one sub-chapter", False))
        if subchapters:
            elements = direct_element_parts(chapter)
            if elements and elements[0].tag == "chapter":
                found.append(finding(document, chapter, "heading-text-between", "text must precede a sub-chapter", False))
    return found


def lead_nodes(document: Document) -> list[Node]:
    """Return direct lead paragraphs before the first payload-like block."""
    lead: list[Node] = []
    for node in document.root.children:
        if node.tag in {"link-summary", "card-summary", "web-summary", "primary-label", "secondary-label", "show-structure"}:
            continue
        if node.tag == "p":
            lead.append(node)
            continue
        break
    return lead


def validate_anatomy(document: Document) -> list[Finding]:
    """Check lead, summaries, closing links, page size, and payload placement."""
    if document.page is None or document.path.name == "lib.topic":
        return []
    page = document.page
    found: list[Finding] = []
    root = document.root
    if page.kind != "hub":
        lead = lead_nodes(document)
        lead_text = " ".join(raw_text(node, placeholders=True) for node in lead)
        sentence_count = len(sentences(lead_text))
        if not 1 <= sentence_count <= 3 or len(words(lead_text)) > 50:
            found.append(finding(document, lead[0] if lead else root, "lead-size", "lead must have 1 to 3 sentences and at most 50 words", False))
        self_phrases = [value.casefold() for value in read_list(repository_root() / "build-config/docsite/words/self-reference.txt")]
        if any(phrase in lead_text.casefold() for phrase in self_phrases):
            found.append(finding(document, lead[0] if lead else root, "lead-announce", "lead announces or points around the page", False))
    summaries = find_children(root, "link-summary")
    descriptions = [node for node in walk(root) if node.tag == "description"]
    if page.kind == "hub":
        if len(descriptions) != 1 or len(sentences(raw_text(descriptions[0]))) != 1:
            found.append(finding(document, root, "summary-present", "hub needs one one-sentence description", False))
    elif len(summaries) != 1 or len(sentences(raw_text(summaries[0]))) != 1:
        found.append(finding(document, root, "summary-present", "page needs one one-sentence link-summary", False))
    if not document.generated and page.kind != "hub":
        seealso = find_children(root, "seealso")
        links = [node for node in walk(seealso[0]) if node.tag == "a"] if len(seealso) == 1 else []
        # A page that has nothing useful to add ends without see-also links.
        if len(seealso) > 1 or (seealso and not 1 <= len(links) <= 5):
            found.append(finding(document, root, "closing-seealso", "page may have one closing seealso with 1 to 5 links", False))
        elif seealso:
            seealso_targets = {link.attrs.get("href", "") + "#" + link.attrs.get("anchor", "") for link in links}
            body_targets = {
                link.attrs.get("href", "") + "#" + link.attrs.get("anchor", "")
                for link in walk(root)
                if link.tag == "a" and not any(parent.tag == "seealso" for parent in ancestors(link))
            }
            if seealso_targets & body_targets:
                found.append(finding(document, seealso[0], "closing-seealso", "see-also target is already linked in the body", False))
        next_categories = [node for node in walk(root) if node.tag == "category" and node.attrs.get("ref") == "next"]
        needs_next = page.id in {"GS-install", "GS-quickstart"} or page.kind == "tutorial"
        if needs_next:
            valid = len(next_categories) == 1 and len(find_children(next_categories[0], "a")) == 1
            if not valid or find_children(next_categories[0].parent, "category")[0] is not next_categories[0]:
                rule = "tutorial-next" if page.kind == "tutorial" else "closing-next"
                message = "tutorial needs exactly one next link first" if page.kind == "tutorial" else "sequenced page needs one next link first"
                found.append(finding(document, root, rule, message, False))
        elif next_categories:
            found.append(finding(document, next_categories[0], "closing-next", "only sequenced pages use the next category", False))
    count = len(words(prose_text(document)))
    if page.max_words is not None and count > page.max_words:
        found.append(finding(document, root, "size-upper", f"page has {count} prose words; maximum is {page.max_words}", False))
    if page.min_words is not None and count < page.min_words:
        found.append(finding(document, root, "size-lower", f"page has {count} prose words; minimum is {page.min_words}"))
    if page.kind == "reference":
        entries = [node for node in walk(root) if node.tag == "def"]
        entries.extend(
            row for table in [node for node in walk(root) if node.tag == "table"]
            for row in find_children(table, "tr")[1:]
        )
        for entry in entries:
            entry_words = len(words(raw_text(entry, placeholders=True)))
            if entry_words > 40:
                found.append(finding(document, entry, "size-entry", f"reference entry has {entry_words} prose words", False))
    if page.kind == "troubleshooting":
        for chapter in find_children(root, "chapter"):
            chapter_words = sum(
                len(words(raw_text(node, placeholders=True)))
                for node in walk(chapter) if node.tag == "p"
            )
            if chapter_words > 150:
                found.append(finding(document, chapter, "size-entry", f"symptom has {chapter_words} prose words", False))
    payload_tags = PAYLOADS.get(page.kind, set())
    before = 0
    first: Node | None = None
    for node in walk(root):
        if node.tag in payload_tags:
            first = node
            break
        if node.tag == "p" and not any(parent.tag in {"table", "seealso", "section-starting-page"} for parent in ancestors(node)):
            before += len(words(raw_text(node, placeholders=True)))
    if first is None and page.kind == "concept":
        found.append(finding(document, root, "concept-payload", "concept page shows no data, table, or diagram"))
    if first is not None and before > PAYLOAD_LIMITS.get(page.kind, 10**9):
        found.append(finding(document, first, "payload-distance", f"payload starts after {before} prose words", False))
    if page.kind == "hub":
        for spotlight in [node for node in walk(root) if node.tag == "spotlight"]:
            if len(spotlight.children) != 2:
                found.append(finding(document, spotlight, "hub-cards", "spotlight needs exactly two cards", False))
        if count > 150:
            found.append(finding(document, root, "hub-prose", f"hub has {count} prose words", False))
        card_links = [node for node in walk(root) if node.tag in {"a", "card"} and any(parent.tag in {"spotlight", "primary", "secondary", "cards"} for parent in ancestors(node))]
        if len(card_links) > 14:
            found.append(finding(document, root, "hub-cards", f"hub has {len(card_links)} cards", False))
        for links in [node for node in walk(root) if node.tag == "links"]:
            for group in find_children(links, "group"):
                count_links = len(find_children(group, "a"))
                if not 2 <= count_links <= 7:
                    found.append(finding(document, group, "hub-cards", f"link group has {count_links} links", False))
    return found


def validate_density(document: Document) -> list[Finding]:
    """Check sentence, paragraph, chapter, and block density."""
    if document.page is None:
        return []
    found: list[Finding] = []
    paragraphs = prose_nodes(document)
    all_sentences: list[str] = []
    for paragraph in paragraphs:
        text = prose_node_text(paragraph)
        paragraph_sentences = sentences(text)
        all_sentences.extend(paragraph_sentences)
        for sentence in paragraph_sentences:
            if len(words(sentence)) > 25:
                found.append(finding(document, paragraph, "sentence-length", f"sentence has {len(words(sentence))} words", False))
        if len(paragraph_sentences) > 4 or len(words(text)) > 80:
            found.append(finding(document, paragraph, "paragraph-size", "paragraph exceeds 4 sentences or 80 words", False))
    if all_sentences:
        median = statistics.median(len(words(sentence)) for sentence in all_sentences)
        if median > 15:
            found.append(finding(document, document.root, "sentence-median", f"median sentence length is {median:g} words"))
    for parent in walk(document.root):
        children = direct_element_parts(parent)
        paragraph_run = single_run = 0
        previous_kind = ""
        for child in children:
            if child.tag == "p":
                paragraph_run += 1
                single_run = single_run + 1 if len(sentences(raw_text(child, placeholders=True))) == 1 else 0
                if paragraph_run > 3:
                    found.append(finding(document, child, "paragraph-run", "more than three sibling paragraphs appear in a row", False))
                if single_run > 2:
                    found.append(finding(document, child, "paragraph-single", "more than two one-sentence paragraphs appear in a row", False))
            else:
                paragraph_run = single_run = 0
            if child.tag in {"list", "table"} | BOXES and child.tag == previous_kind:
                found.append(finding(document, child, "block-adjacent", f"adjacent {child.tag} blocks need prose between them", False))
            previous_kind = child.tag
            if child.tag in BLOCKS:
                previous = preceding_element(child)
                exempt_output = child.tag == "code-block" and child.attrs.get("lang") == "plain text" and previous is not None and previous.tag == "code-block"
                exempt_tab = parent.tag == "tab" and children and children[0] is child and parent.parent is not None and preceding_element(parent.parent) is not None and preceding_element(parent.parent).tag == "p"
                if not exempt_output and not exempt_tab and parent.tag != "compare" and (previous is None or previous.tag != "p"):
                    found.append(finding(document, child, "block-intro", f"<{child.tag}> needs an introductory paragraph", False))
    for chapter in [node for node in walk(document.root) if node.tag == "chapter"]:
        own_paragraphs = find_children(chapter, "p")
        own_words = sum(len(words(raw_text(node, placeholders=True))) for node in own_paragraphs)
        if own_words > 300:
            found.append(finding(document, chapter, "chapter-prose", f"chapter has {own_words} direct prose words", False))
        own_sentences = sum(len(sentences(raw_text(node, placeholders=True))) for node in own_paragraphs)
        own_blocks = [child for child in direct_element_parts(chapter) if child.tag not in {"p", "chapter"}]
        if own_sentences < 1 or (len(own_blocks) == 1 and own_blocks[0].tag in {"list", "table"} and not own_paragraphs):
            found.append(finding(document, chapter, "chapter-content", "chapter needs a sentence of its own", False))
    if document.page.kind in {"quickstart", "tutorial", "howto", "example"}:
        prose_count = len(words(prose_text(document)))
        code_count = len([node for node in walk(document.root) if node.tag == "code-block"])
        if code_count == 0 or prose_count / code_count > 300:
            found.append(finding(document, document.root, "code-density", "page needs at least one code block per 300 prose words", False))
    if document.page.kind == "concept":
        direct_words = 0
        total = len(words(prose_text(document)))
        for paragraph in paragraphs:
            if paragraph.parent is document.root or (paragraph.parent is not None and paragraph.parent.tag == "chapter"):
                direct_words += len(words(raw_text(paragraph, placeholders=True)))
        if total and direct_words / total < 0.4:
            found.append(finding(document, document.root, "concept-paragraphs", "fewer than 40% of concept words are in direct paragraphs", False))
    bold_words = sum(len(words(raw_text(node))) for node in walk(document.root) if node.tag == "b")
    total_words = max(1, len(words(prose_text(document))))
    for bold in [node for node in walk(document.root) if node.tag == "b"]:
        text = raw_text(bold)
        parent_text = raw_text(bold.parent) if bold.parent else ""
        if len(words(text)) > 5 or text in sentences(parent_text) or text == parent_text:
            found.append(finding(document, bold, "bold-run", "bold run is too long or replaces structure", False))
    if bold_words / total_words > 0.1:
        found.append(finding(document, document.root, "bold-run", "more than 10% of prose is bold", False))
    return found


def phrase_matches(text: str, phrase: str) -> bool:
    """Return whether one literal phrase occurs on word boundaries, ignoring case."""
    return re.search(r"(?<![A-Za-z0-9_])" + re.escape(phrase) + r"(?![A-Za-z0-9_])", text, flags=re.IGNORECASE) is not None


def remove_allowed_phrases(text: str, allowed: list[str]) -> str:
    """Replace exact allow-listed phrases before wording rules inspect their component words."""
    result = text
    for phrase in sorted(allowed, key=len, reverse=True):
        result = re.sub(
            r"(?<![A-Za-z0-9_])" + re.escape(phrase) + r"(?![A-Za-z0-9_])",
            " ", result, flags=re.IGNORECASE,
        )
    return result


def first_phrase_context(node: Node, phrase: str, in_matching_tooltip: bool = False) -> tuple[bool, bool]:
    """Return whether a phrase first occurs below a node and whether that occurrence is in its tooltip."""
    inside = in_matching_tooltip or (node.tag == "tooltip" and node.attrs.get("term") == phrase)
    for part in node.parts:
        if isinstance(part, str) and phrase_matches(part, phrase):
            return True, inside
        if isinstance(part, Node):
            found, tooltip = first_phrase_context(part, phrase, inside)
            if found:
                return True, tooltip
    return False, False


def validate_wording(document: Document, root: Path) -> list[Finding]:
    """Check plain-language vocabulary and glossary-tooltip use."""
    found: list[Finding] = []
    paragraphs = prose_nodes(document)
    lead = {id(node) for node in lead_nodes(document)}
    allow = [value.casefold() for value in read_list(root / "build-config/docsite/words/allow.txt")]
    lists = {
        "word-first-person": read_list(root / "build-config/docsite/words/first-person.txt"),
        "word-filler": read_list(root / "build-config/docsite/words/filler.txt"),
        "word-timeless": read_list(root / "build-config/docsite/words/timeless.txt"),
        "word-latin": read_list(root / "build-config/docsite/words/latin.txt"),
        "word-self-reference": read_list(root / "build-config/docsite/words/self-reference.txt"),
        "word-locator": read_list(root / "build-config/docsite/words/locators.txt"),
    }
    lists["word-address"] = ["the user", "the developer", "users", "developers", "the reader"]
    lists["word-future"] = ["will", "won't", "going to", "shall"]
    lists["word-may"] = ["may"]
    for paragraph in paragraphs:
        text = raw_text(paragraph, placeholders=True)
        checked_text = remove_allowed_phrases(text, allow)
        for rule, entries in lists.items():
            for entry in entries:
                if rule == "word-self-reference" and id(paragraph) in lead:
                    continue
                if rule == "word-first-person" and entry == "us":
                    matches = re.search(r"(?<![A-Za-z0-9_])(?:us|Us)(?![A-Za-z0-9_])", checked_text)
                else:
                    matches = phrase_matches(checked_text, entry)
                if matches:
                    found.append(finding(document, paragraph, rule, f"prose contains {entry!r}"))
        if re.search(r"\b\w+(?:n't|n’t|'re|’re|'ve|’ve|'ll|’ll|'d|’d)\b|\b(?:it's|it’s|that's|that’s|there's|there’s|let's|let’s)\b", checked_text, flags=re.IGNORECASE):
            found.append(finding(document, paragraph, "word-contraction", "prose contains a contraction", False))
        if "!" in text or re.search("[\U0001F300-\U0001FAFF\u2600-\u27BF]", text):
            found.append(finding(document, paragraph, "word-marks", "prose contains an exclamation mark or emoji", False))
        if any(
            re.match(r"^(?:The library|Datafixers|Aether Datafixers|%product%)\s+(?:allows|lets|enables|provides the ability)\b", sentence)
            for sentence in sentences(checked_text)
        ):
            found.append(finding(document, paragraph, "word-reader-first", "sentence starts from the framework rather than the reader"))
    synonyms = read_mapping(root / "build-config/docsite/words/synonyms.tsv", ("discouraged", "preferred"))
    body = prose_text(document)
    checked_body = remove_allowed_phrases(body, allow)
    for old, preferred in synonyms:
        if phrase_matches(checked_body, old):
            found.append(finding(document, document.root, "word-synonym", f"prefer {preferred!r} to {old!r}"))
    for british, american in read_mapping(root / "build-config/docsite/words/british.txt"):
        if phrase_matches(checked_body, british):
            found.append(finding(document, document.root, "word-british", f"use {american!r} instead of {british!r}", False))
    acronym_rows = read_mapping(root / "build-config/docsite/words/acronyms.txt")
    allowed_acronyms = {value for value, _ in acronym_rows}
    for match in ACRONYM_RE.finditer(body):
        acronym = match.group(0).rstrip("s")
        expanded = re.search(
            r"\b(?:[A-Za-z][A-Za-z-]*\s+){1,8}\(" + re.escape(acronym) + r"\)", body[:match.end() + 1]
        ) is not None
        if acronym not in allowed_acronyms and not expanded:
            found.append(finding(document, document.root, "word-acronym", f"unknown or unexpanded acronym {match.group(0)!r}", False))
    passive = 0
    body_sentences: list[str] = []
    irregular = {"built", "done", "given", "known", "made", "read", "seen", "shown", "written", "run", "kept"}
    for paragraph in paragraphs:
        for sentence in sentences(prose_node_text(paragraph)):
            body_sentences.append(sentence)
            if re.search(r"\b(?:am|are|is|was|were|be|been|being)\s+(?:\w+(?:ed|en)|" + "|".join(irregular) + r")\b", sentence, re.IGNORECASE):
                passive += 1
    if body_sentences and passive / len(body_sentences) > 0.2:
        found.append(finding(document, document.root, "word-passive", f"{passive} of {len(body_sentences)} sentences look passive"))
    glossary_path = root / "docs/cfg/glossary.xml"
    try:
        glossary = ET.parse(glossary_path).getroot()
    except (OSError, ET.ParseError) as error:
        raise MalformedInput(f"{glossary_path}: cannot parse glossary: {error}") from error
    for term in [element.attrib.get("name", "") for element in glossary.findall("term")]:
        if not term or not phrase_matches(body, term):
            continue
        tooltips = [node for node in walk(document.root) if node.tag == "tooltip" and node.attrs.get("term") == term]
        if not tooltips:
            continue
        if len(tooltips) > 1:
            found.append(finding(document, tooltips[1], "tooltip-first", f"term {term!r} needs only one tooltip"))
            continue
        first_found = False
        first_in_tooltip = False
        for paragraph in paragraphs:
            first_found, first_in_tooltip = first_phrase_context(paragraph, term)
            if first_found:
                break
        if first_found and not first_in_tooltip:
            found.append(finding(document, tooltips[0], "tooltip-first", f"first use of {term!r} is not the tooltip"))
    return found


def validate_lists_tables_boxes(document: Document) -> list[Finding]:
    """Check lists, procedures, tables, callouts, and their contents."""
    found: list[Finding] = []
    for node in walk(document.root):
        if node.tag == "list":
            items = find_children(node, "li")
            if not 2 <= len(items) <= 7:
                found.append(finding(document, node, "list-size", f"list has {len(items)} items", False))
            depth = sum(1 for parent in ancestors(node) if parent.tag == "list") + 1
            if depth > 2:
                found.append(finding(document, node, "list-depth", "list nesting exceeds two levels", False))
            punctuation = {raw_text(item).rstrip().endswith(".") for item in items}
            if len(punctuation) > 1:
                found.append(finding(document, node, "list-parallel", "list items mix period and fragment forms"))
            for item in items:
                if len(sentences(raw_text(item, placeholders=True))) > 2:
                    found.append(finding(document, item, "list-item", "list item exceeds two sentences", False))
                first_part = next((part for part in item.parts if not isinstance(part, str) or part.strip()), None)
                if isinstance(first_part, Node) and first_part.tag in {"b", "control"}:
                    found.append(finding(document, item, "list-deflist", "term-description items belong in a definition list", False))
        if node.tag == "procedure":
            if not node.attrs.get("title") or not node.attrs.get("id"):
                found.append(finding(document, node, "procedure-title", "procedure needs title and id", False))
            steps = find_children(node, "step")
            if len(steps) < 2:
                found.append(finding(document, node, "procedure-required", "procedure needs at least two steps", False))
            if len(steps) > 10:
                found.append(finding(document, node, "step-count", f"procedure has {len(steps)} steps", False))
            elif len(steps) > 7:
                found.append(finding(document, node, "step-count", f"procedure has {len(steps)} steps"))
            for step in steps:
                text = container_prose_text(step)
                first = words(sentences(text)[0])[0] if sentences(text) and words(sentences(text)[0]) else ""
                if first.casefold() in {"a", "an", "the", "he", "she", "it", "they", "you", "we"}:
                    found.append(finding(document, step, "step-verb", f"step starts with {first!r}"))
                samples = [child for child in direct_element_parts(step) if child.tag in {"code-block", "tabs", "compare", "include"}]
                if len(words(text)) > 60 or len(samples) > 1:
                    found.append(finding(document, step, "step-size", "step exceeds 60 words or one sample", False))
        if node.tag == "table":
            rows = find_children(node, "tr")
            if node.attrs.get("style") in {"none", "header-column"}:
                found.append(finding(document, node, "table-header", "table style removes the header row", False))
            widths = [len(find_children(row, "td")) for row in rows]
            if any(width > 5 for width in widths):
                found.append(finding(document, node, "table-columns", "table has more than five columns", False))
            if widths and max(widths) == 1:
                found.append(finding(document, node, "table-series", "one-column series belongs in a list"))
            identifiers = [raw_text(find_children(row, "td")[0]) for row in rows[1:] if find_children(row, "td")]
            if len(identifiers) != len(set(identifiers)):
                found.append(finding(document, node, "table-header", "table first-column values are not unique", False))
            for cell in [child for row in rows for child in find_children(row, "td")]:
                if not raw_text(cell) and not any(node.tag == "a" and node.attrs.get("href") for node in walk(cell)):
                    found.append(finding(document, cell, "table-empty", "table cell is empty", False))
                if (len(sentences(raw_text(cell, placeholders=True))) > 1 or len(find_children(cell, "p")) > 1
                        or any(child.tag in {"list", "code-block", "table"} for child in walk(cell) if child is not cell)
                        or "colspan" in cell.attrs or "rowspan" in cell.attrs):
                    found.append(finding(document, cell, "table-cell", "table cell must contain one phrase or sentence", False))
        if node.tag in BOXES:
            text = container_prose_text(node)
            if len(sentences(text)) > 2 or len(words(text)) > 50 or any(child.tag in {"list", "procedure", "code-block"} for child in walk(node)):
                found.append(finding(document, node, "box-size", "box exceeds two sentences or contains a block", False))
            previous = preceding_element(node)
            while previous is not None and previous.tag in {"link-summary", "web-summary", "show-structure", "primary-label", "secondary-label"}:
                previous = preceding_element(previous)
            if previous is None:
                found.append(finding(document, node, "box-position", "box cannot be the first block", False))
    boxes = [node for node in walk(document.root) if node.tag in BOXES]
    if len(boxes) > 3:
        found.append(finding(document, document.root, "box-count", f"page has {len(boxes)} boxes", False))
    for parent in walk(document.root):
        own = [child for child in direct_element_parts(parent) if child.tag in BOXES]
        if len(own) > 1:
            found.append(finding(document, own[1], "box-count", "parent has more than one sibling box", False))
    for decimal in [node for node in walk(document.root) if node.tag == "list" and node.attrs.get("type") == "decimal"]:
        if document.page and document.page.kind in {"quickstart", "tutorial", "howto"} and not any(parent.tag == "procedure" for parent in ancestors(decimal)):
            found.append(finding(document, decimal, "procedure-required", "ordered task steps belong in a procedure", False))
    return found


def link_target_name(value: str) -> str:
    """Return the basename of one local topic target."""
    return PurePosixPath(value.split("#", 1)[0]).name


def is_path_topic_reference(attribute: str, value: str) -> bool:
    """Return whether an internal topic reference wrongly contains a path."""
    return (
        attribute in TOPIC_REFERENCE_ATTRIBUTES
        and not SCHEME_RE.match(value)
        and not value.startswith("%api%/")
        and TOPIC_PATH_RE.fullmatch(value) is not None
    )


def validate_topic_reference_paths(document: Document) -> list[Finding]:
    """Require local topic references to use their bare topic file names."""
    found: list[Finding] = []
    for node in walk(document.root):
        for attribute, value in node.attrs.items():
            if is_path_topic_reference(attribute, value):
                found.append(
                    finding(
                        document, node, "link-href-path",
                        f"topic reference must use a bare file name: {value!r}", False,
                    )
                )
    return found


def declared_category_ids(root: Path) -> set[str]:
    """Return category identifiers declared by the documentation module."""
    path = root / "docs/c.list"
    try:
        categories = ET.parse(path).getroot().findall("category")
        return {category.attrib["id"] for category in categories}
    except (OSError, ET.ParseError, KeyError) as error:
        raise MalformedInput(f"{path}: cannot parse categories: {error}") from error


def validate_seealso_categories(document: Document, root: Path) -> list[Finding]:
    """Require see-also categories to be declared by the documentation module."""
    categories = declared_category_ids(root)
    found: list[Finding] = []
    for node in walk(document.root):
        if node.tag != "category" or not any(parent.tag == "seealso" for parent in ancestors(node)):
            continue
        reference = node.attrs.get("ref", "")
        if reference not in categories:
            found.append(finding(document, node, "seealso-category", f"unknown see-also category {reference!r}", False))
    return found


def declared_variable_names(root: Path, documents: list[Document]) -> set[str]:
    """Return variables declared in the module-wide list and its topics."""
    path = root / "docs/v.list"
    try:
        variables = ET.parse(path).getroot().findall("var")
        names = {variable.attrib["name"] for variable in variables}
    except (OSError, ET.ParseError, KeyError) as error:
        raise MalformedInput(f"{path}: cannot parse variables: {error}") from error
    names.update(
        node.attrs["name"]
        for document in documents
        for node in walk(document.root)
        if node.tag == "var" and "name" in node.attrs
    )
    return names


def smart_ignore_variables(root: Path) -> bool:
    """Return whether the module automatically ignores variables in code blocks."""
    path = root / "docs/writerside.cfg"
    try:
        settings = ET.parse(path).getroot().find("settings")
    except (OSError, ET.ParseError) as error:
        raise MalformedInput(f"{path}: cannot parse: {error}") from error
    return settings is not None and settings.findtext("smart-ignore-vars") == "true"


def validate_undefined_variables(document: Document, documents: list[Document], root: Path) -> list[Finding]:
    """Require every expanded variable outside ignored content to have a declaration."""
    names = declared_variable_names(root, documents)
    smart_ignore = smart_ignore_variables(root)
    found: list[Finding] = []

    def check(value: str, node: Node) -> None:
        for match in VARIABLE_RE.finditer(value):
            name = match.group()[1:-1]
            if name not in names:
                found.append(finding(document, node, "undefined-variable", f"undefined variable %{name}%", False))

    def visit(node: Node, inherited_ignore: bool = False) -> None:
        explicit = node.attrs.get("ignore-vars")
        ignored = inherited_ignore or explicit == "true" or (
            smart_ignore and node.tag == "code-block" and explicit is None
        )
        if not ignored:
            for value in node.attrs.values():
                check(value, node)
            for part in node.parts:
                if isinstance(part, str):
                    check(part, node)
        for child in node.children:
            visit(child, ignored)

    visit(document.root)
    return found


def text_with_link_markers(node: Node) -> str:
    """Return visible text with one private-use marker before each link."""
    pieces: list[str] = []
    for part in node.parts:
        if isinstance(part, str):
            pieces.append(part)
        elif isinstance(part, Node):
            if part.tag == "a":
                pieces.append("  ")
            pieces.append(text_with_link_markers(part))
    return re.sub(r"\s+", " ", "".join(pieces)).strip()


def validate_links(document: Document, documents: list[Document], root: Path) -> list[Finding]:
    """Check local targets, anchors, density, and API type links."""
    found: list[Finding] = []
    by_name = {other.path.name: other for other in documents}
    links = [node for node in walk(document.root) if node.tag == "a"]
    body_links = [node for node in links if not any(parent.tag in {"seealso", "section-starting-page"} for parent in ancestors(node))]
    targets: Counter[str] = Counter()
    for link in links:
        href = link.attrs.get("href", "")
        if is_path_topic_reference("href", href):
            continue
        text = raw_text(link)
        if text.casefold() in {"here", "this page", "more", "link", "click here"} or text.casefold().startswith("http"):
            found.append(finding(document, link, "link-text", f"link text {text!r} does not name its target", False))
        if any(parent.tag == "code-block" for parent in ancestors(link)) or (
            link.parent is not None and link.parent.tag in {"chapter", "procedure"}
        ):
            found.append(finding(document, link, "link-place", "link cannot appear in a heading or code block", False))
        if href.startswith("%api%/"):
            api_path = href[len("%api%/"):]
            if "#" in api_path or not api_path.endswith(".html") or "/internal/" in api_path:
                found.append(finding(document, link, "link-api", f"invalid API type target {href!r}", False))
            else:
                relative_type = api_path[:-5]
                package, _, class_part = relative_type.rpartition("/")
                outer, separator, inner = class_part.partition(".")
                source_relative = (package + "/" if package else "") + outer + ".java"
                candidates = list(root.glob(f"{PROJECT_MODULES}/src/main/java/{source_relative}"))
                managed_modules: set[str] = set()
                try:
                    bom = ET.parse(root / BOM_POM).getroot()
                    namespace = {"m": "http://maven.apache.org/POM/4.0.0"}
                    managed_modules = {
                        element.text or ""
                        for element in bom.findall(".//m:dependencyManagement/m:dependencies/m:dependency/m:artifactId", namespace)
                    }
                except (OSError, ET.ParseError):
                    pass
                valid = len(candidates) == 1
                if valid and separator:
                    source = candidates[0].read_text(encoding="utf-8", errors="strict")
                    valid = re.search(r"\b(?:class|interface|record|enum)\s+" + re.escape(inner) + r"\b", source) is not None
                if valid:
                    valid = candidates[0].relative_to(root).parts[0] in managed_modules
                if not valid:
                    found.append(finding(document, link, "link-api", f"API type does not resolve once: {href!r}", False))
            continue
        if not href or SCHEME_RE.match(href) or href.startswith("#"):
            continue
        target_name = link_target_name(href)
        target = by_name.get(target_name)
        if target is None and target_name in UNWRITTEN:
            found.append(finding(document, link, "link-place", f"page is not written yet: {href!r}", True))
            continue
        if target is None:
            found.append(finding(document, link, "link-place", f"local target does not exist: {href!r}", False))
            continue
        anchor = link.attrs.get("anchor") or (href.split("#", 1)[1] if "#" in href else "")
        if anchor and not any(node.attrs.get("id") == anchor for node in walk(target.root)):
            found.append(finding(document, link, "link-place", f"anchor {anchor!r} does not exist in {target_name}", False))
        if any(body_link is link for body_link in body_links):
            targets[target_name + ("#" + anchor if anchor else "")] += 1
    if document.generated:
        return found
    # A reference page is a lookup table: a link in a table cell points the row at its API or diagnostic entry, so
    # table-cell links on reference pages count neither toward the body cap nor as repeated targets.
    if document.page is not None and document.page.kind == "reference":
        cell_links = {id(node) for cell in walk(document.root) if cell.tag == "td" for node in walk(cell) if node.tag == "a"}
        body_links = [link for link in body_links if id(link) not in cell_links]
        targets = Counter()
        for link in body_links:
            href = link.attrs.get("href", "")
            if not href or SCHEME_RE.match(href) or href.startswith("#") or href.startswith("%api%"):
                continue
            anchor = link.attrs.get("anchor") or (href.split("#", 1)[1] if "#" in href else "")
            targets[link_target_name(href) + ("#" + anchor if anchor else "")] += 1
    for target, count in targets.items():
        if count > 1:
            found.append(finding(document, document.root, "link-once", f"body target {target!r} appears {count} times", False))
    if len(body_links) > 15:
        found.append(finding(document, document.root, "link-count", f"body has {len(body_links)} links", False))
    for paragraph in prose_nodes(document):
        paragraph_links = [node for node in walk(paragraph) if node.tag == "a"]
        if len(paragraph_links) > 2:
            found.append(finding(document, paragraph, "link-count", "paragraph has more than two links", False))
        if any(sentence.count("") > 1 for sentence in sentences(text_with_link_markers(paragraph))):
            found.append(finding(document, paragraph, "link-count", "sentence has more than one link", False))
    return found


@cache
def extractor(root: Path) -> object:
    """Load the snippet extractor of this repository."""
    return load_generator_module(repository_root() / "build-config/docsite/extract-snippets.py", "docsite_extract_snippets")


@cache
def extracted_snippets(root: Path) -> dict[str, object]:
    """Return what the snippet extractor makes of the current sources, by path below docs/codeSnippets."""
    return extractor(root).extract(root)[0]


def validate_code(document: Document, root: Path) -> list[Finding]:
    """Check code source provenance, language, dimensions, tabs, and diagrams."""
    found: list[Finding] = []
    placeholders = read_list(root / "build-config/docsite/words/placeholder-names.txt")
    code_blocks = [node for node in walk(document.root) if node.tag == "code-block"]
    for block in code_blocks:
        language = block.attrs.get("lang", "")
        if language not in CODE_LANGUAGES and language not in {"mermaid", "d2"}:
            found.append(finding(document, block, "code-lang", f"unsupported or missing code language {language!r}", False))
        source = block.attrs.get("src")
        library_typed = (document.path.name == "lib.topic" or block.attrs.get("_shared-source") == "true") and language in {"xml", "kotlin"}
        generated_typed = document.generated
        if source:
            parts = PurePosixPath(source).parts
            valid_shape = (
                len(parts) >= 2 and parts[0] in {"regions", "samples"}
                and not PurePosixPath(source).is_absolute() and "." not in parts and ".." not in parts
            )
            snippet = extracted_snippets(root).get(source) if valid_shape else None
            if snippet is None:
                found.append(finding(document, block, "code-src", f"no compiled sample or data file gives {source}", False))
                continue
            path = root / "docs/codeSnippets" / source
            if not path.is_file():
                found.append(finding(document, block, "code-src", f"{source} is not extracted yet: run extract-snippets.py", False))
                continue
            if raw_text(block):
                found.append(finding(document, block, "code-src", "src block must not carry fallback text", False))
            if "include-lines" in block.attrs or "include-symbol" in block.attrs:
                found.append(finding(document, block, "code-src", "code source cannot select lines or symbols", False))
            text = path.read_text(encoding="utf-8", errors="strict")
            if text != snippet.content:
                found.append(finding(document, block, "code-src", f"{source} is out of date: run extract-snippets.py", False))
        else:
            text = verbatim_text(block)
            typed_length = len(text.strip().splitlines())
            allowed = language == "plantuml" or (language in TYPED_LANGUAGES and typed_length <= TYPED_LINES)
            if language in CODE_LANGUAGES and not allowed and not library_typed and not generated_typed:
                found.append(finding(document, block, "code-src", "Java, JSON, and longer code need src with a compiled sample or data file", False))
        lines = text.splitlines()
        previous = preceding_element(block)
        in_compare = block.parent is not None and block.parent.tag == "compare"
        if language == "plain text" and not in_compare and previous is not None and previous.tag == "code-block":
            found.append(finding(document, block, "code-output", "output follows code without prose that says what it shows"))
        limit = 70 if document.page and document.page.kind in {"quickstart", "tutorial", "example"} else 30
        if len(lines) > limit and (
            block.attrs.get("collapsible") != "true" or not block.attrs.get("collapsed-title", "").strip()
        ):
            found.append(finding(document, block, "code-lines", f"code has {len(lines)} lines; limit is {limit}", False))
        # Printed output cannot be wrapped; everything else can.
        widest = max((len(line) for line in lines), default=0)
        if widest > 80:
            found.append(finding(
                document, block, "code-width", f"code has a line of {widest} characters; 80 fit the column, 100 is the limit",
                widest <= 100 or language == "plain text",
            ))
        code_like_source = source is None or PurePosixPath(source).parts[0] == "regions"
        if any(
            re.match(r"^(?:\$ |> |C:\\>)", line)
            or (code_like_source and re.match(r"^\s*\d+\s+[|:]", line))
            or line.strip() in {"...", "…"}
            or line.rstrip().endswith("// ...")
            for line in lines
        ):
            found.append(finding(document, block, "code-noise", "code contains a prompt, omission marker, or line numbers", False))
        for placeholder in placeholders:
            if re.search(r"\b" + re.escape(placeholder) + r"\b", text):
                found.append(finding(document, block, "code-names", f"code contains placeholder name {placeholder!r}", False))
        if language in {"mermaid", "d2"}:
            found.append(finding(document, block, "diagram-language", f"{language} diagrams are not allowed", False))
        if language == "plantuml":
            lower = text.casefold()
            is_activity = bool(re.search(r"^\s*(?:start|:.*;)\s*$", text, flags=re.MULTILINE))
            diagram_lines = [
                line.strip() for line in text.splitlines()
                if line.strip() and not line.strip().startswith(("@start", "@end", "'", "!"))
            ]
            declares_sequence = any(re.match(r"^(?:participant|actor)\b", line) for line in diagram_lines)
            arrows_only = bool(diagram_lines) and all(
                re.fullmatch(r"[\w.]+\s*-+>\s*[\w.]+(?:\s*:\s*.+)?", line) is not None
                for line in diagram_lines
            )
            is_sequence = declares_sequence or arrows_only
            if not (is_activity or is_sequence) and "!pragma layout smetana" not in lower:
                found.append(finding(document, block, "diagram-layout", "non-activity, non-sequence diagram needs smetana", False))
            if re.search(r"\bbackgroundcolor\b", text, re.IGNORECASE):
                found.append(finding(document, block, "diagram-skin", "diagram cannot set a background color", False))
            declarations = re.findall(r"^\s*(?:rectangle|class|component|node|state|database|package|participant|actor|interface|object)\s+([^\s{]+)", text, re.MULTILINE)
            actions = re.findall(r"^\s*:.*;\s*$", text, re.MULTILINE)
            names = set(declarations)
            if not names:
                for left, right in re.findall(r"^\s*([\w.]+)\s*-+>\s*([\w.]+)", text, re.MULTILINE):
                    names.update((left, right))
            if len(names) + len(actions) > 12:
                found.append(finding(document, block, "diagram-nodes", "diagram has more than 12 nodes", False))
            labels = re.findall(r'"([^"]+)"|:\s*([^\n;]+)', text)
            if any(len(words(first or second)) > 4 for first, second in labels):
                found.append(finding(document, block, "diagram-label", "diagram label has more than four words"))
    for compare in [node for node in walk(document.root) if node.tag == "compare"]:
        blocks = [child.tag for child in compare.children]
        if blocks != ["code-block"] * 2 or compare.attrs.get("type") != "top-bottom" or not (
            compare.attrs.get("first-title") and compare.attrs.get("second-title")
        ):
            found.append(finding(
                document, compare, "compare-form",
                'compare needs type="top-bottom", first-title, second-title, and exactly two code blocks', False,
            ))
    for tabs in [node for node in walk(document.root) if node.tag == "tabs"]:
        if not tabs.attrs.get("group"):
            found.append(finding(document, tabs, "code-tabs", "tabs need a synchronization group", False))
        if tabs.attrs.get("group") == "build-tool":
            values = [(tab.attrs.get("title"), tab.attrs.get("group-key")) for tab in find_children(tabs, "tab")]
            if values != [("Maven", "maven"), ("Gradle", "gradle")]:
                found.append(finding(document, tabs, "code-tabs", "build-tool tabs must be Maven then Gradle", False))
        if tabs.attrs.get("group") == "format":
            keys = [tab.attrs.get("group-key") for tab in find_children(tabs, "tab")]
            if not set(keys) <= {"json", "yaml", "toml", "xml"} or len(set(keys)) != len(keys):
                found.append(finding(document, tabs, "code-tabs", "format tabs use the group-keys json, yaml, toml, and xml", False))
        if tabs.attrs.get("group") not in {None, "build-tool", "format"}:
            found.append(finding(document, tabs, "code-tabs", "tab group must be build-tool or format", False))
    for image in [node for node in walk(document.root) if node.tag == "img"]:
        alternative = image.attrs.get("alt", "")
        if not 40 <= len(alternative) <= 150:
            found.append(finding(document, image, "image-alt", "image alt text must have 40 to 150 characters", False))
        if "diagram" in image.attrs.get("src", "").casefold():
            found.append(finding(document, image, "diagram-language", "diagrams must be PlantUML text", False))
    topic_text = document.path.read_text(encoding="utf-8", errors="strict")

    def text_outside_code(node: Node, inside_code: bool = False) -> str:
        pieces: list[str] = []
        for part in node.parts:
            if isinstance(part, str):
                if not inside_code:
                    pieces.append(part)
            elif isinstance(part, Node):
                pieces.append(text_outside_code(part, inside_code or part.tag == "code-block"))
        return "".join(pieces)

    literal_text = text_outside_code(document.root)
    try:
        variable_elements = ET.parse(root / "docs/v.list").getroot().findall("var")
        variable_values = {element.attrib.get("name", ""): element.attrib.get("value", "") for element in variable_elements}
    except (OSError, ET.ParseError) as error:
        raise MalformedInput(f"cannot read documentation variables: {error}") from error
    if not document.generated:
        # A package name also starts with the group; only Maven coordinates must use the variable.
        for name, end in (("version", r"(?![\w.])"), ("group", r"(?=:)")):
            literal = variable_values.get(name, "")
            if literal and re.search(r"(?<![\w.])" + re.escape(literal) + end, literal_text):
                found.append(finding(document, document.root, "code-literals", f"use %{name}% instead of {literal!r}", False))
    return found


def validate_tree_reachability(documents: list[Document], root: Path) -> list[Finding]:
    """Require every inventoried topic to be linked from another topic or be the start page."""
    targets: set[str] = set()
    for document in documents:
        for node in walk(document.root):
            if node.tag in {"a", "card"}:
                href = node.attrs.get("href", "")
                target = link_target_name(href)
                if href and not SCHEME_RE.match(href) and target != document.path.name:
                    targets.add(target)
    found: list[Finding] = []
    for document in documents:
        if document.path.name == "lib.topic":
            continue
        if document.page is None:
            found.append(finding(document, document.root, "tree-reachable", "topic has no inventory row", False))
            continue
        if document.path.name == "home.topic":
            continue
        if document.path.name not in targets:
            found.append(finding(document, document.root, "tree-reachable", "topic has no incoming page link", not COMPLETE))
    markdown = sorted((root / "docs/topics").rglob("*.md"))
    found.extend(Finding(path, 1, "markup-format", "Markdown topics are not allowed") for path in markdown)
    names = [document.path.name.casefold() for document in documents]
    for document in documents:
        if names.count(document.path.name.casefold()) > 1:
            found.append(finding(document, document.root, "markup-name", "topic file name is not globally unique", False))
    return found


def web_description_findings(documents: list[Document]) -> list[Finding]:
    """Require a search description of its own on every page: present, of a useful length, and used once."""
    found: list[Finding] = []
    shortest, longest = WEB_DESCRIPTION_LENGTH
    seen: dict[str, str] = {}
    for document in documents:
        if document.page is None or document.path.name == "lib.topic":
            continue
        root = document.root
        summaries = find_children(root, "web-summary")
        if len(summaries) != 1:
            found.append(finding(document, root, "web-description", "page needs one <web-summary>", False))
            continue
        summary = source = summaries[0]
        reference = summary.attrs.get("rel")
        if reference is not None:
            targets = [node for node in walk(root) if node.attrs.get("id") == reference]
            if len(targets) != 1:
                found.append(finding(document, summary, "web-description", f"no single element has the id {reference!r}", False))
                continue
            source = targets[0]
        text = " ".join(raw_text(source).split())
        if not shortest <= len(text) <= longest:
            found.append(finding(
                document, source, "web-description",
                f"description has {len(text)} characters, expected {shortest} to {longest}", False,
            ))
        # The builder escapes an ampersand twice in the description and leaves a variable as it is.
        if any(character in text for character in "&<>") or VARIABLE_RE.search(text):
            found.append(finding(document, source, "web-description", "description must be plain text", False))
        key = text.casefold()
        if key in seen:
            found.append(finding(document, source, "web-description", f"description is also that of {seen[key]}", False))
        seen.setdefault(key, document.path.name)
    return found


def profile_and_variable_findings(root: Path, documents: list[Document]) -> list[Finding]:
    """Check fixed Writerside profile settings and build-coordinate variables."""
    found: list[Finding] = []
    writerside = root / "docs/writerside.cfg"
    try:
        config = ET.parse(writerside).getroot()
    except (OSError, ET.ParseError) as error:
        raise MalformedInput(f"{writerside}: cannot parse: {error}") from error
    # The IDE opens the first help module it finds; a second writerside.cfg anywhere in the repository leaves the
    # Writerside tool window showing that one, with an empty table of contents.
    tracked = subprocess.run(
        ["git", "ls-files", "--", "*writerside.cfg"], cwd=root, capture_output=True, text=True, check=False,
    )
    if tracked.returncode == 0:
        others = [name for name in tracked.stdout.splitlines() if name != "docs/writerside.cfg"]
        if others:
            raise MalformedInput(f"only docs/writerside.cfg may exist; also tracked: {', '.join(others)}")
    expected_config = {
        "module": {"name": "docs"},
        "topics": {"dir": "topics"},
        "images": {"dir": "images", "web-path": "images/"},
        "snippets": {"src": "codeSnippets"},
        "vars": {"src": "v.list"},
        "categories": {"src": "c.list"},
        "instance": {"src": "datafixers.tree", "web-path": "/", "version": "1.0.0", "keymaps-mode": "none"},
    }
    for tag, attrs in expected_config.items():
        element = config.find(tag)
        if element is None or element.attrib != attrs:
            found.append(Finding(writerside, 1, "profile", f"<{tag}> must have attributes {attrs}"))
    settings = config.find("settings")
    if settings is None or settings.findtext("smart-ignore-vars") != "true" or (
        settings.find("wrs-supernova") is None
        or settings.find("wrs-supernova").attrib != {"use-version": "2026.04.8711"}
    ):
        found.append(Finding(writerside, 1, "profile", "Writerside settings differ from the pinned builder configuration"))

    profile_path = root / "docs/cfg/buildprofiles.xml"
    try:
        profile = ET.parse(profile_path).getroot()
    except (OSError, ET.ParseError) as error:
        raise MalformedInput(f"{profile_path}: cannot parse: {error}") from error
    variables_element = profile.find("variables")
    actual_profile = {} if variables_element is None else {child.tag: (child.text or "").strip() for child in variables_element}
    expected_profile = {
        "offline-docs": "true",
        "feedback-widget": "false",
        "noindex-content": "false",
        "generate-canonicals": "true",
        "enable-contribution": "false",
        "include-in-head": "head.html",
        "include-before-body": "before-body.html",
        "custom-css": "site.css",
        "search-scopes-provider": "datafixers-search",
        "header-logo": "logo.svg",
        "custom-favicons": "favicon.svg",
        "color-preset": "contrast",
        "showDownloadButton": "true",
    }
    fixed_profile = {key: value for key, value in actual_profile.items() if key not in BRANDED_PROFILE_FORMS}
    if fixed_profile != expected_profile:
        found.append(Finding(profile_path, 1, "profile", f"profile variables differ: {fixed_profile!r}"))
    for key, form in BRANDED_PROFILE_FORMS.items():
        if key not in actual_profile or not form.fullmatch(actual_profile[key]):
            found.append(Finding(profile_path, 1, "profile", f"profile variable {key} is missing or malformed"))
    if profile.find("sitemap") is None:
        found.append(Finding(profile_path, 1, "profile", "profile needs a <sitemap>, or the builder writes none"))
    footer = profile.find("footer")
    if footer is None or footer.findtext("copyright") != "Splatgames.de Software and Contributors":
        found.append(Finding(profile_path, 1, "profile", "profile copyright differs"))
    forbidden = {
        "algolia-app-id", "algolia-api-key", "algolia-index-name", "search-endpoint", "feedback-url",
        "analytics-id", "analytics-code", "versions-switcher", "contribute-url", "og-image",
        "ignore-problems",
    }
    for element in profile.iter():
        if element.tag in forbidden:
            found.append(Finding(profile_path, 1, "profile", f"forbidden profile element <{element.tag}>"))

    variables_path = root / "docs/v.list"
    try:
        variable_elements = ET.parse(variables_path).getroot().findall("var")
        variables = {element.attrib["name"]: element.attrib["value"] for element in variable_elements}
    except (OSError, ET.ParseError, KeyError) as error:
        raise MalformedInput(f"{variables_path}: cannot parse variables: {error}") from error
    if len(variables) != len(variable_elements):
        found.append(Finding(variables_path, 1, "variables", "variable names must be unique"))

    namespace = {"m": "http://maven.apache.org/POM/4.0.0"}
    root_pom_path = root / "pom.xml"
    bom_path = root / BOM_POM
    try:
        root_pom = ET.parse(root_pom_path).getroot()
        bom = ET.parse(bom_path).getroot()
        root_text = root_pom_path.read_text(encoding="utf-8")
        pom_version = root_pom.findtext("m:version", namespaces=namespace) or ""
        project_version = pom_version.split("-")[0]
        group = root_pom.findtext("m:groupId", namespaces=namespace) or ""
        bom_artifact = bom.findtext("m:artifactId", namespaces=namespace) or ""
        managed = {
            dependency.findtext("m:artifactId", namespaces=namespace)
            for dependency in bom.findall(".//m:dependencyManagement/m:dependencies/m:dependency", namespace)
        }
    except (OSError, ET.ParseError) as error:
        raise MalformedInput(f"cannot parse Maven coordinates: {error}") from error
    java_match = re.search(r"<requireJavaVersion>\s*<version>\[([^,]+),", root_text)
    maven_match = re.search(r"<requireMavenVersion>\s*<version>\[([^,]+),", root_text)

    def dependency_version(name: str) -> str:
        match = re.search(rf"<{name}\.version>([^<]+)</{name}\.version>", root_text)
        return match.group(1) if match else ""

    expected = {
        "product": "Aether Datafixers",
        "version": project_version,
        "group": group,
        "bom": bom_artifact,
        "core": "aether-datafixers-core",
        "codec": "aether-datafixers-codec",
        "testkit": "aether-datafixers-testkit",
        "schema-tools": "aether-datafixers-schema-tools",
        "cli": "aether-datafixers-cli",
        "spring-starter": "aether-datafixers-spring-boot-starter",
        "gson": dependency_version("gson"),
        "jackson": dependency_version("jackson"),
        "snakeyaml": dependency_version("snakeyaml"),
        "java": java_match.group(1) if java_match else "",
        "maven": maven_match.group(1) if maven_match else "",
    }
    fixed_variables = {name: value for name, value in variables.items() if name != "api"}
    # An update of a library changes only the pom, so between two releases an old library version is a warning.
    libraries = ("gson", "jackson", "snakeyaml")
    old = [name for name in libraries if name in fixed_variables and fixed_variables[name] != expected[name]]
    if old:
        found.append(Finding(
            variables_path, 1, "variables",
            "write the versions of the pom: " + ", ".join(f"{name} {expected[name]}" for name in old),
            warning=pom_version.endswith("-SNAPSHOT"),
        ))
        fixed_variables.update({name: expected[name] for name in old})
    if fixed_variables != expected:
        found.append(Finding(variables_path, 1, "variables", f"variable values differ from current build facts: {fixed_variables!r}"))
    for name in ("core", "codec", "testkit", "schema-tools", "cli", "spring-starter"):
        if variables.get(name) not in managed:
            found.append(Finding(variables_path, 1, "variables", f"variable {name} names no module that the BOM manages"))
    # The API documentation is published at one fixed place; the site may link only to hosts listed in link-hosts.txt.
    api = urlsplit(variables.get("api", ""))
    hosts_path = root / "build-config/docsite/link-hosts.txt"
    link_hosts = {
        line.strip() for line in hosts_path.read_text(encoding="utf-8").splitlines()
        if line.strip() and not line.lstrip().startswith("#")
    } if hosts_path.is_file() else set()
    if api.scheme != "https" or api.path != API_PATH or api.query or api.fragment:
        found.append(Finding(variables_path, 1, "variables", f"api variable must be https://HOST{API_PATH}"))
    elif api.hostname not in link_hosts:
        found.append(Finding(variables_path, 1, "variables", f"api host {api.hostname!r} is not listed in link-hosts.txt"))
    instance = config.find("instance")
    if instance is None or instance.attrib.get("version") != variables.get("version"):
        found.append(Finding(writerside, 1, "variables", "instance version must equal the version variable"))
    return found


def validate_suppressions(document: Document) -> list[Finding]:
    """Check the syntax and reasons of every suppression comment."""
    found: list[Finding] = []
    for comment in document.comments:
        if "gate:" not in comment.text:
            continue
        match = SUPPRESSION_RE.match(comment.text)
        if match is None:
            found.append(Finding(document.path, comment.line, "suppression", "malformed suppression comment"))
        elif len(match.group(2)) < 15:
            found.append(Finding(document.path, comment.line, "suppression", "suppression reason needs at least 15 characters"))
        elif match.group(1).startswith(UNSUPPRESSIBLE_PREFIXES):
            found.append(Finding(document.path, comment.line, "suppression", f"{match.group(1)} cannot be suppressed"))
        else:
            found.append(Finding(document.path, comment.line, match.group(1), f"suppression: {match.group(2)}", True))
    return found


def validate_document(
    document: Document,
    documents: list[Document],
    root: Path,
    schema: Schema,
) -> list[Finding]:
    """Run the rule groups appropriate for one hand-written or generated topic."""
    found = validate_schema(document, schema)
    found.extend(validate_markup(document, root))
    found.extend(validate_topic_reference_paths(document))
    found.extend(validate_seealso_categories(document, root))
    found.extend(validate_undefined_variables(document, documents, root))
    found.extend(validate_links(document, documents, root))
    found.extend(validate_suppressions(document))
    if document.generated:
        return found
    expanded = expanded_document(document, documents)
    found.extend(validate_titles(expanded, root))
    found.extend(validate_anatomy(expanded))
    found.extend(validate_density(expanded))
    found.extend(validate_wording(expanded, root))
    found.extend(validate_lists_tables_boxes(expanded))
    found.extend(validate_code(expanded, root))
    return found


def run_prerequisites(root: Path) -> tuple[int, list[str]]:
    """Run inventory and generator drift checks in their required order."""
    commands = [
        [sys.executable, "build-config/docsite/check-pages-tsv.py"],
        [sys.executable, "build-config/docsite/gen-tree.py", "--check"],
        [sys.executable, "build-config/docsite/extract-snippets.py", "--check"],
        [sys.executable, "build-config/docsite/gen-glossary.py", "--check"],
    ]
    output: list[str] = []
    result = 0
    for command in commands:
        completed = subprocess.run(command, cwd=root, capture_output=True, text=True, timeout=120, check=False)
        if completed.stdout.strip():
            output.extend(completed.stdout.rstrip().splitlines())
        if completed.stderr.strip():
            output.extend(completed.stderr.rstrip().splitlines())
        if completed.returncode == 2:
            return 2, output
        if completed.returncode != 0:
            result = 1
    return result, output


def format_finding(root: Path, item: Finding) -> str:
    """Format one finding with a repository-relative path."""
    try:
        path = item.path.relative_to(root).as_posix()
    except ValueError:
        path = str(item.path)
    mark = "warn" if item.warning else "gate"
    return f"{path}:{item.line}: [{mark}] {item.rule}: {item.message}"


def measurements(document: Document) -> dict[str, str]:
    """Return stable page figures for --measure."""
    prose = prose_text(document)
    sentence_lengths = [len(words(value)) for node in prose_nodes(document) for value in sentences(prose_node_text(node))]
    return {
        "kind": document.page.kind if document.page else "library",
        "prose words": str(len(words(prose))),
        "minimum": "-" if document.page is None or document.page.min_words is None else str(document.page.min_words),
        "maximum": "-" if document.page is None or document.page.max_words is None else str(document.page.max_words),
        "paragraphs": str(len(prose_nodes(document))),
        "sentences": str(len(sentence_lengths)),
        "median sentence words": f"{statistics.median(sentence_lengths):g}" if sentence_lengths else "0",
        "code blocks": str(len([node for node in walk(document.root) if node.tag == "code-block"])),
        "body links": str(len([node for node in walk(document.root) if node.tag == "a" and not any(parent.tag in {"seealso", "section-starting-page"} for parent in ancestors(node))])),
    }


def self_test() -> int:
    """Exercise the parser, schema, sentence, word, suppression, and rule-registration contracts."""
    root = repository_root()
    schema = Schema(root / "build-config/docsite/schema/topic.v2.xsd")
    topic_path_root = Node("topic", {"id": "fixture", "title": "Fixture"}, 1)
    include = Node("include", {"from": "../lib.topic", "element-id": "shared"}, 2, topic_path_root)
    topic_path_root.parts.append(include)
    topic_path_document = Document(Path("fixture.topic"), topic_path_root, [], [], None, False)
    if {item.rule for item in validate_topic_reference_paths(topic_path_document)} != {"link-href-path"}:
        raise AssertionError("path-qualified include source was accepted")
    ignored_root = Node("topic", {"id": "fixture", "title": "Fixture"}, 1)
    ignored_code = Node("code-block", {"lang": "plain text"}, 2, ignored_root)
    ignored_code.parts.append("file:///ws/c%C3%A4.tiny")
    ignored_root.parts.append(ignored_code)
    ignored_document = Document(Path("fixture.topic"), ignored_root, [], [], None, False)
    if validate_undefined_variables(ignored_document, [ignored_document], root):
        raise AssertionError("smart ignored code block was checked for variables")
    jar = Path("/opt/builder/plugins/supernova/lib/supernova-2.1.2209-p8711.jar")
    if jar.is_file():
        import zipfile
        with zipfile.ZipFile(jar) as archive:
            installed = archive.read("schemas/topic.v2.xsd")
        vendored = (root / "build-config/docsite/schema/topic.v2.xsd").read_bytes()
        if installed != vendored:
            raise AssertionError("vendored topic schema differs from the installed builder schema")
    with tempfile.TemporaryDirectory(prefix="docsite-pages-selftest-") as temporary:
        path = Path(temporary) / "fixture.topic"
        path.write_text(
            '<?xml version="1.0"?><topic id="fixture" title="Fixture"><link-summary>One sentence.</link-summary>'
            '<p>Version 3.9.9 stays together. A second sentence follows.</p>'
            '<!-- gate: allow sentence-length - a sufficiently long test reason --><p>Short.</p></topic>',
            encoding="utf-8",
        )
        parsed, comments, entities = TopicParser().parse(path)
        if parsed.tag != "topic" or len(comments) != 1 or entities:
            raise AssertionError("topic parser lost structure")
        if sentences("Version 3.9.9 stays together. A second sentence follows.") != [
            "Version 3.9.9 stays together.", "A second sentence follows.",
        ]:
            raise AssertionError("sentence splitter broke a version number")
        if words("Use <code>x</code>.") != ["Use", "code", "x", "code"]:
            raise AssertionError("word tokenizer changed unexpectedly")
        document = Document(path, parsed, comments, entities, None, False)
        paragraph = [node for node in walk(parsed) if node.tag == "p"][-1]
        suppressed, reason = suppression_for(paragraph, "sentence-length")
        if not suppressed or reason != "a sufficiently long test reason":
            raise AssertionError("valid suppression was not attached to its block")
        unsuppressible_comment = Comment(" gate: allow markup-format - malformed markup must stay visible ", 1)
        unsuppressible = Document(path, parsed, [unsuppressible_comment], [], None, False)
        if not any(item.rule == "suppression" and "cannot be suppressed" in item.message
                   for item in validate_suppressions(unsuppressible)):
            raise AssertionError("markup suppression was accepted")
        placeholder_path = Path(temporary) / "placeholder.topic"
        placeholder_path.write_text(
            '<?xml version="1.0"?><topic id="placeholder" title="Placeholder"><p>Use '
            '<code>we will simply</code> for the literal value.</p></topic>',
            encoding="utf-8",
        )
        placeholder_root, placeholder_comments, placeholder_entities = TopicParser().parse(placeholder_path)
        placeholder_document = Document(
            placeholder_path, placeholder_root, placeholder_comments, placeholder_entities, None, False,
        )
        if {item.rule for item in validate_wording(placeholder_document, root)} & {
            "word-first-person", "word-future", "word-filler",
        }:
            raise AssertionError("wording rules inspected code placeholders")
        library_path = Path(temporary) / "lib.topic"
        library_path.write_text(
            '<?xml version="1.0"?><topic id="lib" title="Library"><snippet id="shared">'
            '<p>Expanded shared words.</p></snippet></topic>', encoding="utf-8",
        )
        include_path = Path(temporary) / "include.topic"
        include_path.write_text(
            '<?xml version="1.0"?><topic id="include" title="Include">'
            '<include from="lib.topic" element-id="shared"/></topic>', encoding="utf-8",
        )
        library_root, library_comments, library_entities = TopicParser().parse(library_path)
        include_root, include_comments, include_entities = TopicParser().parse(include_path)
        library_document = Document(library_path, library_root, library_comments, library_entities, None, False)
        include_document = Document(include_path, include_root, include_comments, include_entities, None, False)
        expanded = expanded_document(include_document, [library_document, include_document])
        if "Expanded shared words." not in raw_text(expanded.root):
            raise AssertionError("include was not expanded before the content walk")
        unknown = Node("not-in-schema", {}, 1)
        synthetic = Document(path, unknown, [], [], None, False)
        if not any(item.rule == "markup-schema" for item in validate_schema(synthetic, schema)):
            raise AssertionError("unknown schema element was accepted")
        for attributes, rejected in (({"title": "A", "id": "a", "collapsible": "true"}, False), ({"title": "A", "caption": "b"}, True)):
            synthetic = Document(path, Node("chapter", attributes, 1), [], [], None, False)
            if bool(validate_schema(synthetic, schema)) != rejected:
                raise AssertionError(f"chapter attributes were judged wrongly: {attributes}")
        code_heading = Node("chapter", {"id": "read"}, 1)
        code_heading.parts.append(Node("title", {}, 1, code_heading))
        code_heading.children[0].parts.extend(("Read ", Node("code", {}, 1), " first"))
        code_heading.children[0].children[0].parts.append("Schema")
        if heading_of(code_heading) != "Read first":
            raise AssertionError(f"a heading with code was read as {heading_of(code_heading)!r}")
        cdata_path = Path(temporary) / "cdata.topic"
        cdata_path.write_text(
            '<topic id="cdata" title="CDATA"><p><![CDATA[p = &x; done]]></p><!-- &x; --></topic>',
            encoding="utf-8",
        )
        cdata_root, cdata_comments, cdata_entities = TopicParser().parse(cdata_path)
        if cdata_entities:
            raise AssertionError("CDATA or comments were scanned for named entities")
        planning_path = Path(temporary) / "planning.topic"
        planning_path.write_text('<topic id="planning" title="Planning"><p>The first stage reads text.</p></topic>', encoding="utf-8")
        planning_root, planning_comments, planning_entities = TopicParser().parse(planning_path)
        planning_document = Document(planning_path, planning_root, planning_comments, planning_entities, None, False)
        if any(item.rule == "planning" for item in validate_markup(planning_document, root)):
            raise AssertionError("ordinary lower-case stage prose was treated as a planning reference")
        planning_path.write_text(
            '<topic id="planning" title="Planning"><p>Needs page MG-run. TODO: wait for the fix.</p></topic>', encoding="utf-8",
        )
        planning_root, planning_comments, planning_entities = TopicParser().parse(planning_path)
        planning_document = Document(planning_path, planning_root, planning_comments, planning_entities, None, False)
        if "planning" not in {item.rule for item in validate_markup(planning_document, root)}:
            raise AssertionError("a note of the writer was accepted")
        acronym_path = Path(temporary) / "acronym.topic"
        acronym_path.write_text('<topic id="acronym" title="Acronym"><p>Read the abstract syntax tree (AST) first.</p></topic>', encoding="utf-8")
        acronym_root, acronym_comments, acronym_entities = TopicParser().parse(acronym_path)
        acronym_document = Document(acronym_path, acronym_root, acronym_comments, acronym_entities, None, False)
        if any(item.rule == "word-acronym" for item in validate_wording(acronym_document, root)):
            raise AssertionError("spelled-out acronym was rejected")
        wording_path = Path(temporary) / "wording.topic"
        wording_path.write_text('<topic id="wording" title="Wording"><p>The parser doesn’t read the US table.</p></topic>', encoding="utf-8")
        wording_root, wording_comments, wording_entities = TopicParser().parse(wording_path)
        wording_document = Document(wording_path, wording_root, wording_comments, wording_entities, None, False)
        wording_rules = {item.rule for item in validate_wording(wording_document, root)}
        if "word-contraction" not in wording_rules or "word-first-person" in wording_rules:
            raise AssertionError("curly contraction or US abbreviation handling is wrong")
        list_path = Path(temporary) / "list.topic"
        list_path.write_text('<topic id="list" title="List"><list><li>Click <control>Run</control> to start.</li><li>Close it.</li></list></topic>', encoding="utf-8")
        list_root, list_comments, list_entities = TopicParser().parse(list_path)
        list_document = Document(list_path, list_root, list_comments, list_entities, None, False)
        if "list-deflist" in {item.rule for item in validate_lists_tables_boxes(list_document)}:
            raise AssertionError("ordinary leading prose before a control was treated as a term-description pair")
        lead_root = Node("topic", {"id": "lead", "title": "Lead"}, 1)
        lead_root.parts.extend((Node("show-structure", {"for": "chapter", "depth": "1"}, 2, lead_root), Node("p", {}, 3, lead_root)))
        lead_root.children[1].parts.append("A visible lead.")
        if len(lead_nodes(Document(path, lead_root, [], [], None, False))) != 1:
            raise AssertionError("show-structure metadata prevented lead detection")
        if len(sentences("The build has two parts: The first part runs. Maven: Version 3 or later.")) != 2:
            raise AssertionError("colon inside a paragraph split a sentence")
        api_path = Path(temporary) / "api.topic"
        api_path.write_text(
            '<topic id="api" title="API"><p><a href="%api%/de/splatgames/aether/datafixers/api/DataVersion.NoSuchInner.html">bad</a>'
            '<a href="%api%/de/splatgames/aether/datafixers/examples/game/GameExample.html">unmanaged</a></p></topic>',
            encoding="utf-8",
        )
        api_root, api_comments, api_entities = TopicParser().parse(api_path)
        api_document = Document(api_path, api_root, api_comments, api_entities, None, False)
        if "link-api" not in {item.rule for item in validate_links(api_document, [api_document], root)}:
            raise AssertionError("invalid nested or unmanaged API target was accepted")
        literal_path = Path(temporary) / "literal.topic"
        literal_path.write_text(
            '<topic id="literal" title="Literal"><p><code>de.splatgames.aether.datafixers:aether-datafixers-core:0.5.0</code></p></topic>',
            encoding="utf-8",
        )
        literal_root, literal_comments, literal_entities = TopicParser().parse(literal_path)
        literal_document = Document(literal_path, literal_root, literal_comments, literal_entities, None, False)
        if "code-literals" not in {item.rule for item in validate_code(literal_document, root)}:
            raise AssertionError("inline dependency coordinates were not checked")
        for name, body, banned in (
            ("scheme-code", '<p>Write <code>url = http://host</code>.</p><code-block lang="ini"><![CDATA[u = http://h]]></code-block>', False),
            ("scheme-text", '<p>Open http://host to see it.</p>', True),
            ("scheme-link", '<p><a href="http://host">host</a> and <code>x</code>.</p>', True),
        ):
            scheme_path = Path(temporary) / f"{name}.topic"
            scheme_path.write_text(f'<topic id="{name}" title="Scheme">{body}</topic>', encoding="utf-8")
            scheme_root, scheme_comments, scheme_entities = TopicParser().parse(scheme_path)
            scheme_document = Document(scheme_path, scheme_root, scheme_comments, scheme_entities, None, False)
            reported = any(item.message == "http: is not allowed" for item in validate_markup(scheme_document, root))
            if reported != banned:
                raise AssertionError(f"http: inside or outside code was judged wrongly in {name}")
        source_path = Path(temporary) / "source.topic"
        source_path.write_text(
            '<topic id="source" title="Source"><p>Read this block.</p>'
            '<code-block lang="java" src="regions/../../../build-config/docsite/check-pages.py"/></topic>',
            encoding="utf-8",
        )
        source_root, source_comments, source_entities = TopicParser().parse(source_path)
        source_document = Document(source_path, source_root, source_comments, source_entities, None, False)
        if "code-src" not in {item.rule for item in validate_code(source_document, root)}:
            raise AssertionError("code-source parent traversal was accepted")
        prose_path = Path(temporary) / "prose.topic"
        prose_path.write_text(
            '<topic id="prose" title="Prose"><list><li>We will simply use a fix.</li><li>Read this text.</li></list>'
            '<note>We will simply use it.</note></topic>', encoding="utf-8",
        )
        prose_root, prose_comments, prose_entities = TopicParser().parse(prose_path)
        prose_document = Document(prose_path, prose_root, prose_comments, prose_entities, None, False)
        prose_rules = {item.rule for item in validate_wording(prose_document, root)}
        if not {"word-first-person", "word-future", "word-filler"}.issubset(prose_rules):
            raise AssertionError("bare list and box prose escaped wording checks")
        sample_root = Path(temporary) / "sample-root"
        data = sample_root / "aether-datafixers-examples/src/test/resources/docs/rename"
        extracted = sample_root / "docs/codeSnippets/samples/rename"
        words_root = sample_root / "build-config/docsite/words"
        for folder in (data, extracted, words_root):
            folder.mkdir(parents=True)
        (words_root / "placeholder-names.txt").write_text("foo\n", encoding="utf-8")
        (sample_root / "docs/v.list").write_text("<vars/>\n", encoding="utf-8")
        for name in ("fresh", "stale", "absent"):
            (data / f"{name}.json").write_text('{"theme": "dark"}\n', encoding="utf-8")
        (extracted / "fresh.json").write_text('{"theme": "dark"}\n', encoding="utf-8")
        (extracted / "stale.json").write_text('{"theme": "light"}\n', encoding="utf-8")
        for name, body, rejected in (
            ("sample-fresh", '<code-block lang="json" src="samples/rename/fresh.json"/>', False),
            ("sample-stale", '<code-block lang="json" src="samples/rename/stale.json"/>', True),
            ("sample-absent", '<code-block lang="json" src="samples/rename/absent.json"/>', True),
            ("sample-unknown", '<code-block lang="json" src="samples/rename/unknown.json"/>', True),
            ("sample-command", '<code-block lang="shell">mvn test</code-block>', False),
            ("sample-typed-java", '<code-block lang="java">int a = 1;</code-block>', True),
            ("sample-long-shell", '<code-block lang="shell">' + "mvn test\n" * 16 + "</code-block>", True),
        ):
            sample_path = Path(temporary) / f"{name}.topic"
            sample_path.write_text(f'<topic id="{name}" title="Sample"><p>Read this.</p>{body}</topic>', encoding="utf-8")
            sample_topic, sample_comments, sample_entities = TopicParser().parse(sample_path)
            sample_document = Document(sample_path, sample_topic, sample_comments, sample_entities, None, False)
            sample_rules = {item.rule for item in validate_code(sample_document, sample_root)}
            if ("code-src" in sample_rules) != rejected:
                raise AssertionError(f"code source was judged wrongly in {name}: {sample_rules}")
        diagram_path = Path(temporary) / "diagram.topic"
        diagram_path.write_text(
            '<topic id="diagram" title="Diagram"><p>Read this diagram.</p><code-block lang="plantuml"><![CDATA['
            '@startuml\n!pragma layout smetana\nskinparam {\n  BackgroundColor transparent\n}\n'
            '<style>root { BackgroundColor black }</style>\nrectangle first\n@enduml]]></code-block></topic>',
            encoding="utf-8",
        )
        diagram_root, diagram_comments, diagram_entities = TopicParser().parse(diagram_path)
        diagram_document = Document(diagram_path, diagram_root, diagram_comments, diagram_entities, None, False)
        if "diagram-skin" not in {item.rule for item in validate_code(diagram_document, root)}:
            raise AssertionError("block and style diagram background settings were accepted")
    fixture_root = root / "build-config/docsite/selftest"
    parser = TopicParser()

    manifest = fixture_root / "rules.tsv"
    lines = manifest.read_text(encoding="utf-8").splitlines()
    if not lines or lines[0] != "rule\tfixture family":
        raise AssertionError("selftest/rules.tsv has an unexpected header")
    registered: set[str] = set()
    for line_number, line in enumerate(lines[1:], start=2):
        cells = line.split("\t")
        if len(cells) != 2 or not all(cells):
            raise AssertionError(f"selftest/rules.tsv:{line_number}: expected two cells")
        if cells[0] in registered:
            raise AssertionError(f"selftest/rules.tsv:{line_number}: duplicate rule {cells[0]}")
        registered.add(cells[0])
    if registered != FULL_RULE_IDS:
        raise AssertionError(f"fixture registration mismatch: missing={FULL_RULE_IDS - registered}, extra={registered - FULL_RULE_IDS}")
    fixture_pages = (fixture_root / "PAGES.tsv").read_text(encoding="utf-8").splitlines()
    if not fixture_pages or fixture_pages[0] != "rule\tkind":
        raise AssertionError("selftest/PAGES.tsv has an unexpected header")
    kinds_by_rule: dict[str, str] = {}
    for line_number, line in enumerate(fixture_pages[1:], start=2):
        cells = line.split("\t")
        if len(cells) != 2 or cells[0] in kinds_by_rule or cells[1] not in PAYLOADS:
            raise AssertionError(f"selftest/PAGES.tsv:{line_number}: invalid rule or kind")
        kinds_by_rule[cells[0]] = cells[1]
    if set(kinds_by_rule) != FULL_RULE_IDS:
        raise AssertionError("selftest/PAGES.tsv does not name every registered rule")
    for rule in sorted(FULL_RULE_IDS):
        kind = kinds_by_rule[rule]
        pass_path = fixture_root / rule / "pass.topic"
        parsed, comments, entities = parser.parse(pass_path)
        page = Page(
            "GS-install" if rule == "closing-next" else f"SELF-{rule}", "reference", "-", 1, "pass.topic", kind,
            parsed.attrs.get("title", ""), "A01", "done", "-", 8 if rule == "size-lower" else None,
            8 if rule == "size-upper" else None, "-", "-", "-", 1,
        )
        passed = Document(pass_path, parsed, comments, entities, page, False)
        pass_findings = validate_document(passed, [passed], root, schema)
        if pass_findings:
            raise AssertionError(f"{rule}: pass.topic produced findings: {pass_findings}")
        if rule == "web-description" and web_description_findings([passed]):
            raise AssertionError(f"{rule}: pass.topic produced findings: {web_description_findings([passed])}")
        if rule in GLOBAL_RULE_IDS:
            continue
        fail_path = fixture_root / rule / "fail.topic"
        failed_root, failed_comments, failed_entities = parser.parse(fail_path)
        failed_page = Page(
            "GS-install" if rule == "closing-next" else f"SELF-{rule}", "reference", "-", 1, "fail.topic", kind,
            failed_root.attrs.get("title", ""), "A01", "done", "-", 8 if rule == "size-lower" else None,
            8 if rule == "size-upper" else None, "-", "-", "-", 1,
        )
        failed = Document(fail_path, failed_root, failed_comments, failed_entities, failed_page, False)
        findings = validate_document(failed, [failed], root, schema)
        gate_rules = {item.rule for item in findings if not item.warning}
        if rule in WARNING_RULES:
            target_found = any(item.rule == rule and item.warning for item in findings)
            valid = target_found and not gate_rules
        else:
            valid = rule in gate_rules and not (gate_rules - {rule})
        if not valid:
            raise AssertionError(f"{rule}: fail.topic must report only {rule!r}, got {findings}")
    result = subprocess.run(
        [sys.executable, "build-config/docsite/check-pages-tsv.py", "--self-test"], cwd=root, check=False,
    )
    if result.returncode:
        raise AssertionError("page-inventory global-rule self-test failed")
    with tempfile.TemporaryDirectory(prefix="docsite-global-rule-selftest-") as temporary:
        miniature = Path(temporary)
        topic_root = miniature / "docs/topics"
        topic_root.mkdir(parents=True)
        orphan_path = topic_root / "orphan.topic"
        orphan_path.write_text((fixture_root / "block-adjacent/pass.topic").read_text(), encoding="utf-8")
        orphan_root, orphan_comments, orphan_entities = parser.parse(orphan_path)
        orphan_page = Page("SELF-orphan", "reference", "-", 1, "orphan.topic", "reference", "Sample", "A01", "done", "-", None, None, "-", "-", "-", 1)
        orphan = Document(orphan_path, orphan_root, orphan_comments, orphan_entities, orphan_page, False)
        unreachable = validate_tree_reachability([orphan], miniature)
        if {item.rule for item in unreachable} != {"tree-reachable"} or not all(item.warning for item in unreachable):
            raise AssertionError(f"tree reachability fixture produced {unreachable}")
        described: list[Document] = []
        good = "Read one tested value of a sample file and see which type the reader gives to it."
        for name, markup in (
            ("good", f'<link-summary id="summary">{good}</link-summary><web-summary rel="summary"/>'),
            ("missing", f'<link-summary id="summary">{good}</link-summary>'),
            ("dangling", '<web-summary rel="summary"/>'),
            ("short", "<web-summary>Read one value.</web-summary>"),
            ("long", f"<web-summary>{good} {good}</web-summary>"),
            ("markup", f"<web-summary>{good} Sections &amp; keys.</web-summary>"),
            ("repeated", f"<web-summary>{good}</web-summary>"),
        ):
            described_path = topic_root / f"{name}.topic"
            described_path.write_text(f'<topic id="{name}" title="Sample">{markup}</topic>', encoding="utf-8")
            described_root, described_comments, described_entities = parser.parse(described_path)
            described_page = Page(f"SELF-{name}", "reference", "-", 1, f"{name}.topic", "reference", "Sample", "A01", "done", "-", None, None, "-", "-", "-", 1)
            described.append(Document(described_path, described_root, described_comments, described_entities, described_page, False))
            described_path.unlink()
        description_findings = web_description_findings(described)
        if [(item.path.stem, item.rule) for item in description_findings] != [
            (name, "web-description") for name in ("missing", "dangling", "short", "long", "markup", "repeated")
        ]:
            raise AssertionError(f"web-description fixture produced {description_findings}")
        (topic_root / "orphan.md").write_text("# not a topic\n", encoding="utf-8")
        format_findings = validate_tree_reachability([], miniature)
        if {item.rule for item in format_findings} != {"markup-format"}:
            raise AssertionError(f"markup-format fixture produced {format_findings}")
        for relative in (
            "docs/writerside.cfg", "docs/cfg/buildprofiles.xml", "docs/v.list", "pom.xml", BOM_POM,
            "build-config/docsite/link-hosts.txt",
        ):
            destination = miniature / relative
            destination.parent.mkdir(parents=True, exist_ok=True)
            destination.write_bytes((root / relative).read_bytes())
        for module in root.glob(PROJECT_MODULES):
            if module.is_dir():
                (miniature / module.name).mkdir(exist_ok=True)
        profile_path = miniature / "docs/cfg/buildprofiles.xml"
        profile_path.write_text(
            profile_path.read_text(encoding="utf-8").replace("Splatgames.de Software and Contributors", "Wrong copyright"),
            encoding="utf-8",
        )
        profile_findings = [item for item in profile_and_variable_findings(miniature, []) if not item.warning]
        if {item.rule for item in profile_findings} != {"profile"}:
            raise AssertionError(f"profile fixture produced {profile_findings}")
        profile_path.write_bytes((root / "docs/cfg/buildprofiles.xml").read_bytes())
        variables_path = miniature / "docs/v.list"
        variables_root = ET.parse(variables_path).getroot()
        first_variable = variables_root.findall("var")[0]
        variables_root.append(ET.Element("var", dict(first_variable.attrib)))
        ET.ElementTree(variables_root).write(variables_path, encoding="utf-8", xml_declaration=True)
        variable_findings = [item for item in profile_and_variable_findings(miniature, []) if not item.warning]
        if {item.rule for item in variable_findings} != {"variables"}:
            raise AssertionError(f"variables fixture produced {variable_findings}")
        pom_path = miniature / "pom.xml"
        pom = pom_path.read_text(encoding="utf-8")
        for form, warning in (("1.0.0-SNAPSHOT", True), ("1.0.0", False)):
            pom_path.write_text(
                # The version of the project, whatever the pom holds now, such as a release candidate
                re.sub(r"(<artifactId>aether-datafixers</artifactId>\s*<version>)[^<]*", lambda m: m.group(1) + form,
                       re.sub(r"<gson\.version>[^<]*", "<gson.version>0.0.1", pom), count=1),
                encoding="utf-8",
            )
            variables_path.write_bytes((root / "docs/v.list").read_bytes())
            library_findings = [item for item in profile_and_variable_findings(miniature, []) if "gson 0.0.1" in item.message]
            if [item.warning for item in library_findings] != [warning]:
                raise AssertionError(f"library version fixture for {form} produced {library_findings}")
    with tempfile.TemporaryDirectory(prefix="docsite-build-wrapper-selftest-") as temporary:
        temporary_root = Path(temporary)
        marker = temporary_root / "terminated"
        stub = temporary_root / "stub-builder.py"
        stub.write_text(
            "#!/usr/bin/env python3\nimport pathlib\nimport signal\nimport sys\nimport time\n"
            f"marker = pathlib.Path({str(marker)!r})\n"
            "def stop(_signum, _frame):\n    marker.write_text('cleaned', encoding='utf-8')\n    raise SystemExit(1)\n"
            "signal.signal(signal.SIGTERM, stop)\nwhile True: time.sleep(1)\n",
            encoding="utf-8",
        )
        stub.chmod(0o755)
        result = run_site_build(
            # A temporary directory of its own keeps the stub away from the lock of a real build.
            root, 5.0,
            ["env", f"TMPDIR={temporary_root}", sys.executable, str(root / "build-config/docsite/build-site.py"), "--builder", str(stub)],
        )
        if result != 1 or marker.read_text(encoding="utf-8") != "cleaned":
            raise AssertionError("build wrapper did not give a stub builder its SIGTERM cleanup path")
    print(f"check-pages: self-test passed {len(FULL_RULE_IDS)} registered rules")
    return 0


def run_site_build(root: Path, timeout: float = 1_350, command: list[str] | None = None) -> int:
    """Run the builder wrapper and request its cleanup path before returning on timeout."""
    invocation = command or [sys.executable, "build-config/docsite/build-site.py"]
    process = subprocess.Popen(invocation, cwd=root)
    try:
        return process.wait(timeout=timeout)
    except subprocess.TimeoutExpired:
        process.terminate()
        try:
            process.wait(timeout=30)
        except subprocess.TimeoutExpired:
            print("check-pages: documentation build ignored SIGTERM during cleanup", file=sys.stderr)
            return 1
        print(f"check-pages: documentation build did not finish in {timeout:g} s", file=sys.stderr)
        return 1


def parse_args(arguments: list[str]) -> argparse.Namespace:
    """Parse command-line options."""
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--page", metavar="ID")
    modes.add_argument("--area", metavar="A00")
    modes.add_argument("--measure", metavar="ID")
    modes.add_argument("--self-test", action="store_true")
    parser.add_argument("--complete", action="store_true")
    parser.add_argument("--build", action="store_true")
    return parser.parse_args(arguments)


def main(arguments: list[str]) -> int:
    """Run static checks, measurements, a real build, or deterministic self-tests."""
    global COMPLETE
    options = parse_args(arguments)
    if options.self_test:
        return self_test()
    root = repository_root()
    COMPLETE = options.complete
    partial = options.page or options.area or options.measure
    # A run for one page or area reads the shared files, but neither fails on them nor on the pages of somebody else.
    prerequisite_status = 0
    if not partial:
        prerequisite_status, output = run_prerequisites(root)
        print("\n".join(output))
        if prerequisite_status == 2:
            return 2
    broken: list[Finding] = []
    try:
        pages = read_pages(root)
        documents = parse_documents(root, pages, broken)
        schema = Schema(root / "build-config/docsite/schema/topic.v2.xsd")
    except MalformedInput as error:
        print(f"check-pages: {error}", file=sys.stderr)
        return 2
    parsed = {document.path.name for document in documents}
    topics = root / "docs/topics"
    if not COMPLETE:
        UNWRITTEN.update({Path(page.file).name for page in pages} - parsed)
    if partial:
        wanted = [page for page in pages if partial in (page.id, page.stage)]
        if not wanted:
            print(f"check-pages: no page has the id or area {partial!r}", file=sys.stderr)
            return 2
        files = {topics / page.file for page in wanted}
        for page in wanted:
            if not (topics / page.file).is_file():
                print(f"check-pages: {page.id} is not written yet: docs/topics/{page.file}")
                if not options.area:
                    return 2
    else:
        files = {document.path for document in documents} | {item.path for item in broken}
    selected = [document for document in documents if document.path in files]
    if options.measure:
        for document in selected:
            for label, value in measurements(expanded_document(document, documents)).items():
                print(f"{label}: {value}")
        return 0
    findings = [item for item in broken if item.path in files]
    try:
        across = [*validate_tree_reachability(documents, root), *web_description_findings(documents)]
        if partial:
            # Whether another page links here is not in the hands of this page's writer.
            findings.extend(item for item in across if item.path in files and item.rule != "tree-reachable")
        else:
            findings.extend(across)
            findings.extend(profile_and_variable_findings(root, documents))
            if COMPLETE:
                missing = [page for page in pages if not (topics / page.file).is_file()]
                findings.extend(Finding(topics / page.file, 1, "tree-reachable", f"{page.id} is not written") for page in missing)
        for document in selected:
            findings.extend(validate_document(document, documents, root, schema))
    except (MalformedInput, OSError, UnicodeError) as error:
        print(f"check-pages: {error}", file=sys.stderr)
        return 2
    unique = list(dict.fromkeys(findings))
    unique.sort(key=lambda item: (str(item.path), item.line, item.rule, item.message))
    for item in unique:
        print(format_finding(root, item))
    gate_count = sum(not item.warning for item in unique) + (1 if prerequisite_status else 0)
    warning_count = sum(item.warning for item in unique)
    print(f"check-pages: {gate_count} gate findings, {warning_count} warnings, {len(selected)} topics checked")
    if gate_count:
        return 1
    if options.build:
        return_code = run_site_build(root, BUILD_TIMEOUT)
        if return_code != 0:
            return 1 if return_code == 1 else 2
    return 0


BUILD_TIMEOUT = 1_350


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
