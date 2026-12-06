#!/usr/bin/env python3
"""Split a `StageScreen` extension-function file into one file per responsibility group.

The scene's behaviour lives in `internal fun StageScreen.xxx()` extensions grouped by topic. Some of
those files grew past 700 lines, which makes them hard to navigate. This helper extracts a named
subset of functions (whole bodies, including overloads and their KDoc) into a new file in the same
package, copying only the imports those bodies need.

Usage:
  scripts/split_stage_host.py <source.kt> <target.kt> func1 func2 ...
  scripts/split_stage_host.py <source.kt> --list
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

FUNCTION = re.compile(r"^internal (?:fun|val|var) StageScreen\.(\w+)")


def spans(lines: list[str]) -> list[tuple[str, int, int]]:
    starts = [(i, FUNCTION.match(line).group(1)) for i, line in enumerate(lines) if FUNCTION.match(line)]
    result = []
    for index, (start, name) in enumerate(starts):
        end = starts[index + 1][0] if index + 1 < len(starts) else len(lines)
        while end > start and not lines[end - 1].strip():
            end -= 1
        result.append((name, start, end))
    return result


def simple_name(import_line: str) -> str:
    target = import_line[len("import "):].strip()
    return target.split(" as ")[-1].strip() if " as " in target else target.rsplit(".", 1)[-1]


def main() -> int:
    source = Path(sys.argv[1])
    lines = source.read_text().split("\n")
    found = spans(lines)
    if len(sys.argv) == 3 and sys.argv[2] == "--list":
        for name, start, end in found:
            print(f"{name:40s} lines {start + 1}-{end}")
        return 0

    target = Path(sys.argv[2])
    wanted = sys.argv[3:]
    unknown = [w for w in wanted if w not in {n for n, _, _ in found}]
    if unknown:
        print(f"unknown functions: {', '.join(unknown)}", file=sys.stderr)
        return 1

    imports = [line for line in lines if line.startswith("import ")]
    bodies: list[str] = []
    removed: set[int] = set()
    for name, start, end in found:
        if name not in wanted:
            continue
        body_start = start
        while body_start > 0 and (lines[body_start - 1].strip().startswith(("@", "/**", "*", "//"))):
            body_start -= 1
        bodies.append("\n".join(lines[body_start:end]))
        removed.update(range(body_start, end))

    body = "\n\n".join(bodies)
    used = [line for line in imports if re.search(r"\b" + re.escape(simple_name(line)) + r"\b", body)]
    target.write_text(
        "package cn.paperfly.workbench.stage.host\n\n"
        + "\n".join(sorted(set(used)))
        + "\n\n"
        + body
        + "\n"
    )

    remaining = [line for index, line in enumerate(lines) if index not in removed]
    text = "\n".join(remaining)
    while "\n\n\n" in text:
        text = text.replace("\n\n\n", "\n\n")
    source.write_text(text)
    print(f"{target.name}: {len(bodies)} functions; {source.name}: {len(found) - len(bodies)} left")
    return 0


if __name__ == "__main__":
    sys.exit(main())
