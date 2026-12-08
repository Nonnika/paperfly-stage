package cn.paperfly.workbench.stage

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.ExpressiveMotion
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.flatSpringPress
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import kotlin.math.roundToInt

/**
 * The rail navigation pill. It carries a single control: back to the workbench home.
 *
 * The pill wears the same Liquid Glass as the Dock: the scene hands over a crisp crop of what is
 * behind it (recorded without the chrome), and Compose applies vibrancy, blur, refraction and the
 * highlight/edge shadow in front of the live application surface.
 *
 * Everything else lives in the workbench menu (the Dock's menu button, the corner "菜单" button in
 * immersive fullscreen, or the hardware menu key), so the rail top stays a one-tap target.
 */
@Composable
internal fun StageControlsPill(screen: StageScreen, onBack: () -> Unit) {
    val colors = FlatTheme.colors
    val backHome = stringResource(R.string.stage_back_home)
    val scene = screen.scene as? StageScene
    val view = LocalView.current

    val liquidBackdrop = rememberCanvasBackdrop {
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            if (scene != null && scene.hasToolbarBackdrop(native)) {
                scene.drawToolbarBackdrop(native)
            } else {
                drawRect(colors.surfaceContainerHigh)
            }
        }
    }
    val glassSurfaceTint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (colors.dark) colors.surfaceContainerHigh.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.22f)
    } else {
        colors.surfaceContainerHigh.copy(alpha = 0.90f)
    }
    val highlightAlpha = if (colors.dark) 0.55f else 0.88f
    val shadowAlpha = if (colors.dark) 0.38f else 0.16f

    DisposableEffect(scene) {
        onDispose { scene?.clearToolbarBackdrop() }
    }

    Row(
        modifier = Modifier
            .padding(horizontal = 3.dp, vertical = 8.dp)
            .height(36.dp)
            .onGloballyPositioned { coordinates ->
                val target = scene ?: return@onGloballyPositioned
                val pill = coordinates.positionInWindow()
                val origin = IntArray(2)
                target.getLocationInWindow(origin)
                target.setToolbarBackdrop(
                    view,
                    (pill.x - origin[0]).roundToInt(),
                    (pill.y - origin[1]).roundToInt(),
                    coordinates.size.width,
                    coordinates.size.height,
                )
            }
            .drawBackdrop(
                backdrop = liquidBackdrop,
                shape = { CircleShape },
                effects = {
                    vibrancy()
                    blur(12f.dp.toPx())
                    lens(
                        refractionHeight = 9f.dp.toPx(),
                        refractionAmount = 18f.dp.toPx(),
                        depthEffect = true,
                        chromaticAberration = true,
                    )
                },
                highlight = {
                    Highlight(
                        width = 0.75.dp,
                        blurRadius = 1.dp,
                        alpha = highlightAlpha,
                    )
                },
                shadow = {
                    Shadow(
                        radius = 14.dp,
                        offset = DpOffset(0.dp, 4.dp),
                        color = Color.Black.copy(alpha = shadowAlpha),
                    )
                },
                onDrawSurface = { drawRect(glassSurfaceTint) },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(PillActionWidth)
                .height(36.dp)
                .semantics { contentDescription = backHome }
                .flatSpringPress(pressedScale = 0.90f, role = Role.Button, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            FlatIcon(WorkbenchIcon.Kind.BACK, tint = colors.ink, modifier = Modifier.size(18.dp))
        }
    }
}

private val PillActionWidth = 44.dp
