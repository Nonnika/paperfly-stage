package cn.paperfly.workbench.stage.host

import android.content.ComponentName
import android.os.Bundle
import android.view.Gravity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.StageScreen.Companion.active
import cn.paperfly.workbench.live.MemorySampler
import cn.paperfly.workbench.live.MemorySamplingPolicy
import cn.paperfly.workbench.stage.StageMenu
import cn.paperfly.workbench.stage.StageMenuPresentation
import cn.paperfly.workbench.stage.host.changed
import cn.paperfly.workbench.stage.host.showWorkbenchDialog
import cn.paperfly.workbench.ui.Divider
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchUi

internal fun StageScreen.memoryPolicy(): MemorySamplingPolicy {
    val summary = stageMenuDialog?.isShowing == true
    val detail = memoryDialog?.isShowing == true
    memorySampling.update(summary, detail, stopped, ending)
    return memorySampling
}

internal fun StageScreen.scheduleMemory(trigger: MemorySamplingPolicy.Trigger, changed: Boolean) {
    main.removeCallbacks(memoryTick)
    val delay = memoryPolicy().delay(trigger, changed)
    if (delay >= 0) main.postDelayed(memoryTick, delay)
}

internal fun StageScreen.sampleMemory() {
    if (!memoryPolicy().active() || sampling) return
    val remote = service ?: return
    if (loads.busy()) {
        scheduleMemory(MemorySamplingPolicy.Trigger.LOAD_BUSY, false)
        return
    }
    sampling = true
    val generation = memoryGeneration
    sampler.execute {
        var result = Bundle()
        try {
            result = remote.liveMemory(session) ?: Bundle()
        } catch (error: Exception) {
            result = Bundle()
        }
        val received = result
        main.post {
            sampling = false
            memoryReport = received
            renderMemory()
            scheduleMemory(MemorySamplingPolicy.Trigger.COMPLETE, generation != memoryGeneration)
        }
    }
}

internal fun StageScreen.memoryUsage(): Bundle? = memoryReport?.getBundle("usage")

internal fun StageScreen.memoryTotal(): Long {
    val values = memoryUsage() ?: return -1
    var sum = 0L
    var any = false
    val keys = ArrayList<String>()
    keys.add(MemorySampler.HOST)
    keys.add(MemorySampler.HELPER)
    for (w in windows) ComponentName.unflattenFromString(w.component)?.let { keys.add(it.packageName) }
    for (key in keys) {
        val value = values.getLong(key, -1)
        if (value >= 0) {
            sum += value
            any = true
        }
    }
    return if (any) sum else -1
}

internal fun StageScreen.memoryComplete(): Boolean {
    val values = memoryUsage() ?: return false
    if (values.getLong(MemorySampler.HOST, -1) < 0 ||
        values.getLong(MemorySampler.HELPER, -1) < 0
    ) {
        return false
    }
    for (w in windows) {
        val pkg = ComponentName.unflattenFromString(w.component)?.packageName ?: continue
        if (values.getLong(pkg, -1) < 0) return false
    }
    return memoryReport?.getBoolean("complete") == true
}

internal fun StageScreen.renderMemory() {
    if (!memoryPolicy().active()) return
    val total = memoryTotal()
    val menu = stageMenuDialog
    if (menu is WorkbenchDialog && menu.isShowing) {
        StageMenu.updateMemorySummary(
            menu, StageMenuPresentation.memorySummary(total, memoryReport != null),
        )
    }
    val rows = memoryRows
    if (rows != null) {
        rows.removeAllViews()
        addMemoryRow("工作台与已加入应用", if (total < 0) "暂不可用" else "约 " + StageMenuPresentation.memorySize(total))
        memoryReport?.let {
            addMemoryRow(
                "系统可用 / 总内存",
                StageMenuPresentation.memorySize(it.getLong("availableKb", -1)) + " / " +
                    StageMenuPresentation.memorySize(it.getLong("deviceKb", -1)),
            )
        }
        val usage = memoryUsage()
        addMemoryRow(
            "开放工作台",
            if (usage == null) "暂不可用" else StageMenuPresentation.memorySize(usage.getLong(MemorySampler.HOST, -1)),
        )
        addMemoryRow(
            "内置服务",
            if (usage == null) "暂不可用" else StageMenuPresentation.memorySize(usage.getLong(MemorySampler.HELPER, -1)),
        )
        for (i in 0 until slots.size()) {
            for (w in windows) {
                if (slots.slotOf(w.id) != i) continue
                val pkg = ComponentName.unflattenFromString(w.component)?.packageName
                addMemoryRow(
                    w.name + if (i == 0) " · 主窗" else "",
                    if (usage == null || pkg == null) "暂不可用"
                    else StageMenuPresentation.memorySize(usage.getLong(pkg, -1)),
                )
            }
        }
    }
    memoryReport?.let { report ->
        val json = org.json.JSONObject()
        try {
            json.put("totalKb", total).put("complete", memoryComplete())
                .put("durationMs", report.getLong("durationMs"))
                .put("cached", report.getBoolean("cached"))
            memoryUsage()?.let { usage ->
                for (key in usage.keySet()) json.put(key, usage.getLong(key))
            }
        } catch (ignored: Exception) {
        }
        host.getSharedPreferences("workspace", android.content.Context.MODE_PRIVATE).edit()
            .putString("memory_report", json.toString()).apply()
    }
}

internal fun StageScreen.addMemoryRow(name: String, value: String) {
    if (memoryRows == null) return
    memoryRowsState = memoryRowsState + (name to value)
}

internal fun StageScreen.showMemory() {
    if (ending) return
    val dialog = WorkbenchDialog(host, "内存占用", "后台采样 · 约每 15 秒更新", 480)
    memoryRows = WorkbenchUi.column(dialog.context)
    memoryRowsState = emptyList()
    dialog.setComposeContent {
        MemoryRows(rows = memoryRowsState)
        Divider()
        Text(
            text = "按进程估计占用，包含应用原有内存。共享内存按比例计入（PSS），不等于加入工作台后新增的开销。" +
                "系统可能缓存读数；部分图形和系统进程开销未包含。",
            color = FlatTheme.colors.inkMuted,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
    dialog.action("完成", false) { dialog.dismiss() }
    memoryDialog = dialog
    showWorkbenchDialog(dialog)
    renderMemory()
    scheduleMemory(MemorySamplingPolicy.Trigger.OPEN, false)
}

/** Rows of the memory dialog, rendered from [StageScreen.memoryRowsState]. */
@Composable
private fun MemoryRows(rows: List<Pair<String, String>>) {
    val colors = FlatTheme.colors
    Column {
        rows.forEach { (name, value) ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = name,
                    color = colors.ink,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Text(text = value, color = colors.accent, fontSize = 14.sp)
            }
        }
    }
}
