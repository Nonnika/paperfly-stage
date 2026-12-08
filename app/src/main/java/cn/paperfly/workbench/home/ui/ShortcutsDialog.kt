package cn.paperfly.workbench.home.ui

import android.app.Activity
import android.app.Dialog
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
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
import cn.paperfly.workbench.ui.ExpressiveMotion
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.flatSpringPress
import cn.paperfly.workbench.ui.groupedItemShape
import java.util.function.Consumer

/** Structured touch-gesture and hardware-keyboard shortcuts reference panel built with Jetpack Compose. */
internal object ShortcutsDialog {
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
        val toggleBg by animateColorAsState(
            targetValue = if (enabled) c.primaryContainer else c.surfaceContainerLow,
            animationSpec = ExpressiveMotion.fastEffects(),
            label = "shortcutsBg",
        )
        val toggleInk = if (enabled) c.onPrimaryContainer else c.ink

        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(toggleBg)
                    .flatSpringPress(pressedScale = 0.98f, role = Role.Switch) {
                        enabled = !enabled
                        onToggleGestures()
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (enabled) c.surfaceContainerLowest.copy(alpha = 0.72f) else c.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    FlatIcon(
                        kind = WorkbenchIcon.Kind.SHORTCUT,
                        tint = if (enabled) c.accent else c.inkMuted,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "多指手势",
                        color = toggleInk,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "五指聚合调出应用菜单、四指捏合回桌面（仅本次会话生效）",
                        color = if (enabled) toggleInk.copy(alpha = 0.8f) else c.inkMuted,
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
                        uncheckedThumbColor = c.borderStrong,
                        uncheckedTrackColor = c.surfaceContainerHighest,
                        uncheckedBorderColor = c.borderStrong,
                    ),
                )
            }

            Spacer(Modifier.height(16.dp))
            SectionTitle("触控手势")
            Spacer(Modifier.height(8.dp))
            val gestures = remember {
                listOf(
                    "五指聚合捏合" to "调出应用程序菜单",
                    "四指捏合" to "返回系统桌面",
                    "四指 / 五指横滑" to "切换相邻应用窗口",
                    "Dock 上滑 / 长按拖出" to "拖拽分屏或替换指定格位",
                    "双击分屏分隔条" to "恢复 50% 等分比例",
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                gestures.forEachIndexed { index, (gesture, effect) ->
                    GestureRow(gesture, effect, groupedItemShape(index, gestures.size))
                }
            }

            Spacer(Modifier.height(16.dp))
            SectionTitle("外接键盘快捷键")
            Spacer(Modifier.height(8.dp))
            val shortcuts = remember {
                listOf(
                    "切换到下一个窗口" to listOf("Alt", "Tab"),
                    "切换到上一个窗口" to listOf("Alt", "Shift", "Tab"),
                    "显示 / 隐藏 Dock 栏" to listOf("Ctrl", "Alt", "D"),
                    "添加应用到工作台" to listOf("Ctrl", "Alt", "N"),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                shortcuts.forEachIndexed { index, (action, caps) ->
                    ShortcutRow(action, caps, groupedItemShape(index, shortcuts.size))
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
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 6.dp),
        )
    }

    @Composable
    private fun GestureRow(gesture: String, effect: String, shape: RoundedCornerShape) {
        val c = FlatTheme.colors
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(c.surfaceContainerLow)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = gesture,
                color = c.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = effect,
                color = c.inkMuted,
                fontSize = 12.sp,
            )
        }
    }

    @Composable
    private fun ShortcutRow(action: String, caps: List<String>, shape: RoundedCornerShape) {
        val c = FlatTheme.colors
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(c.surfaceContainerLow)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = action,
                color = c.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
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
                            .clip(CircleShape)
                            .background(c.secondaryContainer)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = cap,
                            color = c.onSecondaryContainer,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}
