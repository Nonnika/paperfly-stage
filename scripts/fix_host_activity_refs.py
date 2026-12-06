#!/usr/bin/env python3
"""Rewrite Activity-only calls in `stage/host` to go through the scene's host Activity.

The stage scene is a view now, so helpers that used to call `getSharedPreferences`, `window`,
`packageManager`, … on the Activity must reach the hosting Activity through `host`. Values that are
plain `Context` parameters keep `this` because a View is a Context too.
"""
import pathlib, re

host = pathlib.Path('app/src/main/java/cn/paperfly/workbench/stage/host')
KEYWORDS = ('package', 'import', 'class', 'fun ', 'override', 'private', 'internal', 'public',
            'return', 'object', 'interface', 'this@', '//', '*', '}')

SIMPLE = [
    (r'(?<![\w.])getSharedPreferences\(', 'host.getSharedPreferences('),
    (r'(?<![\w.])windowManager\.', 'host.windowManager.'),
    (r'(?<![\w.])getString\(', 'host.getString('),
    (r'(?<![\w.])isFinishing\b', 'host.isFinishing'),
    (r'(?<![\w.])isDestroyed\b', 'host.isDestroyed'),
    (r'(?<![\w.])isChangingConfigurations\b', 'host.isChangingConfigurations'),
    (r'(?<![\w.])packageManager\b', 'host.packageManager'),
    (r'(?<![\w.])contentResolver\.', 'host.contentResolver.'),
    (r'(?<![\w.])startActivityForResult\(', 'host.startActivityForResult('),
    (r'(?<![\w.])startActivity\(', 'host.startActivity('),
    (r'(?<![\w.])finish\(\)', 'host.finish()'),
    (r'(?<![\w.])moveTaskToBack\(', 'host.moveTaskToBack('),
    (r'(?<![\w.])resources\.displayMetrics', 'host.resources.displayMetrics'),
    (r'(?<![\w.])resources\.configuration', 'host.resources.configuration'),
    (r'(?<![\w.])window\.decorView', 'host.window.decorView'),
    (r'(?<![\w.])window\.setDecorFitsSystemWindows', 'host.window.setDecorFitsSystemWindows'),
    (r'(?<![\w.])window\.attributes', 'host.window.attributes'),
    (r'(?<![\w.])window\.insetsController', 'host.window.insetsController'),
    (r'(?<![\w.])window\.clearFlags', 'host.window.clearFlags'),
    (r'(?<![\w.])window\.addFlags', 'host.window.addFlags'),
    # Widgets and dialogs need a real Activity, not a View.
    (r'(?<![\w.])Toast\.makeText\(\s*this,', 'Toast.makeText(host,'),
    (r'(?<![\w.])WorkbenchDialog\(this,', 'WorkbenchDialog(host,'),
    (r'(?<![\w.])WorkbenchUi\.(\w+)\(this,', r'WorkbenchUi.\1(host,'),
    (r'(?<![\w.])AppPanel\(this,', 'AppPanel(host,'),
    (r'(?<![\w.])WorkspaceManager\(this,', 'WorkspaceManager(host,'),
    (r'(?<![\w.])ShortcutsPanel\.show\(this,', 'ShortcutsPanel.show(host,'),
    (r'(?<![\w.])DockPreferencesPanel\(\s*this,', 'DockPreferencesPanel(\n        host,'),
    (r'(?<![\w.])LinearLayout\(this\)', 'LinearLayout(host)'),
    (r'(?<![\w.])TextView\(this\)', 'TextView(host)'),
    (r'(?<![\w.])View\(this\)', 'View(host)'),
    (r'(?<![\w.])StageMenu\.create\(\s*this,', 'StageMenu.create(\n        host,'),
    (r'(?<![\w.])SplitWindowMenu\.create\(this,', 'SplitWindowMenu.create(host,'),
    (r'(?<![\w.])SplitCardPanel\.create\(\s*this,', 'SplitCardPanel.create(\n            host,'),
    (r'(?<![\w.])WindowArrangementPanel\(this,', 'WindowArrangementPanel(host,'),
    (r'(?<![\w.])ParallelLayoutPicker\(this,', 'ParallelLayoutPicker(host,'),
]
changed = []
for path in sorted(host.glob('*.kt')):
    text = path.read_text()
    lines = text.split('\n')
    out = []
    for line in lines:
        if line.lstrip().startswith(KEYWORDS):
            out.append(line)
            continue
        new = line
        for pattern, repl in SIMPLE:
            new = re.sub(pattern, repl, new)
        out.append(new)
    text = '\n'.join(out)
    if text != path.read_text():
        path.write_text(text)
        changed.append(path.name)
print('changed:', ', '.join(changed) if changed else 'none')
