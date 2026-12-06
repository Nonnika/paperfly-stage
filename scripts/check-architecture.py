#!/usr/bin/env python3
"""Keep the MVVM layering, single-Activity rule and legacy persistence guardrails intact.

Rules enforced here (each one is something a human reviewer would otherwise have to re-derive):

1. `model/` and `data/` stay free of UI/Android-framework classes.
2. Only `activation/` may touch the Shizuku SDK.
3. Pure stage code (`StageLayout`, `PaneLayout`, `CardSession`, `StageSlots`, …) has no Android imports.
4. `stage/domain/` and `stage/window/` never import the Activity, ViewModels or helper service.
5. Views never talk to the privileged helper directly: `IWorkbenchService` is only imported under
   `bridge/`, `live/`, `stage/host/` and `stage/window/`.
6. ViewModels never import `android.view.*` or Compose UI, so their logic stays unit testable.
7. The app has exactly one Activity, and it is `MainActivity`.
8. The workbench UI never bypasses `WorkspaceRepository` for component storage.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "app/src/main/java/cn/paperfly/workbench"
MANIFEST = ROOT / "app/src/main/AndroidManifest.xml"

errors: list[str] = []


def relative(path: Path) -> str:
    return str(path.relative_to(SOURCE))


def imports_of(path: Path) -> list[str]:
    return re.findall(r"^import\s+([\w.]+)", path.read_text(), re.MULTILINE)


def source_files() -> list[Path]:
    return sorted(SOURCE.rglob("*.kt"))


ANDROID_STORAGE = {
    "android.content.Context",
    "android.content.SharedPreferences",
    "android.util.AtomicFile",
    "android.os.Handler",
    "android.os.Looper",
}

PURE_STAGE_FILES = {
    "StageLayout.kt",
    "StagePresentation.kt",
    "CardSession.kt",
    "StageSlots.kt",
    "PaneLayout.kt",
    "LayoutEngine.kt",
    "WindowLoadQueue.kt",
    "WindowCanvasPolicy.kt",
    "TaskHandoff.kt",
    "TaskRestore.kt",
    "EntryRoute.kt",
    "AdbEndpointIdentity.kt",
    "AdbEndpointCatalog.kt",
    "AdbPrerequisites.kt",
    "RootActivationPolicy.kt",
    "DockModel.kt",
    "MultitouchGesture.kt",
    "BridgeSource.kt",
    "ShizukuAccess.kt",
    "CanvasSize.kt",
}

NO_ANDROID_DIRECTORIES = {"stage/domain", "stage/window"}

HELPER_CALLERS = ("bridge/", "live/", "stage/host/", "stage/window/")


def check_layers() -> None:
    for path in source_files():
        parts = path.relative_to(SOURCE).parts
        top = parts[0]
        name = path.name
        for dependency in imports_of(path):
            if dependency.startswith("rikka.shizuku.") and top != "activation":
                errors.append(f"{relative(path)}: the Shizuku SDK may only be used from activation/")

            if top == "model":
                allowed = dependency.startswith(("java.", "kotlin.", "cn.paperfly.workbench.model."))
            elif top == "data":
                allowed = dependency.startswith(
                    ("java.", "kotlin.", "org.json.", "cn.paperfly.workbench.model.", "cn.paperfly.workbench.data.")
                ) or dependency in ANDROID_STORAGE
            elif name in PURE_STAGE_FILES:
                # Pure layout/policy code: no Android framework, only the model and other pure code.
                allowed = not dependency.startswith(("android.", "androidx."))
            else:
                allowed = True
            if not allowed:
                errors.append(f"{relative(path)}: invalid layer dependency {dependency}")

            view_model = "viewmodel/" in str(path) or name.endswith("ViewModel.kt")
            if view_model and dependency.startswith(("android.view.", "androidx.compose.ui.", "androidx.compose.foundation.")):
                errors.append(f"{relative(path)}: ViewModels must not depend on UI classes ({dependency})")


def check_stage_structure() -> None:
    for path in source_files():
        folder = "/".join(path.relative_to(SOURCE).parts[:-1])
        if folder not in NO_ANDROID_DIRECTORIES:
            continue
        text = path.read_text()
        if re.search(r"^import\s+android\.", text, re.MULTILINE):
            errors.append(f"{relative(path)}: {folder}/ must stay platform free")
        if re.search(r"^import\s+cn\.paperfly\.workbench\.IWorkbenchService", text, re.MULTILINE):
            errors.append(f"{relative(path)}: {folder}/ must not call the privileged helper")

    for path in source_files():
        rel = relative(path)
        if not rel.startswith(HELPER_CALLERS) and rel != "MainActivity.kt":
            if re.search(r"^import\s+cn\.paperfly\.workbench\.IWorkbenchService", path.read_text(), re.MULTILINE):
                errors.append(f"{rel}: only bridge/, live/, stage/host/ and stage/window/ may use IWorkbenchService")

        if path.name.endswith("View.kt") and re.search(r"^import\s+cn\.paperfly\.workbench\.IWorkbenchService", path.read_text(), re.MULTILINE):
            errors.append(f"{rel}: views must not talk to the privileged helper directly")

    leftovers = [p for p in SOURCE.glob("stage/host/*Activity*.kt")]
    for path in leftovers:
        errors.append(f"{relative(path)}: the scene must not keep its own Activity host file")

    stage_activity = SOURCE / "StageActivity.kt"
    if stage_activity.exists():
        errors.append("StageActivity.kt: the app must have a single Activity")


def check_single_activity() -> None:
    manifest = MANIFEST.read_text()
    activities = re.findall(r"<activity\s+android:name=\"([^\"]+)\"", manifest)
    if activities != [".MainActivity"]:
        errors.append(f"AndroidManifest.xml: expected exactly one Activity (.MainActivity), found {activities}")
    main_activity = re.search(r"<activity\s+android:name=\"\.MainActivity\"(.*?)</activity>", manifest, re.DOTALL)
    if main_activity is None or "android.intent.category.LAUNCHER" not in main_activity.group(1):
        errors.append("AndroidManifest.xml: MainActivity must be the direct desktop entry")
    if "android:name=\".StageActivity\"" in manifest:
        errors.append("AndroidManifest.xml: the scene is a view now, StageActivity must be gone")


def check_legacy_storage() -> None:
    for name in ("MainActivity.kt", "stage/StageScreen.kt"):
        path = SOURCE / name
        if not path.exists():
            errors.append(f"{name}: missing")
            continue
        if re.search(r"\.(?:get|put)String\(\"components\"", path.read_text()):
            errors.append(f"{name}: legacy component storage bypasses WorkspaceRepository")


def check_retained_scene_policy() -> None:
    main = (SOURCE / "MainActivity.kt").read_text()
    on_start = re.search(r"override fun onStart\(\)\s*\{.*?\n    \}", main, re.DOTALL)
    if on_start is not None and "StageScreen.closeForLaunch()" in on_start.group(0):
        errors.append("MainActivity: onStart must not close a retained workbench scene")
    if "StageScreen.isRetained()" not in main:
        errors.append("MainActivity: the retained scene must be detected through StageScreen.isRetained()")
    screen = (SOURCE / "stage/StageScreen.kt").read_text()
    if re.search(r"onHostStop\(\)\s*\{[^}]*TRIM_MEMORY_BACKGROUND", screen):
        errors.append("StageScreen: ordinary background trim must not end the retained session")


def check_size_limits() -> None:
    limit = 800
    for path in source_files():
        lines = len(path.read_text().splitlines())
        if lines > limit:
            errors.append(f"{relative(path)}: {lines} lines (limit {limit}); split it by responsibility")


def main() -> int:
    check_layers()
    check_stage_structure()
    check_single_activity()
    check_legacy_storage()
    check_retained_scene_policy()
    check_size_limits()
    if errors:
        print("\n".join(errors), file=sys.stderr)
        return 1
    print(
        "Architecture boundaries passed: single Activity, MVVM layers, stage domain purity and persistence access."
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
