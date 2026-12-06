package cn.paperfly.workbench.stage.host

import android.content.pm.ActivityInfo
import android.graphics.drawable.Drawable
import cn.paperfly.workbench.model.WindowArrangements
import cn.paperfly.workbench.model.WindowPlacement
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.WindowArrangementPanel
import cn.paperfly.workbench.stage.host.cardMembers
import cn.paperfly.workbench.stage.host.editGroup
import cn.paperfly.workbench.stage.host.groupChanged
import cn.paperfly.workbench.stage.host.primary
import cn.paperfly.workbench.stage.host.showWorkbenchDialog
import cn.paperfly.workbench.stage.host.syncParallelEdgeGesture
import cn.paperfly.workbench.stage.host.syncRailActivity
import cn.paperfly.workbench.stage.host.updateDockHold

internal fun StageScreen.recoverAfterDialog() {
    updateDockHold()
    syncParallelEdgeGesture()
    focusCurrent()
    syncRailActivity()
}

internal fun StageScreen.toggleFreeform() {
    val w = primary() ?: return
    val card = slots.card(w.id) ?: return
    if (card.apps.size < 2) return
    slots.freeform(w.id, !card.effectiveFreeform())
    groupChanged()
}

internal fun StageScreen.arrangementPanel() {
    val current = primary() ?: return
    val card = slots.card(current.id) ?: return
    if (card.apps.size < 2) return
    showWorkbenchDialog(
        WindowArrangementPanel.create(host, card.effectiveFreeform(), object : WindowArrangementPanel.Actions {
            override fun split() = editGroup()
            override fun freeform() = toggleFreeform()
            override fun tile() = arrangeGroup(false)
            override fun cascade() = arrangeGroup(true)
        }),
    )
}

internal fun StageScreen.arrangeGroup(cascade: Boolean) {
    val current = primary() ?: return
    val members = cardMembers(current)
    if (members.size < 2) return
    if (members.size > 36 && !cascade) {
        notice("请先将此组拆分后平铺")
        return
    }
    slots.freeform(current.id, true)
    for (i in members.indices) {
        slots.place(
            members[i].id,
            if (cascade) {
                WindowPlacement.initial(i, members.size)
            } else {
                cn.paperfly.workbench.model.WindowArrangements.tile(
                    i, members.size, scene.width > scene.height,
                )
            },
        )
    }
    groupChanged()
}

internal fun StageScreen.loadAppIcon(info: ActivityInfo): Drawable? = try {
    info.loadIcon(host.packageManager)
} catch (unavailable: RuntimeException) {
    null
}
