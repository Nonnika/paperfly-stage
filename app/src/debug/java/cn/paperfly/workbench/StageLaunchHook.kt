package cn.paperfly.workbench

import android.content.Intent

/**
 * Debug-only entry into the workbench scene.
 *
 * The workbench needs a live helper connection, so a plain emulator cannot reach it through the
 * normal home flow. This hook lets a QA build jump straight into the scene and verify that the
 * single-Activity wiring mounts, lays out and tears down the scene correctly.
 */
internal object StageLaunchHook {
    private const val EXTRA_OPEN_STAGE = "qa_open_stage"

    @JvmStatic
    fun shouldOpenStage(intent: Intent): Boolean = intent.getBooleanExtra(EXTRA_OPEN_STAGE, false)
}
