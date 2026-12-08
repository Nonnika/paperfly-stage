# Repository Guidelines

Guidance for AI assistants working in `paperfly-stage` (Gradle root name `OpenWorkbench`, package `cn.paperfly.workbench`): a Kotlin/Compose Android tablet workbench that hosts real app windows on self-created virtual displays through a shell/root/Shizuku helper.

## Project Overview

- Product: "开放工作台 / PaperFly Stage" — a rail + Dock + split/freeform/multi-tile window shell for Android tablets (minSdk 30).
- This repo is the **Kotlin fork** of `businiaoyo/paperfly-stage`. All first-party code is Kotlin; `third_party/libadb-android-bc` stays Java to track upstream.
- No root required: activation runs a helper process as `shell` (wireless/USB ADB) or via Shizuku/Root, talking to the app over the AIDL interface `IWorkbenchService`.
- Docs (README, code comments in Kotlin files, `.ralph/mvvm-refactor.md`) are the only process docs. There is **no CI**.

## Architecture & Data Flow

Three layers, one process boundary:

```
App process (uid = app)
  MainActivity (only Activity, Compose host)
    ├─ Compose: home / activation / software update  (navigation/AppNavigation.kt)
    └─ StageScreen (FrameLayout added below Compose content, kept alive)
         ├─ TextureView per card (stage/window/AppWindow.kt)
         └─ Compose overlay layers (*Layer.kt: Dock, menus, dividers, covers)
                  │  bridge/WorkbenchController + stage/host/LoadLauncher
                  │  IWorkbenchService (AIDL, Binder, never throws across)
                  ▼
Helper process (shell uid 2000 / root uid 0, or Shizuku UserService)
  StandaloneServer.main → WorkbenchService : IWorkbenchService.Stub
    ├─ LiveWindowEngine   VirtualDisplay + Surface + input injection + task ops
    ├─ StageEngine        legacy window path (root only)
    └─ RecentTaskAccess / MemorySampler
```

Key wiring rules:

- `bridge/BridgeState.kt` is the **only trusted source of a Binder handle**; `BridgeProvider` (exported) accepts it after `BridgeAccess.accepts(uid, version, VERSION_CODE)` — shell/root uid and an exact version match.
- `WorkbenchService` re-checks `checkCaller()` (uid == ownerUid) and `matchesSession(token)` on every call; sessions die via `IBinder.linkToDeath`.
- Geometry decisions live in the **View/stage layer** (`StageLayout`, `CardSession`, `StageScreen`), never in Compose: the rectangles handed to the helper must match what is drawn.
- Compose reads state objects (`*State.kt` with `mutableStateOf`) and reports gestures back; `stage/host/*.kt` are `internal fun StageScreen.xxx()` extension files carrying the business logic.
- Navigation is hand-rolled: `sealed interface AppScreen { Home, Stage, SoftwareUpdate, Activation }` + `AppNavigator` (a `ViewModel`). `AppScreen.Stage` renders `Unit` because the scene is a sibling native View, mounted at index 0 of `android.R.id.content` (`MainActivity.createStage()`), and merely hidden/shown.

Representative end-to-end flow (open one live window):

`WindowAdd.addTarget` → `AppWindow` + `TextureView` → `StageWindowHostBridge.surfaceReady` → `WindowLoadQueue` → `LoadLauncher.startLoad` (worker thread) → `openLiveInstanceWithBuffer` → `LiveWindowEngine.openInstance` (`LiveDisplay.create` → `VirtualDisplay`, `launchOnDisplay`) → `StageWindowHostBridge.surfaceFrame` (frame accounting, `CanvasCommitQueue`).

Persistence flow: `WorkspacePersistence` (single-thread executor + main `Handler`) → `WorkspaceRepository` (`@Synchronized`, pure JVM) → `WorkspaceCodec` (`SCHEMA_VERSION = 12`, versioned JSON) → `AndroidWorkspaceStorage` (`AtomicFile(filesDir/workspaces.json)`). SharedPreferences files named `"workspace"`, `"wireless_activation"`, `"root_activation"`, `"shizuku_activation"`, `"parallel_layout_prefs"` hold **diagnostics/activation state, not configuration** — configuration goes through `WorkspaceRepository` only.

## Key Directories

