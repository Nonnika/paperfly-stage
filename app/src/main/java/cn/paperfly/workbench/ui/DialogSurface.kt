package cn.paperfly.workbench.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The visual frame of every workbench dialog: heading, scrolling body and footer.
 *
 * Extracted so each dialog only describes its content, and so the same frame is guaranteed in the
 * stage window, the home screen and an IME window.
 */
@Composable
internal fun DialogSurface(
    title: String,
    subtitle: String?,
    elevated: Boolean,
    onClose: () -> Unit,
    footer: List<DialogAction>,
    onFooter: (DialogAction) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = FlatTheme.colors
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (elevated) {
                    Modifier.shadow(26.dp, shape, ambientColor = Color(0x80000000), spotColor = Color(0x40000000))
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .background(colors.surface)
            .padding(16.dp),
    ) {
        DialogHeading(title = title, subtitle = subtitle, onClose = onClose)
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            content()
        }
        if (footer.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                footer.forEach { item ->
                    if (item.primary) {
                        FlatPrimaryButton(
                            text = item.label,
                            onClick = { onFooter(item) },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        FlatSecondaryButton(
                            text = item.label,
                            onClick = { onFooter(item) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogHeading(title: String, subtitle: String?, onClose: () -> Unit) {
    val colors = FlatTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = colors.ink,
                fontSize = 22.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    color = colors.inkMuted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(40.dp)
                .semantics { contentDescription = "关闭$title" }
                .flatSpringPress(pressedScale = 0.9f, role = androidx.compose.ui.semantics.Role.Button, onClick = onClose)
                .clip(RoundedCornerShape(22.dp))
                .background(colors.surfaceSubtle),
            contentAlignment = Alignment.Center,
        ) {
            FlatIcon(WorkbenchIcon.Kind.CLOSE, tint = colors.ink, modifier = Modifier.size(18.dp))
        }
    }
}

/** One tappable line: icon, label, optional detail, optional chevron. */
@Composable
internal fun DialogRow(
    icon: WorkbenchIcon.Kind,
    label: String,
    detail: String?,
    danger: Boolean,
    onClick: () -> Unit,
) {
    val colors = FlatTheme.colors
    val tint = if (danger) colors.danger else colors.accent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .flatSpringPress(pressedScale = 0.985f, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceSubtle),
            contentAlignment = Alignment.Center,
        ) {
            FlatIcon(icon, tint = tint, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = if (danger) colors.danger else colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!detail.isNullOrEmpty()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = detail,
                    color = colors.inkMuted,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        FlatIcon(WorkbenchIcon.Kind.NEXT, tint = colors.inkMuted, modifier = Modifier.size(16.dp))
    }
}

/** A line with a switch instead of a chevron. */
@Composable
internal fun DialogToggle(
    icon: WorkbenchIcon.Kind,
    label: String,
    detail: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = FlatTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceSubtle),
            contentAlignment = Alignment.Center,
        ) {
            FlatIcon(icon, tint = colors.accent, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!detail.isNullOrEmpty()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = detail,
                    color = colors.inkMuted,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}

@Composable
internal fun Divider() {
    val colors = FlatTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .height(1.dp)
            .background(colors.border),
    )
}
