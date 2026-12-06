package cn.paperfly.workbench.stage.host

import cn.paperfly.workbench.home.AppPanel
import cn.paperfly.workbench.stage.ParallelSession
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.cardName
import cn.paperfly.workbench.stage.host.changed
import cn.paperfly.workbench.stage.host.dismissDockInteraction
import cn.paperfly.workbench.stage.host.focusPicker
import cn.paperfly.workbench.stage.host.inputTarget
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.recentAppsForPicker
import cn.paperfly.workbench.stage.host.setParallelControlsVisible
import cn.paperfly.workbench.stage.host.syncParallelEdgeGesture
import cn.paperfly.workbench.stage.host.updateDockHold

internal fun StageScreen.pickApp() = pickApp(null)

internal fun StageScreen.pickApp(targetCardId: String?) {
    if (ending) return
    if (appPanel?.isShowing == true) return
    dismissDockInteraction()
    setParallelControlsVisible(false)
    parallelSelection = null
    val panel = AppPanel(host, object : AppPanel.Host {
        override fun selected(): List<AppPanel.Item> {
            val result = ArrayList<AppPanel.Item>()
            for (i in 0 until slots.size()) {
                for (w in windows) {
                    if (slots.slotOf(w.id) != i) continue
                    val card = slots.card(w.id)
                    result.add(
                        AppPanel.Item(
                            w.id, w.component,
                            w.name + if ((card?.apps?.size ?: 0) > 1) " · 组合" else "",
                            if (parallelMode()) w === inputTarget() else i == 0,
                            w.ready, w.failed, i, slots.size(),
                        ),
                    )
                }
            }
            return result
        }

        override fun add(component: String) = addApp(component, targetCardId)

        override fun remove(id: Int) {
            byId(id)?.let { this@pickApp.remove(it) }
        }

        override fun move(id: Int, delta: Int) {
            if (slots.moveSide(id, delta)) {
                arrange(true)
                changed()
            }
        }

        override fun select(id: Int) {
            byId(id)?.let { selectFromPicker(it, targetCardId) }
        }
    }).forWorkbench { recentAppsForPicker() }
    if (targetCardId != null) {
        for (w in windows) {
            if (slots.card(w.id)?.id == targetCardId) {
                panel.replacing(cardName(w))
                break
            }
        }
    } else if (parallelMode() && parallelTiles.size() == ParallelSession.MAX_VISIBLE) {
        panel.replacingAny()
    }
    appPanel = panel
    activeDialog = panel
    syncParallelEdgeGesture()
    panel.setOnDismissListener {
        if (activeDialog === panel) activeDialog = null
        if (appPanel === panel) appPanel = null
        recoverAfterDialog()
    }
    panel.show()
    backGesture.watchDialog(panel)
    focusPicker()
    updateDockHold()
}