| Path | Purpose |
| --- | --- |
| `app/src/main/java/cn/paperfly/workbench/` | Root package: `MainActivity`, `BridgeProvider`, `StandaloneServer` (helper `main`), `WorkbenchTileService`, `StageWindowHostBridge` |
| `.../stage/` | Workbench scene: `StageScreen`, `StageSceneBuilder`, pure geometry (`StageLayout`, `CardSession`, `StageSlots`, `PaneLayout`), `*Layer.kt` Compose overlays, `*State.kt` |
| `.../stage/host/` | `internal fun StageScreen.*` extension modules (lifecycle, load, dock, parallel, canvas, arrangements) — no new types |
| `.../stage/window/` | One live card: `AppWindow` (FrameLayout + TextureView), `LoadRequest`, `LoadRunner`, `CanvasUpdate` |
| `.../home/`, `.../home/ui/` | Home logic + `HomeViewModel`, `AppCatalog`, `AppPanel`; Compose home UI (`HomeUiState`/`HomeActions` in `home/ui/HomeScreenState.kt`) |
| `.../activation/` | Wireless ADB pairing, Shizuku, Root; only package allowed to import `rikka.shizuku.*` |
| `.../bridge/` | AIDL implementation, `BridgeState`, `WorkbenchController`, `Activation` script bodies |
| `.../live/` | Privileged side: `LiveWindowEngine`, `LiveDisplay`, OEM policy tables, `RecentTaskAccess`, `MemorySampler` |
| `.../data/`, `.../model/` | Platform-free model types and JSON persistence/migration |
| `.../ui/` | Shared Compose design system: `FlatTheme.kt`, `FlatComponents.kt`, `DialogSurface.kt`, `WorkbenchDialog.kt` |
| `app/src/main/aidl/.../IWorkbenchService.aidl` | 27-method Binder contract; `app/src/main/assets/activate.sh` is the helper launcher |
| `app/src/test/java/cn/paperfly/workbench/` | 75 JUnit4 classes (522 tests), mirroring package paths |
| `app/src/debug/.../*Validation.kt` | Device self-checks armed by one-shot files; `app/src/release/` mirrors them as empty stubs |
| `third_party/libadb-android-bc/` | `:wireless-adb` Java ADB/protocol library (pairing, SPAKE2, streams) |
| `validation/probe/` | `:probe` disposable APK fixture for drag/IME/multi-window checks; never a dependency of `:app` |
| `scripts/`, `docs/logs/` | Architecture gate + one-off codemods; dated problem-fix logs |

## Development Commands

Run from the repo root. JDK 17 required; `ANDROID_HOME` (or `local.properties` `sdk.dir`) must point at an SDK with platform 36.

```sh
# Full gate — architecture script first (it is NOT wired into Gradle)
python3 scripts/check-architecture.py
./gradlew :app:testDebugUnitTest :wireless-adb:testDebugUnitTest :app:assembleDebug :app:lintDebug

# Offline / clean-shell variant used as the acceptance chain
python3 scripts/check-architecture.py \
  && ./gradlew :app:testDebugUnitTest :wireless-adb:testDebugUnitTest \
       :app:assembleDebug :app:assembleRelease --offline

# Single test class / method
./gradlew :app:testDebugUnitTest --tests "cn.paperfly.workbench.StageLayoutTest"
./gradlew :app:testDebugUnitTest --tests "cn.paperfly.workbench.CanvasBudgetTest.firstWindowCanAlwaysOpenWhenItsNativeBufferExceedsTheBudget"
./gradlew :wireless-adb:testDebugUnitTest --tests "io.github.muntashirakon.adb.Spake2Test"

# Builds / artifacts
./gradlew :app:assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease        # unsigned unless local.properties has release.* keys
./gradlew :app:bundleRelease
./gradlew :probe:assembleDebug        # standalone fixture APK
```

- `:app:lintDebug` may need network for lint dependencies; offline builds use `--offline`.
- No custom Gradle tasks, no detekt/ktlint/spotless, no `buildSrc`, no version catalog. `scripts/check-architecture.py` is a standalone pre-build gate and is documented as such in `README.md`.
- Debug-only access bypass: launching `MainActivity` with extra `qa_open_stage` (`StageLaunchHook.shouldOpenStage`) enters the workbench without activation.
- Kotlin incremental compilation can report phantom errors; `--rerun-tasks` clears them.

