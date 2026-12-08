package cn.paperfly.workbench.ui

import android.app.Activity
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import cn.paperfly.workbench.stage.UiMotion
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Connects a Dialog's DecorView to the host ComponentActivity tree owners so ComposeView works inside Dialogs. */
internal object ComposeDialogHost {
    fun attach(dialog: Dialog, activity: Activity) {
        val owner = activity as? ComponentActivity ?: return
        val decor = dialog.window?.decorView ?: return
        decor.setViewTreeLifecycleOwner(owner)
        decor.setViewTreeSavedStateRegistryOwner(owner)
        decor.setViewTreeViewModelStoreOwner(owner)
    }
}

internal fun Modifier.flatSpringPress(
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
    haptic: Boolean = false,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && UiMotion.animatorsEnabled()) pressedScale else 1f,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "expressivePressScale",
    )
    val view = LocalView.current
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = {
                if (haptic) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClick()
            },
        )
}

internal fun Modifier.flatReveal(
    delayMillis: Int = 0,
    offsetYDp: Float = 10f,
): Modifier = composed {
    val animated = remember { Animatable(if (UiMotion.animatorsEnabled()) 0f else 1f) }
    val density = LocalDensity.current.density
    LaunchedEffect(delayMillis) {
        if (!UiMotion.animatorsEnabled()) {
            animated.snapTo(1f)
        } else {
            if (delayMillis > 0) delay(delayMillis.toLong())
            animated.animateTo(1f, animationSpec = ExpressiveMotion.defaultSpatial())
        }
    }
    this.graphicsLayer {
        val t = animated.value
        alpha = t.coerceIn(0f, 1f)
        translationY = (1f - t) * offsetYDp * density
        val s = 0.96f + 0.04f * t
        scaleX = s
        scaleY = s
    }
}

@Composable
internal fun FlatCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    backgroundColor: Color = FlatTheme.colors.surfaceContainerLow,
    borderColor: Color = Color.Transparent,
    borderWidth: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius),
        color = backgroundColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Box(content = content)
    }
}

@Composable
internal fun FlatPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconKind: WorkbenchIcon.Kind? = null,
    height: Dp = 50.dp,
    cornerRadius: Dp = 25.dp,
) {
    val c = FlatTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val animEnabled = UiMotion.animatorsEnabled()
    val bg by animateColorAsState(
        targetValue = if (enabled) c.accent else c.accent.copy(alpha = 0.42f),
        animationSpec = ExpressiveMotion.fastEffects(),
        label = "primaryBg",
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && animEnabled) 0.96f else 1f,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "primaryScale",
    )
    val radius by animateDpAsState(
        targetValue = if (pressed && enabled) 14.dp else cornerRadius,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "primaryCornerMorph",
    )
    Row(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(radius))
            .background(bg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconKind != null) {
            FlatIcon(kind = iconKind, tint = c.onAccent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            color = c.onAccent,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun FlatSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconKind: WorkbenchIcon.Kind? = null,
    danger: Boolean = false,
    height: Dp = 48.dp,
    cornerRadius: Dp = 24.dp,
) {
    val c = FlatTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val animEnabled = UiMotion.animatorsEnabled()
    val rawBg = if (danger) c.dangerSoft else c.secondaryContainer
    val rawFg = if (danger) c.onErrorContainer else c.onSecondaryContainer
    val bg by animateColorAsState(
        targetValue = if (enabled) rawBg else rawBg.copy(alpha = 0.5f),
        animationSpec = ExpressiveMotion.fastEffects(),
        label = "secondaryBg",
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && animEnabled) 0.96f else 1f,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "secondaryScale",
    )
    val radius by animateDpAsState(
        targetValue = if (pressed && enabled) 14.dp else cornerRadius,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "secondaryCornerMorph",
    )
    Row(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(radius))
            .background(bg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconKind != null) {
            FlatIcon(
                kind = iconKind,
                tint = if (enabled) rawFg else rawFg.copy(alpha = 0.45f),
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            color = if (enabled) rawFg else rawFg.copy(alpha = 0.45f),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun FlatIconButton(
    kind: WorkbenchIcon.Kind,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = FlatTheme.colors.ink,
    containerColor: Color = FlatTheme.colors.surfaceContainerHigh,
    borderColor: Color = Color.Transparent,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    cornerRadius: Dp = 22.dp,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val animEnabled = UiMotion.animatorsEnabled()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && animEnabled) 0.92f else 1f,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "iconScale",
    )
    val radius by animateDpAsState(
        targetValue = if (pressed && enabled) 12.dp else cornerRadius,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "iconCornerMorph",
    )
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(radius))
            .background(if (enabled) containerColor else containerColor.copy(alpha = 0.5f))
            .semantics { this.contentDescription = contentDescription }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        FlatIcon(
            kind = kind,
            tint = if (enabled) tint else tint.copy(alpha = 0.4f),
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
internal fun FlatIcon(
    kind: WorkbenchIcon.Kind,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val argb = tint.toArgb()
    val drawable = remember(kind, argb) { WorkbenchIcon(kind, argb) }
    Canvas(modifier = modifier) {
        val w = size.width.roundToInt().coerceAtLeast(1)
        val h = size.height.roundToInt().coerceAtLeast(1)
        drawIntoCanvas { canvas ->
            drawable.setBounds(0, 0, w, h)
            drawable.draw(canvas.nativeCanvas)
        }
    }
}

@Composable
internal fun DrawableIcon(
    drawable: Drawable?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
) {
    val c = FlatTheme.colors
    val bitmap: ImageBitmap? = remember(drawable) {
        drawable?.let { renderDrawableToBitmap(it, 128) }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .then(if (bitmap == null) Modifier.background(c.surfaceContainerHigh) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            FlatIcon(
                kind = WorkbenchIcon.Kind.APPS,
                tint = c.inkMuted,
                modifier = Modifier.fillMaxSize(0.54f),
            )
        }
    }
}

private fun renderDrawableToBitmap(drawable: Drawable, maxPx: Int): ImageBitmap? {
    if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
        val bmp = drawable.bitmap
        if (bmp.width <= maxPx && bmp.height <= maxPx) {
            return bmp.asImageBitmap()
        }
    }
    val iw = drawable.intrinsicWidth.takeIf { it > 0 } ?: maxPx
    val ih = drawable.intrinsicHeight.takeIf { it > 0 } ?: maxPx
    val scale = min(1f, maxPx.toFloat() / max(iw, ih).toFloat())
    val w = max(1, (iw * scale).roundToInt())
    val h = max(1, (ih * scale).roundToInt())
    return try {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out.asImageBitmap())
        drawable.setBounds(0, 0, w, h)
        drawable.draw(canvas.nativeCanvas)
        out.asImageBitmap()
    } catch (_: Throwable) {
        null
    }
}

