package cn.paperfly.workbench.home.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cn.paperfly.workbench.home.HomeAppAssets
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatTheme

@Composable
internal fun FramedAppIcon(
    app: AppTarget,
    assets: Map<String, HomeAppAssets.Entry>,
    size: Dp,
) {
    val c = FlatTheme.colors
    val entry = assets[app.component]
    val bmp = entry?.icon
    val imageBitmap = remember(bmp) {
        if (bmp != null && !bmp.isRecycled) bmp.asImageBitmap() else null
    }
    val radius = size * 0.28f
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(c.surfaceSubtle)
            .border(0.75.dp, c.border, RoundedCornerShape(radius)),
        contentAlignment = Alignment.Center,
    ) {
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            FlatIcon(
                kind = WorkbenchIcon.Kind.APPS,
                tint = c.accent,
                modifier = Modifier.size(size * 0.55f),
            )
        }
    }
}
