#!/usr/bin/env python3
"""Keep configuration, persistence and layout independent of the live Android window host."""
from pathlib import Path
import re
import sys

root = Path(__file__).resolve().parents[1] / 'app/src/main/java/cn/paperfly/workbench'
errors = []
android_storage = {
    'android.content.Context', 'android.content.SharedPreferences', 'android.util.AtomicFile',
    'android.os.Handler', 'android.os.Looper',
}
for path in sorted(list(root.rglob('*.java')) + list(root.rglob('*.kt'))):
    rel = path.relative_to(root)
    text = path.read_text()
    imports = re.findall(r'^import\s+([\w.]+);?', text, re.MULTILINE)
    for dependency in imports:
        if dependency.startswith('rikka.shizuku.') and rel.parts[0] != 'activation':
            errors.append(f'{rel}: Shizuku SDK is only allowed in activation/')
        if rel.parts[0] == 'model':
            allowed = dependency.startswith(('java.', 'kotlin.', 'cn.paperfly.workbench.model.'))
        elif rel.parts[0] == 'data':
            allowed = dependency.startswith(('java.', 'kotlin.', 'org.json.', 'cn.paperfly.workbench.model.',
                                              'cn.paperfly.workbench.data.')) or dependency in android_storage
        elif path.name in {'StageLayout.kt', 'StageLayout.java', 'StagePresentation.kt', 'StagePresentation.java', 'CardSession.kt', 'CardSession.java', 'PaneLayout.kt', 'PaneLayout.java', 'WindowLoadQueue.kt', 'WindowLoadQueue.java', 'WindowCanvasPolicy.kt', 'WindowCanvasPolicy.java', 'TaskHandoff.kt', 'TaskHandoff.java', 'TaskRestore.kt', 'TaskRestore.java', 'EntryRoute.kt', 'EntryRoute.java', 'AdbEndpointIdentity.kt', 'AdbEndpointIdentity.java', 'AdbEndpointCatalog.kt', 'AdbEndpointCatalog.java', 'AdbPrerequisites.kt', 'AdbPrerequisites.java', 'RootActivationPolicy.kt', 'RootActivationPolicy.java', 'DockModel.kt', 'DockModel.java', 'MultitouchGesture.kt', 'MultitouchGesture.java', 'BridgeSource.kt', 'BridgeSource.java', 'ShizukuAccess.kt', 'ShizukuAccess.java'}:
            # Pure layout/policy code: no Android framework, only the model and other pure workbench code.
            allowed = not dependency.startswith(('android.', 'androidx.'))
        else:
            continue
        if not allowed:
            errors.append(f'{rel}: invalid layer dependency {dependency}')

for name in ['MainActivity.kt', 'MainActivity.java', 'StageActivity.kt', 'StageActivity.java']:
    path = root / name
    if not path.exists():
        continue
    text = path.read_text()
    if re.search(r'\.(?:get|put)String\("components"', text):
        errors.append(f'{name}: legacy component storage bypasses WorkspaceRepository')

main_path = root / 'MainActivity.kt'
if not main_path.exists():
    main_path = root / 'MainActivity.java'
main_text = main_path.read_text()
on_start = re.search(r'(?:protected void|override fun) onStart\(\)\s*\{.*?\n    \}', main_text, re.DOTALL)
if on_start is not None and 'StageActivity.closeForLaunch()' in on_start.group(0):
    errors.append('MainActivity: onStart must not close a retained Stage session')
stage_path = root / 'StageActivity.kt'
if not stage_path.exists():
    stage_path = root / 'StageActivity.java'
stage_text = stage_path.read_text()
if re.search(r'onTrimMemory\((int|level: Int)\)\s*\{?[^}]*TRIM_MEMORY_BACKGROUND', stage_text):
    errors.append('StageActivity: ordinary background trim must not end the retained session')

manifest = (root.parents[3] / 'AndroidManifest.xml').read_text()
main_activity = re.search(r'<activity\s+android:name="\.MainActivity"(.*?)</activity>', manifest, re.DOTALL)
if main_activity is None or 'android.intent.category.LAUNCHER' not in main_activity.group(1):
    errors.append('AndroidManifest.xml: MainActivity must be the direct desktop entry')
if 'android:name=".LauncherActivity"' in manifest:
    errors.append('AndroidManifest.xml: remove the noHistory launcher trampoline')
stage_activity = re.search(r'<activity\s+android:name="\.StageActivity"[^>]*', manifest)
if stage_activity is None or 'android:launchMode="singleTask"' not in stage_activity.group(0) or 'android:taskAffinity=".stage"' not in stage_activity.group(0):
    errors.append('AndroidManifest.xml: StageActivity must stay in its own singleTask affinity for warm recovery')

if errors:
    print('\n'.join(errors), file=sys.stderr)
    sys.exit(1)
print('Architecture boundaries passed: model, storage, layout and legacy persistence access.')
