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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The Material 3 Expressive visual frame of every workbench dialog: bold heading, tonal
 * scrolling body and pill footer actions.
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
    val shape = RoundedCornerShape(32.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (elevated) {
                    Modifier.shadow(
                        elevation = 24.dp,
                        shape = shape,
                        ambientColor = colors.scrim.copy(alpha = 0.28f),
                        spotColor = colors.scrim.copy(alpha = 0.18f),
                    )
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .background(colors.surfaceContainerHigh)
            .padding(20.dp),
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
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                footer.forEach { item ->
                    if (item.primary) {
                        FlatPrimaryButton(
                            text = item.label,
                            onClick = { onFooter(item) },
                            height = 48.dp,
                            cornerRadius = 24.dp,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        FlatSecondaryButton(
                            text = item.label,
                            onClick = { onFooter(item) },
                            height = 48.dp,
                            cornerRadius = 24.dp,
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
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = colors.ink,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    color = colors.inkMuted,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        FlatIconButton(
            kind = WorkbenchIcon.Kind.CLOSE,
            contentDescription = "关闭$title",
            onClick = onClose,
            tint = colors.ink,
            containerColor = colors.surfaceContainerHighest,
            size = 42.dp,
            iconSize = 18.dp,
            cornerRadius = 21.dp,
        )
    }
}

/** One tappable line: expressive tonal container, icon badge, label, optional detail, chevron. */
@Composable
internal fun DialogRow(
    icon: WorkbenchIcon.Kind,
    label: String,
    detail: String?,
    danger: Boolean,
    onClick: () -> Unit,
) {
    val colors = FlatTheme.colors
    val badgeBg = if (danger) colors.dangerSoft else colors.primaryContainer
    val iconTint = if (danger) colors.onErrorContainer else colors.onPrimaryContainer
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceContainerLow)
            .flatSpringPress(pressedScale = 0.985f, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(badgeBg),
            contentAlignment = Alignment.Center,
        ) {
            FlatIcon(icon, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = if (danger) colors.danger else colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!detail.isNullOrEmpty()) {
                Spacer(Modifier.height(2.dp))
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
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(colors.surfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            FlatIcon(WorkbenchIcon.Kind.NEXT, tint = colors.inkMuted, modifier = Modifier.size(14.dp))
        }
    }
}

/** A line with an M3 Expressive switch instead of a chevron. */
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
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceContainerLow)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(if (checked) colors.primaryContainer else colors.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            FlatIcon(
                icon,
                tint = if (checked) colors.onPrimaryContainer else colors.inkMuted,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!detail.isNullOrEmpty()) {
                Spacer(Modifier.height(2.dp))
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
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.borderStrong,
                uncheckedTrackColor = colors.surfaceContainerHighest,
                uncheckedBorderColor = colors.borderStrong,
            ),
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
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .height(1.dp)
            .background(colors.outlineVariant.copy(alpha = 0.5f)),
    )
}
