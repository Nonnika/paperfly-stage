package cn.paperfly.workbench.live

import android.content.ComponentName
import android.os.Bundle
import android.os.Build
import android.util.Log

/**
 * Presents, parks and reclaims the virtual displays when the workbench enters or leaves the
 * foreground.
 *
 * [LiveWindowEngine] keeps opening, resizing and closing windows; this collaborator owns only the
 * present/park/reclaim state machine, because that is the part with all the OEM-specific edge cases
 * (task reclaim, task tokens, focusability). Splitting it keeps both files readable.
 */
internal class DisplayPresentation(
    private val engine: LiveWindowEngine,
    /** Snapshot of live tasks, taken before a park so a restore can recognise its own engine.windows. */
    private val snapshotTasks: (Boolean) -> List<LiveTaskCompat.Root>,
) {
    @Volatile
    private var stagePresented: Boolean = true

    fun isPresented(): Boolean = stagePresented
    fun parkedTasks(presented: Boolean): List<LiveTaskCompat.Root> {
        if (!presented && engine.windows.isNotEmpty()) {
            try {
                return LiveTaskCompat.connect().roots()
            } catch (error: ReflectiveOperationException) {
                Log.w("WorkbenchLive", "Unable to read tasks before parking display surfaces", error)
            } catch (error: RuntimeException) {
                Log.w("WorkbenchLive", "Unable to read tasks before parking display surfaces", error)
            } catch (error: LinkageError) {
                Log.w("WorkbenchLive", "Unable to read tasks before parking display surfaces", error)
            }
        }
        return emptyList()
    }

    @Throws(Exception::class)
    fun resumePresentation(window: LiveWindowEngine.Window, deferWhenHostHidden: Boolean): LiveWindowEngine.ReclaimOutcome {
        if (!window.surfaceAttached) {
            // If the host recreated its TextureView, rebind() will supply the new queue
            // and finish any task recovery while keeping this display.
            if (!window.surface.isValid) return LiveWindowEngine.ReclaimOutcome.PRESENT
            window.display.surface = window.surface
            window.surfaceAttached = true
        }
        if (!window.restorePending) return LiveWindowEngine.ReclaimOutcome.PRESENT

        val tasks = LiveTaskCompat.connect()
        val outcome = reclaimWindowTask(window, tasks, engine.isHostVisible(tasks))
        if (outcome == LiveWindowEngine.ReclaimOutcome.HOST_NOT_VISIBLE && deferWhenHostHidden) return outcome
        if (outcome != LiveWindowEngine.ReclaimOutcome.PRESENT && outcome != LiveWindowEngine.ReclaimOutcome.RECLAIMED) {
            throw IllegalStateException("无法核实当前应用任务")
        }
        window.restorePending = false
        return outcome
    }

    @Throws(Exception::class)
    fun reclaimWindowTask(window: LiveWindowEngine.Window, tasks: LiveTaskCompat, hostVisible: Boolean): LiveWindowEngine.ReclaimOutcome {
        val id = window.displayId()
        val destination = tasks.rootsOnDisplay(id)
        var root = LiveWindowEngine.ownedRoot(window, destination)
        if (root != null) {
            LiveWindowEngine.rememberTask(window, root)
            return LiveWindowEngine.ReclaimOutcome.PRESENT
        }
        if (destination.isEmpty()) {
            if (!hostVisible) return LiveWindowEngine.ReclaimOutcome.HOST_NOT_VISIBLE
            val component = ComponentName.unflattenFromString(window.component)
            if (component != null && engine.recentTasks.restoreMovedTask(
                    component, window.taskId, window.taskToken, id, window.area, !window.active,
                )
            ) {
                root = LiveWindowEngine.ownedRoot(window, tasks.rootsOnDisplay(id))
                if (root != null) {
                    LiveWindowEngine.rememberTask(window, root)
                    // The Stage requests focus after the restore reply. Waking the
                    // display here can black out the game during Surface reattachment.
                    if (window.active && LiveFocusPolicy.restoreTaskFocusability(
                            Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT,
                        )
                    ) {
                        engine.recentTasks.restoreFocusability(root.token!!)
                    }
                    Log.i("WorkbenchLive", "STAGE_RECLAIM display=$id task=${root.id}")
                    return LiveWindowEngine.ReclaimOutcome.RECLAIMED
                }
            }
        }
        return LiveWindowEngine.ReclaimOutcome.MISSING
    }

    fun changeActive(displayIds: IntArray?, active: Boolean, wake: Boolean): Bundle {
        val changed = try {
            LiveWindowActivity.setActive(
                ArrayList(engine.windows.values), displayIds?.clone(), active, LiveTaskVisibility(),
            )
        } catch (error: Exception) {
            var cause: Throwable = error
            while (cause.cause != null) cause = cause.cause!!
            LiveWindowActivity.Result(false, "窗口状态事务不可用：$cause")
        } catch (error: LinkageError) {
            var cause: Throwable = error
            while (cause.cause != null) cause = cause.cause!!
            LiveWindowActivity.Result(false, "窗口状态事务不可用：$cause")
        }
        val result = Bundle()
        result.putBoolean("success", changed.success)
        result.putString("detail", changed.detail)
        if (changed.success && active && wake) {
            displayIds?.let { ids -> for (id in ids) engine.focusDisplay(id) }
        }
        Log.i("WorkbenchLive", "SET_ACTIVE active=$active success=${changed.success} ${changed.detail}")
        return result
    }


    @Synchronized
    fun setStagePresented(presented: Boolean): Bundle {
        stagePresented = presented
        engine.focusedDisplay = -1
        val roots = snapshotTasks(presented)
        val failed = ArrayList<Int>()
        var hostPending = false
        for (window in engine.windows.values) {
            val id = window.displayId()
            try {
                if (presented) {
                    if (resumePresentation(window, true) == LiveWindowEngine.ReclaimOutcome.HOST_NOT_VISIBLE) hostPending = true
                } else if (window.surfaceAttached) {
                    val root = LiveWindowEngine.ownedRoot(window, roots)
                    if (root != null) LiveWindowEngine.rememberTask(window, root)
                    window.restorePending = true
                    // DisplayManager no longer asks SurfaceFlinger to dequeue from the
                    // app-owned queue, which may stop answering while the host is frozen.
                    window.display.surface = null
                    window.surfaceAttached = false
                }
            } catch (error: Exception) {
                failed.add(id)
                Log.w("WorkbenchLive", "Stage presentation failed display=$id presented=$presented", error)
            } catch (error: LinkageError) {
                failed.add(id)
                Log.w("WorkbenchLive", "Stage presentation failed display=$id presented=$presented", error)
            }
        }
        val result = Bundle()
        result.putBoolean("success", failed.isEmpty() && !hostPending)
        result.putBoolean("hostPending", hostPending)
        result.putIntArray("failedDisplays", LiveWindowEngine.toIntArray(failed))
        if (failed.isNotEmpty()) {
            result.putString("detail", if (presented) "部分应用窗口暂时无法接续" else "部分应用窗口暂离失败")
        }
        Log.i(
            "WorkbenchLive",
            "STAGE_PRESENTED presented=$presented windows=${engine.windows.size} failures=$failed hostPending=$hostPending",
        )
        return result
    }

    @Synchronized
    fun reconcileStage(snapshotOnly: Boolean): Bundle {
        val result = Bundle()
        if (snapshotOnly) {
            val roots = snapshotTasks(false)
            for (window in engine.windows.values) {
                val root = LiveWindowEngine.ownedRoot(window, roots)
                if (root != null) LiveWindowEngine.rememberTask(window, root)
            }
            result.putBoolean("success", true)
            result.putIntArray("reclaimedDisplays", IntArray(0))
            result.putIntArray("failedDisplays", IntArray(0))
            return result
        }
        val reclaimed = ArrayList<Int>()
        val failed = ArrayList<Int>()
        var hostPending = false
        if (stagePresented && engine.windows.isNotEmpty()) {
            try {
                val tasks = LiveTaskCompat.connect()
                val hostVisible = engine.isHostVisible(tasks)
                for (window in engine.windows.values) {
                    val id = window.displayId()
                    try {
                        when (reclaimWindowTask(window, tasks, hostVisible)) {
                            LiveWindowEngine.ReclaimOutcome.PRESENT -> window.restorePending = false
                            LiveWindowEngine.ReclaimOutcome.RECLAIMED -> {
                                window.restorePending = false
                                reclaimed.add(id)
                            }
                            LiveWindowEngine.ReclaimOutcome.HOST_NOT_VISIBLE -> hostPending = true
                            LiveWindowEngine.ReclaimOutcome.MISSING -> {
                                window.restorePending = true
                                failed.add(id)
                            }
                        }
                    } catch (error: Exception) {
                        window.restorePending = true
                        failed.add(id)
                        Log.w("WorkbenchLive", "Stage task reconcile failed display=$id", error)
                    } catch (error: LinkageError) {
                        window.restorePending = true
                        failed.add(id)
                        Log.w("WorkbenchLive", "Stage task reconcile failed display=$id", error)
                    }
                }
            } catch (error: Exception) {
                for (window in engine.windows.values) {
                    window.restorePending = true
                    failed.add(window.displayId())
                }
                Log.w("WorkbenchLive", "Stage task reconcile failed", error)
            } catch (error: LinkageError) {
                for (window in engine.windows.values) {
                    window.restorePending = true
                    failed.add(window.displayId())
                }
                Log.w("WorkbenchLive", "Stage task reconcile failed", error)
            }
        }
        if (reclaimed.isNotEmpty() || failed.isNotEmpty()) engine.focusedDisplay = -1
        result.putBoolean("success", failed.isEmpty() && !hostPending)
        result.putBoolean("hostPending", hostPending)
        result.putIntArray("reclaimedDisplays", LiveWindowEngine.toIntArray(reclaimed))
        result.putIntArray("failedDisplays", LiveWindowEngine.toIntArray(failed))
        if (failed.isNotEmpty()) result.putString("detail", "部分应用窗口暂时无法接续")
        if (reclaimed.isNotEmpty() || failed.isNotEmpty() || hostPending) {
            Log.i(
                "WorkbenchLive",
                "STAGE_RECONCILE windows=${engine.windows.size} reclaimed=$reclaimed failures=$failed hostPending=$hostPending",
            )
        }
        return result
    }

}
