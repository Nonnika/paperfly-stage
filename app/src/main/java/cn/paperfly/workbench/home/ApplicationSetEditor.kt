package cn.paperfly.workbench.home

import android.app.Activity
import android.app.Dialog
import android.content.ComponentName
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import cn.paperfly.workbench.data.WorkspacePersistence
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import cn.paperfly.workbench.model.WorkspaceStyle
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchUi
import java.util.function.Consumer
import kotlin.math.abs

/** Select an application set without starting apps or changing the current workbench. */
internal class ApplicationSetEditor(
    private val activity: Activity,
    style: WorkspaceStyle,
    private val show: Consumer<Dialog>,
    private val saved: Runnable,
) {
    private val selection = WorkspaceDraft(
        WorkspaceDefinition(WorkspaceDefinition.CURRENT_ID, "新应用组合", emptyList(), style),
    )
    private val ids = HashMap<String, Int>()
    private var nextId = 0

    fun display() {
        val panel = AppPanel(
            activity,
            object : AppPanel.Host {
                override fun selected(): List<AppPanel.Item> {
                    val result = ArrayList<AppPanel.Item>()
                    val apps = selection.components()
                    val packages = activity.packageManager
                    for (i in apps.indices) {
                        val component = apps[i]
                        val entry = AppLaunchEntries.find(packages, ComponentName.unflattenFromString(component))
                        val label = if (entry == null) component else AppLaunchEntries.label(packages, entry)
                        val id = ids.getOrPut(component) { nextId++ }
                        result.add(AppPanel.Item(id, component, label, i == 0, true, false, i, apps.size))
                    }
                    return result
                }

                override fun add(component: String) {
                    selection.add(component)
                }

                override fun remove(id: Int) {
                    component(id)?.let { selection.remove(it) }
                }

                override fun select(id: Int) {
                    val component = component(id) ?: return
                    val apps = selection.components().toMutableList()
                    val index = apps.indexOf(component)
                    if (index > 0) {
                        java.util.Collections.swap(apps, 0, index)
                        selection.orderVisible(apps)
                    }
                }

                override fun move(id: Int, delta: Int) {
                    val component = component(id) ?: return
                    val apps = selection.components().toMutableList()
                    val from = apps.indexOf(component)
                    val to = from + delta
                    if (abs(delta) == 1 && from >= 0 && to >= 0 && to < apps.size) {
                        java.util.Collections.swap(apps, from, to)
                        selection.orderVisible(apps)
                    }
                }
            },
            Runnable { name() },
        )
        show.accept(panel)
    }

    private fun component(id: Int): String? = ids.entries.firstOrNull { it.value == id }?.key

    private fun name() {
        if (activity.isFinishing || activity.isDestroyed) return
        val dialog = WorkbenchDialog(
            activity, "保存应用组合",
            "共 " + selection.components().size + " 个应用，下次点击组合即可全部打开", 400,
        )
        val input: EditText = WorkbenchUi.input(dialog.context, "例如：办公、阅读、学习")
        input.contentDescription = "应用组合名称"
        dialog.body.addView(input)
        dialog.action("取消", false) { dialog.dismiss() }
        val save: Button = dialog.action("保存", true) {}
        show.accept(dialog)
        save.setOnClickListener {
            val name = input.text.toString().trim()
            if (name.isEmpty()) {
                input.error = "请输入组合名称"
                return@setOnClickListener
            }
            save.isEnabled = false
            WorkspacePersistence.get(activity).saveAs(
                selection.snapshot(), name,
                { _ ->
                    if (activity.isFinishing || activity.isDestroyed) return@saveAs
                    dialog.dismiss()
                    Toast.makeText(activity, "已保存，点击组合即可打开全部应用", Toast.LENGTH_SHORT).show()
                    saved.run()
                },
                { message ->
                    if (activity.isFinishing || activity.isDestroyed) return@saveAs
                    save.isEnabled = true
                    input.error = message
                },
            )
        }
    }
}
