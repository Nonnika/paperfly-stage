package cn.paperfly.workbench.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatTheme

@Composable
internal fun EmptyIconBadge() {
    val c = FlatTheme.colors
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(c.accentSoft)
            .border(1.dp, c.accentBorder, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        FlatIcon(kind = WorkbenchIcon.Kind.COLLECTION, tint = c.accent, modifier = Modifier.size(22.dp))
    }
}