## Code Conventions & Common Patterns

**Hard rules enforced by `scripts/check-architecture.py` (run it before claiming success):**

1. `model/` may import only `java.*`, `kotlin.*`, `cn.paperfly.workbench.model.*`; `data/` additionally `org.json.*` and only `Context`/`SharedPreferences`/`AtomicFile`/`Handler`/`Looper` from Android.
2. `rikka.shizuku.*` only inside `activation/`.
3. Pure stage files (`PURE_STAGE_FILES` list in the script: `StageLayout`, `CardSession`, `StageSlots`, `PaneLayout`, `LayoutEngine`, `WindowLoadQueue`, `DockModel`, `MultitouchGesture`, …) must not import `android.*` or `androidx.*`.
4. `IWorkbenchService` imports only in `bridge/`, `live/`, `stage/host/`, `stage/`, and `MainActivity.kt`; never in `*View.kt`.
5. ViewModels must not import `android.view.*`, `androidx.compose.ui.*`, `androidx.compose.foundation.*`.
6. Exactly one Activity: `.MainActivity`, launcher, no `StageActivity.kt`.
7. `MainActivity`/`StageScreen` must not read the legacy `components` SharedPreferences key; the retained scene is detected via `StageScreen.isRetained()`, and `onHostStop` must not close on `TRIM_MEMORY_BACKGROUND`.
8. **800 lines per file** — the current maximum is `WorkbenchService.kt` at 784. Split by responsibility before exceeding.

**Shared state / MVVM pattern** (follow it for any new screen):

```kotlin
private val _uiState = MutableStateFlow(XxxUiState())
val uiState: StateFlow<XxxUiState> = _uiState.asStateFlow()
private val _effects = Channel<XxxEffect>(Channel.BUFFERED)   // seald interface
val effects = _effects.receiveAsFlow()                        // consumed in LaunchedEffect
```

Compose screens take a `XxxUiState` data class plus an `interface XxxActions`; callbacks are implemented by `MainActivity` (see `homeActions`).

**Concurrency:** coroutines exist only in `update/` (`viewModelScope` + `Dispatchers.IO`). Everywhere else: `Executors.newSingleThreadExecutor()` per owner (stage `worker`/`sampler`/`icons`, `WorkspacePersistence.storage`, each activation singleton) + `Handler(Looper.getMainLooper())`, with a **generation counter** (`loadGeneration`, `entryGeneration`, `generation`, `metadataGeneration`) to drop stale callbacks. Do not introduce `suspend`/`Flow` in stage/live code.

**Dependency injection:** manual. `by viewModels()` in the Activity, and `object Xxx { @Synchronized fun get(context) }` singletons (`WorkspacePersistence.get`, `WirelessActivation.get`, `RootActivation.get`, `ShizukuActivation.get`, `AppCatalog.get`, `ActivationDiagnostics.get`). No Hilt/Koin/Room/DataStore.

**Error handling:** never throw across AIDL — return `Bundle` with `"success"`/`"detail"`/`"userMessage"`. Repository methods are `@Throws(IOException::class)` and their **Chinese messages are UI copy** (e.g. `throw IOException("请输入组合名称")`). Async failures use `Consumer<String>` callbacks.

**Naming:** `*ViewModel`, `*State` (observable UI state), `*Host` (narrow view→orchestrator interface), `*Presentation`/`*Policy` (pure decision tables), `*Catalog` (metadata cache), `*Queue` (Android-free scheduler), `*Layer` (Compose overlay with `fun XxxLayer(screen: StageScreen)`). Types are `internal` unless another package needs them. `@JvmField`/`@JvmStatic` are Java-migration remnants — new code does not need them.

**Compose:** pure Compose for home/activation/update; `TextureView` for live frames; `FrameLayout` for scene/insets hosting (`AbstractComposeView.onMeasure` is final, so clamp heights with a wrapping FrameLayout). Overlays are composed once per scene in `StageSceneBuilder.buildScene()`.

**Languages:** code identifiers, comments and KDoc are English; user-facing strings and docs are Chinese. `home/ui/` and `ui/` use `stringResource(R.string.…)`; `stage/`, `home/AppPanel.kt` and `update/` still contain hard-coded Chinese literals — do not mass-convert, match the file you are editing.

