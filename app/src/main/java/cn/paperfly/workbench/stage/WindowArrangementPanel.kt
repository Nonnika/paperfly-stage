package cn.paperfly.workbench.stage

import android.app.Activity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.ui.FlatCard
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.flatReveal
import cn.paperfly.workbench.ui.flatSpringPress
import kotlin.math.roundToInt

/** Layout controls rendered in Jetpack Compose, independent of session ownership and live displays. */
internal object WindowArrangementPanel {
    interface Actions {
        fun split()
        fun freeform()
        fun tile()
        fun cascade()
    }

    @JvmStatic
    fun create(activity: Activity, freeform: Boolean, actions: Actions): WorkbenchDialog {
        val dialog = WorkbenchDialog(activity, "布局方式", "选择当前多应用卡片的排列方式", 480)
        dialog.setComposeContent {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ModeCard(
                        label = "分屏",
                        description = "并排平铺，可拖动分隔条调整比例",
                        freeform = false,
                        selected = !freeform,
                        delayMs = 0,
                        onSelect = { dialog.runAfterDismiss { actions.freeform() } },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    ModeCard(
                        label = "自由",
                        description = "自由移动、缩放，也可整理或层叠",
                        freeform = true,
                        selected = freeform,
                        delayMs = 40,
                        onSelect = { dialog.runAfterDismiss { actions.freeform() } },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = if (freeform) "自由模式" else "分屏模式",
                    color = FlatTheme.colors.inkMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                )
                if (freeform) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ArrangementActionRow(
                            icon = WorkbenchIcon.Kind.APPS,
                            title = "整理为网格",
                            detail = "按行列整齐排列当前组应用",
                            showArrow = false,
                            onClick = { dialog.runAfterDismiss { actions.tile() } },
                        )
                        ArrangementActionRow(
                            icon = WorkbenchIcon.Kind.COLLECTION,
                            title = "层叠排列",
                            detail = "错开叠放当前组应用，便于切换",
                            showArrow = false,
                            onClick = { dialog.runAfterDismiss { actions.cascade() } },
                        )
                    }
                } else {
                    ArrangementActionRow(
                        icon = WorkbenchIcon.Kind.SPLIT,
                        title = "分屏比例与方向",
                        detail = "调整占比，选择自动、左右或上下排列",
                        showArrow = true,
                        onClick = { dialog.runAfterDismiss { actions.split() } },
                    )
                }
            }
        }
        return dialog
    }

    @Composable
    private fun ModeCard(
        label: String,
        description: String,
        freeform: Boolean,
        selected: Boolean,
        delayMs: Int,
        onSelect: () -> Unit,
        modifier: Modifier = Modifier,
    ) {
        val c = FlatTheme.colors
        val preview = remember(freeform) { WindowArrangementPreview(freeform) }
        val desc = "$label，${if (selected) "当前模式" else "点按切换"}。 $description"
        Column(
            modifier = modifier
                .flatReveal(delayMillis = delayMs, offsetYDp = 8f)
                .clip(RoundedCornerShape(18.dp))
                .background(if (selected) c.accentSoft else c.surfaceSubtle)
                .border(1.dp, if (selected) c.accent else c.border, RoundedCornerShape(18.dp))
                .semantics { contentDescription = desc }
                .flatSpringPress(pressedScale = 0.95f, enabled = !selected, role = Role.Button, onClick = onSelect)
                .padding(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    color = c.ink,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) c.accent else c.surface)
                        .border(1.dp, if (selected) c.accent else c.border, RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = if (selected) "当前" else "切换",
                        color = if (selected) c.onAccent else c.inkMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
            ) {
                drawIntoCanvas { canvas ->
                    preview.setBounds(0, 0, size.width.roundToInt(), size.height.roundToInt())
                    preview.draw(canvas.nativeCanvas)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = description,
                color = c.inkMuted,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 3,
            )
        }
    }

    @Composable
    private fun ArrangementActionRow(
        icon: WorkbenchIcon.Kind,
        title: String,
        detail: String,
        showArrow: Boolean,
        onClick: () -> Unit,
    ) {
        val c = FlatTheme.colors
        FlatCard(
            cornerRadius = 14.dp,
            backgroundColor = c.surfaceSubtle,
            borderColor = c.border,
            modifier = Modifier
                .fillMaxWidth()
                .flatSpringPress(pressedScale = 0.98f, role = Role.Button, onClick = onClick),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.surface)
                        .border(1.dp, c.border, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    FlatIcon(kind = icon, tint = c.accent, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = title, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(2.dp))
                    Text(text = detail, color = c.inkMuted, fontSize = 12.sp)
                }
                if (showArrow) {
                    Spacer(Modifier.width(8.dp))
                    FlatIcon(kind = WorkbenchIcon.Kind.NEXT, tint = c.inkMuted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
