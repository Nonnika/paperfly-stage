#!/usr/bin/env python3
"""Print the imports a moved Kotlin class needs to keep compiling.

The stage scene was moved from the app root package into `stage`; its host extension functions and
the view widgets it builds live in several packages. Rather than guessing, this script collects the
members the class references and lists the packages that declare them.
"""
import re
import sys
from collections import defaultdict
from pathlib import Path

root = Path('app/src/main/java')
index = defaultdict(set)
decl = re.compile(r'^(?:internal |private |public )?(?:sealed |data |enum |abstract |open )*'
                  r'(?:class|object|interface|fun|val|var)\s+([A-Za-z_][A-Za-z0-9_]*)', re.MULTILINE)
for path in root.rglob('*.kt'):
    text = path.read_text()
    package = re.search(r'^package\s+([\w.]+)', text, re.MULTILINE)
    if not package:
        continue
    for name in decl.findall(text):
        index[name].add(package.group(1))

target = Path(sys.argv[1])
body = target.read_text()
body = re.sub(r'^import .*\n', '', body, flags=re.MULTILINE)
already = {line.rsplit('.', 1)[-1] for line in target.read_text().splitlines() if line.startswith('import ')}
local = set(decl.findall(body))
missing = defaultdict(list)
for name, packages in index.items():
    if name in already or name in local or len(name) < 3:
        continue
    if not re.search(r'(?<![\w.])' + re.escape(name) + r'(?![\w])', body):
        continue
    if len(packages) == 1:
        missing[next(iter(packages))].append(name)
for package in sorted(missing):
    print(f'--- {package}')
    print('  ' + ', '.join(sorted(missing[package])))