@Composable
internal fun PulseStatusPill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = FlatTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val animEnabled = UiMotion.animatorsEnabled()
    val bg by animateColorAsState(
        targetValue = if (active) c.tertiaryContainer else c.primaryContainer,
        animationSpec = ExpressiveMotion.defaultEffects(),
        label = "statusBg",
    )
    val fg by animateColorAsState(
        targetValue = if (active) c.onTertiaryContainer else c.onPrimaryContainer,
        animationSpec = ExpressiveMotion.defaultEffects(),
        label = "statusFg",
    )
    val dotTint by animateColorAsState(
        targetValue = if (active) c.tertiary else c.accent,
        animationSpec = ExpressiveMotion.defaultEffects(),
        label = "statusDot",
    )
    val radius by animateDpAsState(
        targetValue = if (pressed) 12.dp else 20.dp,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "statusCornerMorph",
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed && animEnabled) 0.95f else 1f,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "statusScale",
    )
    val transition = rememberInfiniteTransition(label = "statusPulse")
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(1300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dotScale",
    )
    Row(
        modifier = modifier
            .height(40.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(radius))
            .background(bg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .graphicsLayer {
                    val s = if (animEnabled) pulse else 1f
                    scaleX = s
                    scaleY = s
                }
                .clip(CircleShape)
                .background(dotTint),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/**
 * Material 3 Expressive Connected Button Group: outer pill caps, tight 6dp inner seams,
 * and a morphing full-pill active segment.
 */
@Composable
internal fun FlatSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val c = FlatTheme.colors
    val safeIndex = selectedIndex.coerceIn(0, options.lastIndex)
    Row(
        modifier = modifier.height(44.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, title ->
            val selected = index == safeIndex
            val outer = 22.dp
            val inner = 6.dp
            val startCorner by animateDpAsState(
                targetValue = if (selected || index == 0) outer else inner,
                animationSpec = ExpressiveMotion.fastSpatial(),
                label = "segStart",
            )
            val endCorner by animateDpAsState(
                targetValue = if (selected || index == options.lastIndex) outer else inner,
                animationSpec = ExpressiveMotion.fastSpatial(),
                label = "segEnd",
            )
            val bg by animateColorAsState(
                targetValue = if (selected) c.accent else c.surfaceContainerHigh,
                animationSpec = ExpressiveMotion.fastEffects(),
                label = "segBg",
            )
            val textColor by animateColorAsState(
                targetValue = if (selected) c.onAccent else c.inkMuted,
                animationSpec = ExpressiveMotion.fastEffects(),
                label = "segText",
            )
            val shape = RoundedCornerShape(
                topStart = startCorner,
                bottomStart = startCorner,
                topEnd = endCorner,
                bottomEnd = endCorner,
            )
            Box(
                modifier = Modifier
                    .weight(if (selected) 1.12f else 1f)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(bg)
                    .flatSpringPress(pressedScale = 0.96f, role = Role.Button, onClick = { onSelect(index) })
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = title,
                    color = textColor,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
