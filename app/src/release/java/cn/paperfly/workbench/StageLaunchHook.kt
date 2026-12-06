package cn.paperfly.workbench

import android.content.Intent

/** Release builds have no direct entry into the workbench; activation is always required. */
internal object StageLaunchHook {
    @JvmStatic
    fun shouldOpenStage(intent: Intent): Boolean = false
}
