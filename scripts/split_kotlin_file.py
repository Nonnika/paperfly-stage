#!/usr/bin/env python3
"""Split a Kotlin file into one file per top-level declaration.

Compose screens grow into files nobody can navigate. This helper cuts a Kotlin source file at its
top-level declaration boundaries (including annotations, KDoc and the preceding blank line) and
writes one file per declaration. Each new file gets the original `package` line plus every import
whose simple name is still referenced in that body.

Usage:
  scripts/split_kotlin_file.py <source.kt> <target-dir> [--keep-header NAME]
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

DECLARATION = re.compile(
    r"^(?:@\w+(?:\([^)]*\))?\n)*"
    r"(?:internal |private |public |protected )?(?:expect |actual |inline |suspend |operator |"
    r"data |sealed |enum |abstract |annotation |value |open )*"
    r"(?:class|object|interface|fun|val|var|typealias)\s+",
    re.MULTILINE,
)
TOP_START = re.compile(
    r"^(?=(?:@\w+|internal |private |public |data |sealed |enum |abstract |open |object |class |interface |fun |val |var ))",
    re.MULTILINE,
)
DECLARATION_KEYWORD = re.compile(
    r"^(?:internal |private |public |protected |expect |actual |inline |suspend |operator |data |sealed |"
    r"enum |abstract |annotation |value |open )*(?:class|object|interface|fun|val|var|typealias)\b"
)
DECLARATION_KEYWORD = re.compile(
    r"^(?:internal |private |public |protected |expect |actual |inline |suspend |operator |data |"
    r"sealed |enum |abstract |annotation |value |open )*(?:class|object|interface|fun|val|var|typealias)\b"
)
NAME = re.compile(r"(?:class|object|interface|fun|val|var|typealias)\s+(?:<[^>]+>\s*)?([A-Za-z_][A-Za-z0-9_]*)")


def split_declarations(lines: list[str]) -> list[tuple[str, list[str]]]:
    starts: list[int] = []
    in_block_comment = False
    in_string = False
    paren = 0
    pending_annotations: list[int] = []
    def track(line: str) -> None:
        nonlocal paren, in_string
        escaped = False
        for char in line:
            if in_string:
                if escaped:
                    escaped = False
                elif char == "\\":
                    escaped = True
                elif char == '"':
                    in_string = False
                continue
            if char == '"':
                in_string = True
            elif char == "(":
                paren += 1
            elif char == ")":
                paren -= 1


    for index, line in enumerate(lines):
        depth_before = paren
        stripped = line.strip()
        track(line)
        if stripped.startswith("/*") or stripped.startswith("/**"):
            in_block_comment = not stripped.endswith("*/")
            continue
        if in_block_comment:
            if stripped.endswith("*/"):
                in_block_comment = False
            continue
        if depth_before != 0 or not stripped:
            continue
        if stripped.startswith("@"):
            # An annotation belongs to the declaration that follows it, so remember it as a pending
            # prefix instead of starting a block of its own.
            pending_annotations.append(index)
            continue
        if line[0] in " \t" or not DECLARATION_KEYWORD.match(stripped):
            continue
        starts.append(pending_annotations[0] if pending_annotations else index)
        pending_annotations.clear()

    blocks: list[tuple[str, list[str]]] = []
    for position, start in enumerate(starts):
        end = starts[position + 1] if position + 1 < len(starts) else len(lines)
        chunk = lines[start:end]
        # Keep the declaration's closing brace, but not the blank lines/annotations of the next one.
        while chunk and not chunk[-1].strip():
            chunk.pop()
        while chunk and chunk[-1].strip().startswith("@"):
            chunk.pop()
            while chunk and not chunk[-1].strip():
                chunk.pop()
        text = "\n".join(chunk)
        match = NAME.search(text)
        if match is None:
            continue
        blocks.append((match.group(1), chunk))
    return blocks


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("source")
    parser.add_argument("target_dir")
    parser.add_argument("--keep", action="append", default=[], help="declaration to keep in the source file")
    args = parser.parse_args()

    source = Path(args.source)
    text = source.read_text()
    lines = text.split("\n")
    package_line = next(line for line in lines if line.startswith("package "))
    imports = [line for line in lines if line.startswith("import ")]
    body_start = 1
    for index, line in enumerate(lines):
        if line.startswith(("package ", "import ")) or not line.strip():
            body_start = index + 1
            continue
        break

    blocks = split_declarations(lines[body_start:])
    target_dir = Path(args.target_dir)
    target_dir.mkdir(parents=True, exist_ok=True)

    def simple(import_line: str) -> str:
        target = import_line[len("import "):].strip()
        return target.split(" as ")[-1].strip() if " as " in target else target.rsplit(".", 1)[-1]

    kept: list[str] = []
    written: list[str] = []
    for name, chunk in blocks:
        body = "\n".join(chunk).rstrip()
        if name in args.keep:
            kept.append(body)
            continue
        used = [line for line in imports if re.search(r"\b" + re.escape(simple(line)) + r"\b", body)]
        new_file = target_dir / f"{name}.kt"
        new_file.write_text("\n".join([package_line, ""] + used + ["", body, ""]))
        written.append(new_file.name)

    source.write_text("\n".join([package_line, ""] + imports + ["", "\n\n".join(kept), ""]))
    print(f"{source.name}: kept {len(kept)}, wrote {len(written)}")
    for name in written:
        print("  ", name)
    return 0


if __name__ == "__main__":
    sys.exit(main())