## Important Files

| File | Role |
| --- | --- |
| `app/src/main/AndroidManifest.xml` | One Activity (`MainActivity`, `singleTask`, `configChanges` swallows rotation), QS tile, activation FGS, `BridgeProvider`, `WorkbenchShizukuProvider` |
| `MainActivity.kt` | Activity: system bars, all dialogs, `openStage`/`createStage`, back handling, door extras (`EXTRA_SHOW_HOME`, `EXTRA_OPEN_ACTIVATION`) |
| `navigation/AppNavigation.kt` | `AppScreen`, `AppNavigator`, `AppRoot`, update/activation routes |
| `stage/StageScreen.kt` | Scene view (655 lines, public `var` state regions); `attach/start/onHost*/detach`, `isRetained()`, `closeForLaunch()` |
| `stage/StageSceneBuilder.kt` | Scene assembly order and workspace load; mounts debug validations |
| `stage/StageWindowHostBridge.kt` | Only `AppWindowHost` implementation; converts view callbacks into stage decisions |
| `stage/CardSession.kt`, `stage/StageLayout.kt` | Pure card ownership/merge/split and geometry (`CardPose`, dock inset, side yaw) |
| `bridge/WorkbenchService.kt` | AIDL implementation; uid/session gates; `openLiveInstanceWithBuffer` |
| `bridge/BridgeState.kt` | Trusted Binder registry + listener set |
| `StandaloneServer.kt` | Helper `main` (uid 2000/0), provider delivery via reflection (`getContentProviderExternal`) |
| `live/LiveWindowEngine.kt` | Virtual displays, task launch/resume, touch/key injection, close |
| `data/WorkspaceRepository.kt`, `data/WorkspaceCodec.kt` | Serialized repository; versioned JSON + migrations (`SCHEMA_VERSION = 12`) |
| `ui/FlatTheme.kt`, `ui/FlatComponents.kt` | M3 Expressive tokens, `LocalFlatColors`, spring/reveal helpers |
| `scripts/check-architecture.py` | Executable architecture contract (8 rules + 800-line cap) |

## Runtime/Tooling Preferences

- Gradle **8.9** (wrapper pinned with sha256), AGP **8.7.3**, Kotlin **2.3.20** (K2 + `org.jetbrains.kotlin.plugin.compose`), Compose BOM `2026.03.01`, JDK/JVM target **17**.
- SDK levels: `:app` `compileSdk 36` / `minSdk 30` / `targetSdk 34`; `:wireless-adb` and `:probe` `compileSdk 34`. `gradle.properties` sets `android.suppressUnsupportedCompileSdk=36`. `README.md` still claims AGP 8.2.2 / Kotlin 2.0.21 / SDK 34 — **the Gradle files win**.
- Repos are locked to `google()` + `mavenCentral()` (`RepositoriesMode.FAIL_ON_PROJECT_REPOS`); the plugin portal is only in `pluginManagement`.
- `gradle.properties`: `-Xmx2048m -Dfile.encoding=UTF-8`, `android.useAndroidX=true`, `android.nonTransitiveRClass=true`.
- `local.properties` is gitignored: `sdk.dir` plus optional `release.storeFile`, `release.storePassword`, `release.keyAlias`, `release.keyPassword`. Release signing and R8 are off (`isMinifyEnabled = false`); unsigned release builds are normal.
- No native code, no NDK/CMake, no ABI filters, no flavors. 16 KB page alignment depends on the AGP/Gradle level — do not downgrade AGP.
- Debug/release source sets share nine class names (`*Validation`, `StageLaunchHook`); a change to one requires the stub in the other to stay in sync.

## Testing & QA

