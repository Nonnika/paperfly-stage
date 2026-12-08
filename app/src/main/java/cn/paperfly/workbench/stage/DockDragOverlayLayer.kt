package cn.paperfly.workbench.stage

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.ui.DrawableIcon
import cn.paperfly.workbench.ui.ExpressiveMotion
import cn.paperfly.workbench.ui.FlatTheme

/**
 * Dock drag feedback: the floating drag card and the spring-morphing drop-target rectangle with
 * its expressive pill label.
 */
@Composable
internal fun DockDragOverlayLayer(screen: StageScreen) {
    val state = screen.dockDragOverlay
    val colors = FlatTheme.colors
    val density = LocalDensity.current.density
    val target = state.dropTarget.value

    // Drop-target rectangle (springs toward the published bounds).
    if (target != null) {
        val animated by animateRectAsState(
            targetValue = Rect(
                target.bounds.left, target.bounds.top, target.bounds.right, target.bounds.bottom,
            ),
            animationSpec = ExpressiveMotion.defaultSpatial(),
            label = "dropRect",
        )
        val alpha by animateFloatAsState(1f, tween(140), label = "dropAlpha")
        Canvas(modifier = Modifier.fillMaxSize().alpha(alpha)) {
            val inset = 12f * density
            val corner = 22f * density
            drawRoundRect(
                color = colors.accent.copy(alpha = 0.14f),
                topLeft = Offset(animated.left + inset, animated.top + inset),
                size = Size(animated.width - 2 * inset, animated.height - 2 * inset),
                cornerRadius = CornerRadius(corner),
            )
            drawRoundRect(
                color = colors.accent.copy(alpha = 0.24f),
                topLeft = Offset(animated.left + inset, animated.top + inset),
                size = Size(animated.width - 2 * inset, animated.height - 2 * inset),
                cornerRadius = CornerRadius(corner),
                style = Stroke(width = 6f * density),
            )
            drawRoundRect(
                color = colors.accent,
                topLeft = Offset(animated.left + inset, animated.top + inset),
                size = Size(animated.width - 2 * inset, animated.height - 2 * inset),
                cornerRadius = CornerRadius(corner),
                style = Stroke(width = 2.4f * density),
            )
        }
        target.label?.takeIf { it.isNotEmpty() }?.let { label ->
            Box(
                modifier = Modifier
                    .offset(
                        x = ((animated.left + animated.width / 2) / density).dp - 90.dp,
                        y = ((animated.top + animated.height / 2) / density).dp - 15.dp,
                    )
                    .alpha(alpha),
            ) {
                Surface(
                    shape = CircleShape,
                    color = colors.primaryContainer,
                    shadowElevation = 3.dp,
                ) {
                    Text(
                        text = label,
                        color = colors.onPrimaryContainer,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }

    state.addTarget.value?.let { add ->
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRoundRect(
                color = colors.accent.copy(alpha = 0.12f),
                topLeft = Offset(add.left, add.top),
                size = Size(add.width(), add.height()),
                cornerRadius = CornerRadius(22 * density),
            )
        }
    }

    // Floating drag card.
    val card = state.card.value
    if (card != null) {
        val cardSize = 58.dp
        Box(
            modifier = Modifier
                .offset(
                    x = (card.x / density - cardSize.value / 2).dp,
                    y = (card.y / density - cardSize.value / 2 - 8).dp,
                )
                .size(cardSize)
                .scale(1.1f)
                .clip(RoundedCornerShape(card.radiusDp.dp))
                .background(colors.surfaceContainerHigh.copy(alpha = 0.96f)),
            contentAlignment = Alignment.Center,
        ) {
            DrawableIcon(
                drawable = screen.dragIconSnapshot,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
                cornerRadius = 11.dp,
            )
        }
    }
}
