#!/usr/bin/env python3
"""Add the missing imports to freshly split Kotlin files.

Splitting a big Kotlin file leaves the fragments without imports. Doing it by hand is slow and
error prone, so this helper indexes every declaration in the module (name -> package) and then,
for each target file, adds an import for every referenced top-level symbol that is not already
imported, not declared locally and not in the same package.

Only unambiguous names (declared in exactly one package) are auto-imported; anything else is
reported so it can be handled by hand.

Usage:
  scripts/kotlin_imports.py <root-source-dir> <file-or-dir>...
"""

from __future__ import annotations

import re
import sys
from collections import defaultdict
from pathlib import Path

DECLARATION = re.compile(
    r"^(?:internal |private |public |protected )?(?:expect |actual |external |inline |suspend |"
    r"data |sealed |enum |abstract |annotation |value |open |fun interface )*"
    r"(?:class|object|interface|fun|val|var|typealias)\s+([A-Za-z_][A-Za-z0-9_]*)",
    re.MULTILINE,
)
PACKAGE = re.compile(r"^package\s+([\w.]+)", re.MULTILINE)


def index_sources(root: Path) -> dict[str, set[str]]:
    index: dict[str, set[str]] = defaultdict(set)
    for path in root.rglob("*.kt"):
        text = path.read_text()
        package = PACKAGE.search(text)
        if package is None:
            continue
        for name in DECLARATION.findall(text):
            index[name].add(package.group(1))
    return index


def existing_imports(text: str) -> tuple[set[str], set[str]]:
    full: set[str] = set()
    simple: set[str] = set()
    for line in text.splitlines():
        line = line.strip()
        if not line.startswith("import "):
            continue
        target = line[len("import "):].strip()
        full.add(target)
        simple.add(target.split(" as ")[-1].strip() if " as " in target else target.rsplit(".", 1)[-1])
    return full, simple


def local_names(text: str) -> set[str]:
    return set(DECLARATION.findall(text))


def add_imports(path: Path, index: dict[str, set[str]]) -> list[str]:
    text = path.read_text()
    package_match = PACKAGE.search(text)
    if package_match is None:
        return [f"{path}: no package"]
    package = package_match.group(1)
    full, simple = existing_imports(text)
    local = local_names(text)
    body = re.sub(r"^(import .*\n)+", "", text, flags=re.MULTILINE)

    wanted: set[str] = set()
    ambiguous: list[str] = []
    for name, packages in index.items():
        if name in simple or name in local or len(name) < 2:
            continue
        if not re.search(r"(?<![\w.])" + re.escape(name) + r"(?![\w])", body):
            continue
        if packages == {package}:
            continue
        if len(packages) > 1:
            ambiguous.append(name)
            continue
        wanted.add(f"import {next(iter(packages))}.{name}")

    missing = sorted(wanted - full)
    if not missing:
        return [f"{path.name}: nothing to add"] + ([f"  ambiguous: {', '.join(sorted(ambiguous))}"] if ambiguous else [])

    lines = text.splitlines(keepends=True)
    last_import = max((i for i, line in enumerate(lines) if line.startswith("import ")), default=None)
    if last_import is None:
        package_index = next(i for i, line in enumerate(lines) if line.startswith("package "))
        block = ["\n"] + [m + "\n" for m in missing]
        result = lines[: package_index + 1] + block + lines[package_index + 1:]
    else:
        block = [m + "\n" for m in missing]
        result = lines[: last_import + 1] + block + lines[last_import + 1:]
    path.write_text("".join(result))
    report = [f"{path.name}: +{len(missing)}"]
    if ambiguous:
        report.append(f"  ambiguous: {', '.join(sorted(ambiguous))}")
    return report


def main() -> int:
    if len(sys.argv) < 3:
        print(__doc__)
        return 2
    root = Path(sys.argv[1])
    index = index_sources(root)
    for target in sys.argv[2:]:
        path = Path(target)
        files = [path] if path.is_file() else sorted(path.rglob("*.kt"))
        for file in files:
            for line in add_imports(file, index):
                print(line)
    return 0


if __name__ == "__main__":
    sys.exit(main())
