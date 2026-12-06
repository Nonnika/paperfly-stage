package cn.paperfly.workbench.home

import android.app.Activity
import android.app.Dialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.ui.FlatCard
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.flatSpringPress
import java.util.function.Consumer

/** Structured touch-gesture and hardware-keyboard shortcuts reference panel built with Jetpack Compose. */
internal object ShortcutsPanel {
    @JvmStatic
    fun show(activity: Activity, gesturesEnabled: Boolean, toggleGestures: Runnable, show: Consumer<Dialog>) {
        val dialog = WorkbenchDialog(activity, "手势与快捷键", "触控手势与外接键盘效率操作", 480)
        dialog.setComposeContent {
            ShortcutsComposeContent(
                initialGesturesEnabled = gesturesEnabled,
                onToggleGestures = { dialog.runAfterDismiss(toggleGestures) },
            )
        }
        dialog.action("完成", false) { dialog.dismiss() }
        show.accept(dialog)
    }

    @Composable
    private fun ShortcutsComposeContent(
        initialGesturesEnabled: Boolean,
        onToggleGestures: () -> Unit,
    ) {
        val c = FlatTheme.colors
        var enabled by remember(initialGesturesEnabled) { mutableStateOf(initialGesturesEnabled) }
        Column(modifier = Modifier.fillMaxWidth()) {
            FlatCard(
                cornerRadius = 16.dp,
                backgroundColor = c.surfaceSubtle,
                borderColor = c.border,
                modifier = Modifier
                    .fillMaxWidth()
                    .flatSpringPress(pressedScale = 0.98f, role = Role.Switch) {
                        enabled = !enabled
                        onToggleGestures()
                    },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.surface)
                            .border(1.dp, c.border, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        FlatIcon(
                            kind = WorkbenchIcon.Kind.SHORTCUT,
                            tint = c.accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "多指手势",
                            color = c.ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "五指聚合调出应用菜单、四指捏合回桌面（仅本次会话生效）",
                            color = c.inkMuted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = enabled,
                        onCheckedChange = {
                            enabled = it
                            onToggleGestures()
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = c.onAccent,
                            checkedTrackColor = c.accent,
                            uncheckedThumbColor = c.surface,
                            uncheckedTrackColor = c.borderStrong,
                            uncheckedBorderColor = c.borderStrong,
                        ),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            SectionTitle("触控手势")
            Spacer(Modifier.height(8.dp))
            FlatCard(
                cornerRadius = 16.dp,
                backgroundColor = c.surfaceSubtle,
                borderColor = c.border,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    GestureRow("五指聚合捏合", "调出应用程序菜单", true)
                    GestureRow("四指捏合", "返回系统桌面", true)
                    GestureRow("四指 / 五指横滑", "切换相邻应用窗口", true)
                    GestureRow("Dock 上滑 / 长按拖出", "拖拽分屏或替换指定格位", true)
                    GestureRow("双击分屏分隔条", "恢复 50% 等分比例", false)
                }
            }

            Spacer(Modifier.height(16.dp))
            SectionTitle("外接键盘快捷键")
            Spacer(Modifier.height(8.dp))
            FlatCard(
                cornerRadius = 16.dp,
                backgroundColor = c.surfaceSubtle,
                borderColor = c.border,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    ShortcutRow("切换到下一个窗口", listOf("Alt", "Tab"), true)
                    ShortcutRow("切换到上一个窗口", listOf("Alt", "Shift", "Tab"), true)
                    ShortcutRow("显示 / 隐藏 Dock 栏", listOf("Ctrl", "Alt", "D"), true)
                    ShortcutRow("添加应用到工作台", listOf("Ctrl", "Alt", "N"), false)
                }
            }
        }
    }

    @Composable
    private fun SectionTitle(label: String) {
        Text(
            text = label,
            color = FlatTheme.colors.inkMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 4.dp),
        )
    }

    @Composable
    private fun GestureRow(gesture: String, effect: String, divider: Boolean) {
        val c = FlatTheme.colors
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = gesture,
                    color = c.ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = effect,
                    color = c.inkMuted,
                    fontSize = 12.sp,
                )
            }
            if (divider) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(c.border),
                )
            }
        }
    }

    @Composable
    private fun ShortcutRow(action: String, caps: List<String>, divider: Boolean) {
        val c = FlatTheme.colors
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = action,
                    color = c.ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    caps.forEachIndexed { idx, cap ->
                        if (idx > 0) {
                            Text(text = "+", color = c.inkMuted, fontSize = 11.sp)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(c.surface)
                                .border(1.dp, c.border, RoundedCornerShape(7.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = cap,
                                color = c.accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
            if (divider) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(c.border),
                )
            }
        }
    }
}