- **JUnit 4.13.2 only** — no Robolectric, no MockK/Mockito, no Turbine, no `kotlinx-coroutines-test`, no instrumentation tests, no Compose UI tests. Deps: `junit`, plus `org.json:json:20240303` for persistence/migration tests (`app/build.gradle.kts`). `:wireless-adb` enables `unitTests.isReturnDefaultValues = true`; `:app` does not, so Android framework calls throw "not mocked" — keep tested logic platform-free.
- Layout: tests live in `app/src/test/java/cn/paperfly/workbench/`, package mirrors the directory. Most pure-logic tests sit in the **root package**; only `activation/`, `data/`, `model/`, `stage/`, `update/` have subpackages. Naming: `SubjectTest`, methods are full English behavior sentences (`releasingAFailedWindowFreesBudgetForRetryAndLaterWindows`); no `should`, no underscores.
- No mocking framework: hand-written fakes inside the test class (`private class Disk : WorkspaceStorage`, `Fake : LiveWindowActivity.Backend`, `FakeAdbd` over a real loopback socket). The only shared fixture is `LegacyWorkspaceFixture` (downgrades new JSON to genuine old schemas for migration tests).
- To make new logic testable, put it in one of the `PURE_STAGE_FILES` (or add the new file to that list in `scripts/check-architecture.py`) and test it from JVM — that whitelist is the structural precondition for the no-mock style.
- Coverage: none (no JaCoCo/Kover, no thresholds). Do not add reporting without being asked.
- Device validation is not JUnit: debug builds mount `*Validation` self-checks in `StageSceneBuilder.buildScene()` / `StandaloneServer.attach`; they run when a one-shot file appears under `filesDir` (e.g. `offline-validation-pending`, `dock-validation-pending`, `split-validation-pending`) or `/data/local/tmp/paperfly-workbench-offline-restore.once`, and write results to `filesDir/offline-validation/result.json` etc. Release builds replace them with empty stubs, so device checks require the **debug** APK. See `docs/redmi-k80-ultra-touch-validation.md` for a completed run.
- Verification rule: after edits run `python3 scripts/check-architecture.py` plus the narrowest test task, then `:app:assembleDebug` once at the end. The architecture script scans only `app/src/main/**/*.kt` — it does not check tests, debug/release sources or Java; a passing gate is not proof those compile.

## Pitfalls Worth Remembering

- `StageScreen` is a 655-line god object with **public `var` fields** shared by 33 `stage/host/*.kt` files: grep the field name before changing its semantics. New stage logic belongs in a `stage/host/*.kt` extension, not in the class body.
- Three kinds of UI state coexist: `StateFlow` (ViewModels), `mutableStateOf` (Compose-observable `*State`), and plain `var` (not observable). Choosing the wrong one silently breaks recomposition.
- Any change to serialized fields requires bumping `WorkspaceCodec.SCHEMA_VERSION` and adding a migration plus a `LegacyWorkspaceFixture`-based test; `decode` throws on unknown versions instead of resetting data.
- `Bundle` key names (`"success"`, `"detail"`, `"userMessage"`, `"displayId"`, `"bufferEdge"`, `"reusedTask"`) are an implicit cross-process contract spanning `WorkbenchService`, `LiveWindowEngine`, `LoadLauncher`, `StageSurfaces`.
- Private-API reflection is deliberate and gated by activation (`StageEngine`, `LiveWindowEngine`, `StandaloneServer`, `PrivilegedServiceContext`); it cannot be unit-tested — protect it with pure policy classes instead.
- OEM/SDK branches concentrate in `LiveCanvasPolicy`, `WindowCanvasPolicy`, `LiveTaskCompat`, `LiveDisplay`, `TransitionScale`, `StagePresentation.parkBackgroundSurfaces`; add new vendor fixes there with a matching `*PolicyTest`.
- `MainActivity` swallows `orientation|screenSize|smallestScreenSize|screenLayout`, so rotation never recreates it; re-layout happens in `StageScreen.onHostConfigurationChanged()`.
- `MainActivity` intentionally overrides the deprecated `onBackPressed()` so the scene sees back first; `leave()` → `onStageLeave()` → `navigator.back()` is re-entrant and guarded by `ending`/`released`.
- `stage/host/ParallelMode.parallelEdgeAvailable()` returns `false`, so the parallel edge gesture path is unreachable; `LayoutEngine`, `StageSlots`, `HomeWorkspacePreview` and `SoftCloverShape` currently have no production callers (two are test-only). Do not revive them without a reason.
- `:probe` is a separate APK (`cn.paperfly.workbench.probe`) never linked into `:app`; `:wireless-adb` is an upstream Java snapshot — put business changes in `activation/`, not there.
