package cn.paperfly.workbench.stage

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.ui.DrawableIcon
import kotlin.math.roundToInt

/**
 * Dock drag feedback: the floating drag card (which tilts with horizontal velocity) and the
 * spring-morphing drop-target rectangle with its label pill.
 *
 * All positions are scene pixels from [DockDragOverlayState]; Compose animates between them.
 */
@Composable
internal fun DockDragOverlayLayer(screen: StageScreen) {
    val state = screen.dockDragOverlay
    val density = LocalDensity.current.density
    val target = state.dropTarget.value

    // Drop-target rectangle (springs toward the published bounds).
    if (target != null) {
        val animated by animateRectAsState(
            targetValue = Rect(
                target.bounds.left, target.bounds.top, target.bounds.right, target.bounds.bottom,
            ),
            animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
            label = "dropRect",
        )
        val alpha by animateFloatAsState(1f, tween(140), label = "dropAlpha")
        Canvas(modifier = Modifier.fillMaxSize().alpha(alpha)) {
            val inset = 12f * density
            drawRoundRect(
                color = Color(0x202563EB),
                topLeft = Offset(animated.left + inset, animated.top + inset),
                size = Size(animated.width - 2 * inset, animated.height - 2 * inset),
                cornerRadius = CornerRadius(14 * density),
            )
            drawRoundRect(
                color = Color(0x382563EB),
                topLeft = Offset(animated.left + inset, animated.top + inset),
                size = Size(animated.width - 2 * inset, animated.height - 2 * inset),
                cornerRadius = CornerRadius(14 * density),
                style = Stroke(width = 6f * density),
            )
            drawRoundRect(
                color = Color(0xFF2563EB),
                topLeft = Offset(animated.left + inset, animated.top + inset),
                size = Size(animated.width - 2 * inset, animated.height - 2 * inset),
                cornerRadius = CornerRadius(14 * density),
                style = Stroke(width = 2.2f * density),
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
                    shape = RoundedCornerShape(50),
                    color = Color(0xF5FFFFFF),
                    shadowElevation = 2.dp,
                ) {
                    Text(
                        text = label,
                        color = Color(0xFF0F172A),
                        fontSize = 13.sp,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }

    state.addTarget.value?.let { add ->
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRoundRect(
                color = Color(0x162563EB),
                topLeft = Offset(add.left, add.top),
                size = Size(add.width(), add.height()),
                cornerRadius = CornerRadius(14 * density),
            )
        }
    }

    // Floating drag card.
    val card = state.card.value
    if (card != null) {
        val cardSize = 56.dp
        Box(
            modifier = Modifier
                .offset(
                    x = (card.x / density - cardSize.value / 2).dp,
                    y = (card.y / density - cardSize.value / 2 - 8).dp,
                )
                .size(cardSize)
                .scale(1.1f)
                .clip(RoundedCornerShape(card.radiusDp.dp))
                .background(Color(0xF2FFFFFF)),
            contentAlignment = Alignment.Center,
        ) {
            DrawableIcon(
                drawable = screen.dragIconSnapshot,
                contentDescription = null,
                modifier = Modifier.size(34.dp),
                cornerRadius = 10.dp,
            )
        }
    }
}
