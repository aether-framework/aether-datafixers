#!/usr/bin/env python3
# Copyright (c) 2026 Splatgames.de Software and Contributors
# Licensed under the Apache License, Version 2.0. See LICENSE.
"""Build one API documentation for all modules, the target of every %api% link of the site.

Usage:
  build-javadoc.py --out DIR --jars JARS

DIR must not exist or be empty. It receives plain HTML for upload; nothing is published. The command needs the javadoc
tool of a JDK 17 or later. JARS holds the third-party libraries of all modules, which Maven can copy there:

  mvn compile dependency:copy-dependencies -DoutputDirectory=JARS -DexcludeGroupIds=de.splatgames.aether.datafixers

JARS is an absolute path. Only sources and libraries are read, so the command can run beside other builds. Afterwards every %api% link of the topics is looked up in the result.

The command exits with 0 on success, 1 when javadoc fails or a link has no target, and 2 for unusable arguments.
"""
from __future__ import annotations

import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET

POM = {"m": "http://maven.apache.org/POM/4.0.0"}
API_LINK_RE = re.compile(r'"%api%/([^"#]+)')


def repository_root() -> Path:
    """Return the repository root containing this script."""
    return Path(__file__).resolve().parents[2]


def managed_modules(root: Path) -> list[str]:
    """Return the published modules, as the bill of materials names them."""
    bom = ET.parse(root / "aether-datafixers-bom/pom.xml").getroot()
    names = [element.text or "" for element in bom.findall(".//m:dependencies/m:dependency/m:artifactId", POM)]
    return [name for name in names if (root / name / "src/main/java").is_dir()]


def packages(root: Path, modules: list[str]) -> list[str]:
    """Return every public package of the modules."""
    found: set[str] = set()
    for module in modules:
        sources = root / module / "src/main/java"
        found.update(".".join(path.parent.relative_to(sources).parts) for path in sources.rglob("*.java"))
    return sorted(name for name in found if name and "internal" not in name.split("."))


def missing_targets(root: Path, out: Path) -> list[str]:
    """Return the %api% links of the topics that the result does not hold."""
    links = {
        link for topic in (root / "docs/topics").rglob("*.topic")
        for link in API_LINK_RE.findall(topic.read_text(encoding="utf-8"))
    }
    return sorted(link for link in links if not (out / link).is_file())


def main(arguments: list[str]) -> int:
    """Run javadoc over the module sources and check the links of the site."""
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--jars", type=Path, required=True)
    options = parser.parse_args(arguments)
    root = repository_root()
    out = options.out.resolve()
    javadoc = shutil.which("javadoc")
    if javadoc is None:
        print("build-javadoc: javadoc is not on the PATH; install a JDK", file=sys.stderr)
        return 2
    if out.exists() and (not out.is_dir() or any(out.iterdir())):
        print(f"build-javadoc: {out} is not empty", file=sys.stderr)
        return 2
    if not any(options.jars.glob("*.jar")):
        print(f"build-javadoc: no libraries in {options.jars}", file=sys.stderr)
        return 2
    modules = managed_modules(root)
    version = (ET.parse(root / "docs/v.list").getroot().find("var[@name='version']")).attrib["value"]
    title = f"Aether Datafixers {version} API"
    command = [
        javadoc, "-quiet", "-Xdoclint:none", "-protected", "-notimestamp", "--release", "17", "-encoding", "UTF-8",
        "-charset", "UTF-8", "-doctitle", title, "-windowtitle", title, "-d", str(out),
        "--source-path", os.pathsep.join(str(root / module / "src/main/java") for module in modules),
        "--class-path", str(options.jars.resolve() / "*"), *packages(root, modules),
    ]
    completed = subprocess.run(command, cwd=root, capture_output=True, text=True, check=False)
    if completed.returncode != 0 or not (out / "index.html").is_file():
        print((completed.stdout + completed.stderr)[-4000:], file=sys.stderr)
        print(f"build-javadoc: javadoc ended with {completed.returncode}", file=sys.stderr)
        return 1
    missing = missing_targets(root, out)
    for link in missing:
        print(f"build-javadoc: linked from a topic, but not in the API documentation: {link}", file=sys.stderr)
    print(f"build-javadoc: {len(modules)} modules, {len(list(out.rglob('*.html')))} pages in {out}")
    return 1 if missing else 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
