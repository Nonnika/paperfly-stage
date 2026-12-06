package cn.paperfly.workbench.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.DrawableIcon
import cn.paperfly.workbench.ui.FlatIconButton
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.PulseStatusPill

@Composable
internal fun HomeHeader(
    compact: Boolean,
    authorized: Boolean,
    onActivate: () -> Unit,
    onHelp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = FlatTheme.colors
    val context = LocalContext.current
    val markDrawable = remember(context) { context.getDrawable(R.drawable.ic_workbench) }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(c.surface)
                .border(1.dp, c.border, RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center,
        ) {
            DrawableIcon(
                drawable = markDrawable,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                cornerRadius = 13.dp,
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.home_name),
                color = c.ink,
                fontSize = if (compact) 21.sp else 24.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.4).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!compact) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.home_tagline),
                    color = c.inkMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        PulseStatusPill(
            label = stringResource(if (authorized) R.string.home_ready else R.string.home_inactive),
            active = authorized,
            onClick = onActivate,
        )
        Spacer(Modifier.width(8.dp))
        FlatIconButton(
            kind = WorkbenchIcon.Kind.MORE,
            contentDescription = stringResource(R.string.home_help),
            onClick = onHelp,
            size = 40.dp,
            iconSize = 18.dp,
        )
    }
}
