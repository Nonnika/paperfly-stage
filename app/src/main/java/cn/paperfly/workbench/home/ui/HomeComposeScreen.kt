package cn.paperfly.workbench.home.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.home.HomeAppAssets
import cn.paperfly.workbench.home.HomePresentation
import cn.paperfly.workbench.R
import cn.paperfly.workbench.stage.UiMotion
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceLibrary
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import cn.paperfly.workbench.ui.DrawableIcon
import cn.paperfly.workbench.ui.FlatCard
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatIconButton
import cn.paperfly.workbench.ui.FlatPrimaryButton
import cn.paperfly.workbench.ui.FlatSecondaryButton
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.PulseStatusPill
import cn.paperfly.workbench.ui.flatReveal
import cn.paperfly.workbench.ui.flatSpringPress

internal data class HomeUiState(
    val routing: Boolean = false,
    val waitingRoot: Boolean = false,
    val waitingShizuku: Boolean = false,
    val authorized: Boolean = false,
    val workspaceLoaded: Boolean = false,
    val launching: Boolean = false,
    val recentLoading: Boolean = false,
    val shizukuQuickLabel: String? = null,
    val library: WorkspaceLibrary? = null,
    val assets: Map<String, HomeAppAssets.Entry> = emptyMap(),
    val error: String? = null,
)

internal interface HomeActions {
    fun resume()
    fun recent()
    fun open(id: String)
    fun create()
    fun manage()
    fun activate()
    fun shizukuQuickActivate()
    fun help()
    fun retry()
    fun cancelRoot()
}

@Composable
internal fun HomeEntryRoot(
    state: HomeUiState,
    actions: HomeActions,
) {
    val c = FlatTheme.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.canvas)
            .safeDrawingPadding(),
    ) {
        AnimatedVisibility(
            visible = !state.routing,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(150)),
        ) {
            HomeComposeScreen(state = state, actions = actions)
        }
        AnimatedVisibility(
            visible = state.routing,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(150)),
        ) {
            EntryLoadingOverlay(state = state, onCancelRoot = actions::cancelRoot)
        }
    }
}

@Composable
private fun EntryLoadingOverlay(
    state: HomeUiState,
    onCancelRoot: () -> Unit,
) {
    val c = FlatTheme.colors
    val context = LocalContext.current
    val logoDrawable = remember(context) { context.getDrawable(R.drawable.ic_workbench) }
    val pulseTransition = rememberInfiniteTransition(label = "entryHalo")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "entryScale",
    )
    val reveal = remember { Animatable(if (UiMotion.animatorsEnabled()) 0.94f else 1f) }
    LaunchedEffect(Unit) {
        if (UiMotion.animatorsEnabled()) {
            reveal.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 380f))
        }
    }
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .graphicsLayer {
                    val s = reveal.value
                    scaleX = s
                    scaleY = s
                    alpha = ((s - 0.92f) / 0.08f).coerceIn(0f, 1f)
                }
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .graphicsLayer {
                        val s = if (UiMotion.animatorsEnabled()) pulse else 1f
                        scaleX = s
                        scaleY = s
                    }
                    .clip(RoundedCornerShape(22.dp))
                    .background(c.accentSoft)
                    .border(1.5.dp, c.accentBorder, RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center,
            ) {
                DrawableIcon(
                    drawable = logoDrawable,
                    contentDescription = null,
                    modifier = Modifier.size(50.dp),
                    cornerRadius = 14.dp,
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(
                    when {
                        state.waitingRoot -> R.string.home_root_activating
                        state.waitingShizuku -> R.string.home_shizuku_activating
                        else -> R.string.home_entering_workspace
                    },
                ),
                color = c.ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            if (state.waitingRoot) {
                Spacer(Modifier.height(18.dp))
                FlatSecondaryButton(
                    text = "取消激活",
                    onClick = onCancelRoot,
                    height = 42.dp,
                )
            }
        }
    }
}

@Composable
private fun HomeComposeScreen(
    state: HomeUiState,
    actions: HomeActions,
) {
    val c = FlatTheme.colors
    val scroll = rememberScrollState()
    val currentLibrary = state.library
    val currentDef = currentLibrary?.current
    val hasCurrent = currentDef != null && currentDef.cards.isNotEmpty()
    val autoImportRecent = currentLibrary?.autoImportRecentApps == true
    val presentation = remember(
        state.authorized,
        state.workspaceLoaded,
        state.launching,
        state.recentLoading,
        hasCurrent,
        autoImportRecent,
        state.error,
    ) {
        HomePresentation.create(
            state.authorized,
            state.workspaceLoaded,
            state.launching,
            state.recentLoading,
            hasCurrent,
            autoImportRecent,
            state.error,
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll),
        contentAlignment = Alignment.TopCenter,
    ) {
        val availableWidth = maxWidth
        val compact = availableWidth < 540.dp
        val wide = availableWidth >= 820.dp
        val horizontalPad = if (compact) 18.dp else if (wide) 36.dp else 28.dp

        Column(
            modifier = Modifier
                .widthIn(max = 1080.dp)
                .fillMaxWidth()
                .padding(horizontal = horizontalPad, vertical = 22.dp),
        ) {
            HomeHeader(
                compact = compact,
                authorized = state.authorized,
                onActivate = actions::activate,
                onHelp = actions::help,
                modifier = Modifier.flatReveal(delayMillis = 0, offsetYDp = 8f),
            )
            Spacer(Modifier.height(22.dp))
            HomeHeroCard(
                compact = compact,
                wide = availableWidth >= 660.dp,
                state = state,
                presentation = presentation,
                actions = actions,
                modifier = Modifier.flatReveal(delayMillis = 45, offsetYDp = 12f),
            )
            Spacer(Modifier.height(28.dp))
            SavedSetsSectionHeader(
                compact = compact,
                hasSaved = currentLibrary != null && currentLibrary.saved.isNotEmpty(),
                actionsEnabled = presentation.actionsEnabled,
                onManage = actions::manage,
                onCreate = actions::create,
                modifier = Modifier.flatReveal(delayMillis = 85, offsetYDp = 8f),
            )
            Spacer(Modifier.height(16.dp))
            when {
                currentLibrary == null -> {
                    Text(
                        text = stringResource(R.string.home_loading),
                        color = c.inkMuted,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
                currentLibrary.saved.isEmpty() -> {
                    EmptySavedSetsCard(
                        compact = compact,
                        enabled = presentation.actionsEnabled,
                        onCreate = actions::create,
                        modifier = Modifier.flatReveal(delayMillis = 120, offsetYDp = 12f),
                    )
                }
                else -> {
                    val columns = when {
                        availableWidth >= 900.dp -> 3
                        availableWidth >= 560.dp -> 2
                        else -> 1
                    }
                    SavedSetsGrid(
                        saved = currentLibrary.saved,
                        columns = columns,
                        assets = state.assets,
                        authorized = state.authorized,
                        actionsEnabled = presentation.actionsEnabled,
                        onOpen = actions::open,
                        onActivate = actions::activate,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun HomeHeader(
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

@Composable
private fun HomeHeroCard(
    compact: Boolean,
    wide: Boolean,
    state: HomeUiState,
    presentation: HomePresentation,
    actions: HomeActions,
    modifier: Modifier = Modifier,
) {
    val c = FlatTheme.colors
    val context = LocalContext.current
    val current = state.library?.current
    val empty = current != null && current.cards.isEmpty()
    val connect = presentation.connecting() && state.error == null
    val kickerText = stringResource(
        if (connect || empty || state.error != null) R.string.home_workspace else R.string.home_last,
    )
    val headlineText = stringResource(
        when {
            connect -> R.string.home_connect_title
            state.error != null -> R.string.home_error_title
            empty -> R.string.home_empty_title
            else -> R.string.home_continue_title
        },
    )
    val detailText = when {
        connect -> stringResource(R.string.home_activation_detail)
        state.error != null -> state.error
        current == null -> stringResource(R.string.home_loading)
        empty -> stringResource(
            if (state.library?.autoImportRecentApps == true) {
                R.string.home_empty_auto_import_detail
            } else {
                R.string.home_empty_detail
            },
        )
        else -> summaryText(current, state.assets, context)
    }
    val primaryLabel = stringResource(
        when {
            presentation.primaryOpening -> R.string.home_opening
            presentation.primary == HomePresentation.Primary.RETRY -> R.string.home_retry
            presentation.primary == HomePresentation.Primary.ACTIVATE -> R.string.home_activate_enter
            presentation.primary == HomePresentation.Primary.OPEN -> R.string.home_start
            presentation.primary == HomePresentation.Primary.LOADING -> R.string.home_loading
            else -> R.string.home_continue
        },
    )
    val primaryOnClick = {
        when (presentation.primary) {
            HomePresentation.Primary.RETRY -> actions.retry()
            HomePresentation.Primary.ACTIVATE -> actions.activate()
            HomePresentation.Primary.OPEN, HomePresentation.Primary.CONTINUE -> actions.resume()
            HomePresentation.Primary.LOADING -> Unit
        }
    }

    FlatCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        backgroundColor = c.surface,
        borderColor = c.border,
    ) {
        val textContent: @Composable (Modifier) -> Unit = { colMod ->
            Column(modifier = colMod) {
                Text(
                    text = kickerText,
                    color = c.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.3.sp,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = headlineText,
                    color = c.ink,
                    fontSize = if (compact) 24.sp else 28.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.6).sp,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = detailText,
                    color = c.inkMuted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    maxLines = if (state.error != null) 4 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (presentation.showWorkspace && current != null && !empty) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = countLabelText(current, context),
                        color = c.inkMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (!wide && presentation.showWorkspace && current != null && !empty) {
                    Spacer(Modifier.height(14.dp))
                    HeroAppStrip(definition = current, assets = state.assets)
                }
                Spacer(Modifier.height(20.dp))
                if (compact) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FlatPrimaryButton(
                            text = primaryLabel,
                            onClick = primaryOnClick,
                            enabled = presentation.primaryEnabled(),
                            iconKind = WorkbenchIcon.Kind.NEXT,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (!state.authorized && state.shizukuQuickLabel != null) {
                            FlatSecondaryButton(
                                text = state.shizukuQuickLabel,
                                onClick = actions::shizukuQuickActivate,
                                enabled = !state.launching && !state.waitingShizuku,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (presentation.showRecent) {
                            FlatSecondaryButton(
                                text = stringResource(
                                    if (presentation.recentOpening) R.string.home_recent_loading else R.string.home_recent_action,
                                ),
                                onClick = actions::recent,
                                enabled = presentation.recentEnabled(),
                                iconKind = WorkbenchIcon.Kind.NEXT,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FlatPrimaryButton(
                            text = primaryLabel,
                            onClick = primaryOnClick,
                            enabled = presentation.primaryEnabled(),
                            iconKind = WorkbenchIcon.Kind.NEXT,
                        )
                        if (!state.authorized && state.shizukuQuickLabel != null) {
                            FlatSecondaryButton(
                                text = state.shizukuQuickLabel,
                                onClick = actions::shizukuQuickActivate,
                                enabled = !state.launching && !state.waitingShizuku,
                            )
                        }
                        if (presentation.showRecent) {
                            FlatSecondaryButton(
                                text = stringResource(
                                    if (presentation.recentOpening) R.string.home_recent_loading else R.string.home_recent_action,
                                ),
                                onClick = actions::recent,
                                enabled = presentation.recentEnabled(),
                                iconKind = WorkbenchIcon.Kind.NEXT,
                            )
                        }
                    }
                }
            }
        }

        if (wide && presentation.showWorkspace) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(26.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                textContent(Modifier.weight(1.08f))
                Spacer(Modifier.width(20.dp))
                FlatWorkspacePreviewCanvas(
                    definition = current,
                    assets = state.assets,
                    modifier = Modifier
                        .weight(1f)
                        .height(208.dp),
                )
            }
        } else {
            textContent(
                Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
            )
        }
    }
}

@Composable
private fun HeroAppStrip(
    definition: WorkspaceDefinition,
    assets: Map<String, HomeAppAssets.Entry>,
) {
    val apps = remember(definition) {
        definition.cards.flatMap { it.apps }.take(5)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        apps.forEach { app ->
            FramedAppIcon(app = app, assets = assets, size = 38.dp)
        }
    }
}

@Composable
private fun FlatWorkspacePreviewCanvas(
    definition: WorkspaceDefinition?,
    assets: Map<String, HomeAppAssets.Entry>,
    modifier: Modifier = Modifier,
) {
    val c = FlatTheme.colors
    val bitmaps = remember(definition, assets) {
        val map = HashMap<String, ImageBitmap>()
        definition?.cards?.forEach { card ->
            card.apps.forEach { app ->
                assets[app.component]?.icon?.let { bmp ->
                    if (!bmp.isRecycled) map[app.component] = bmp.asImageBitmap()
                }
            }
        }
        map
    }
    val transition = rememberInfiniteTransition(label = "previewFloat")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breath",
    )
    val railPath = remember { Path() }

    Canvas(modifier = modifier) {
        val scale = min(size.width / 320f, size.height / 210f)
        val dx = (size.width - 320f * scale) / 2f
        val dy = (size.height - 210f * scale) / 2f
        val floatY = if (UiMotion.animatorsEnabled()) sin(phase * 2.0 * PI).toFloat() * 2.0f else 0f

        drawIntoCanvas { canvas ->
            canvas.save()
            canvas.translate(dx, dy)
            canvas.scale(scale, scale)

            // Tablet outer frame
            drawRoundRect(
                color = c.surfaceSubtle,
                topLeft = Offset(6f, 8f),
                size = Size(308f, 194f),
                cornerRadius = CornerRadius(16f, 16f),
            )
            drawRoundRect(
                color = c.border,
                topLeft = Offset(6.5f, 8.5f),
                size = Size(307f, 193f),
                cornerRadius = CornerRadius(16f, 16f),
                style = Stroke(1f),
            )

            val populated = definition != null && definition.cards.isNotEmpty()
            val railCount = if (populated) min(3, definition!!.cards.size - 1) else 2
            for (i in 1..railCount) {
                val top = 24f + (i - 1) * 48f - floatY * (0.4f + i * 0.15f)
                railPath.reset()
                railPath.moveTo(18f, top)
                railPath.lineTo(72f, top + 3f)
                railPath.lineTo(72f, top + 35f)
                railPath.lineTo(18f, top + 38f)
                railPath.close()
                drawPath(path = railPath, color = c.surface)
                drawPath(path = railPath, color = c.border, style = Stroke(1f))
                if (populated) {
                    val card = definition!!.cards[i]
                    val focused = card.apps.firstOrNull { it.id == card.focusedWindowId } ?: card.apps[0]
                    val bmp = bitmaps[focused.component]
                    if (bmp != null) {
                        drawImage(
                            image = bmp,
                            dstOffset = IntOffset(27, (top + 11f).roundToInt()),
                            dstSize = IntSize(18, 18),
                        )
                    } else {
                        drawRoundRect(
                            color = c.accent,
                            topLeft = Offset(27f, top + 11f),
                            size = Size(18f, 18f),
                            cornerRadius = CornerRadius(5f, 5f),
                        )
                    }
                } else {
                    drawRoundRect(
                        color = c.borderStrong,
                        topLeft = Offset(26f, top + 13f),
                        size = Size(18f, 16f),
                        cornerRadius = CornerRadius(5f, 5f),
                    )
                }
            }

            // Primary window card
            val cardTop = 16f + floatY
            val cardHeight = 144f
            drawRoundRect(
                color = c.surface,
                topLeft = Offset(84f, cardTop),
                size = Size(212f, cardHeight),
                cornerRadius = CornerRadius(14f, 14f),
            )
            drawRoundRect(
                color = c.border,
                topLeft = Offset(84.5f, cardTop + 0.5f),
                size = Size(211f, cardHeight - 1f),
                cornerRadius = CornerRadius(14f, 14f),
                style = Stroke(1f),
            )
            // Cobalt top handle
            drawRoundRect(
                color = c.accent,
                topLeft = Offset(176f, cardTop + 8f),
                size = Size(28f, 3.5f),
                cornerRadius = CornerRadius(2f, 2f),
            )

            if (populated) {
                val mainCard = definition!!.cards[0]
                val count = min(3, mainCard.apps.size)
                val gap = 52f
                for (i in 0 until count) {
                    val app = mainCard.apps[i]
                    val left = 190f - (count - 1) * gap / 2f + i * gap - 21f
                    val top = cardTop + 45f
                    val bmp = bitmaps[app.component]
                    if (bmp != null) {
                        drawImage(
                            image = bmp,
                            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                            dstSize = IntSize(42, 42),
                        )
                        drawRoundRect(
                            color = c.border,
                            topLeft = Offset(left, top),
                            size = Size(42f, 42f),
                            cornerRadius = CornerRadius(10.5f, 10.5f),
                            style = Stroke(0.9f),
                        )
                    } else {
                        drawRoundRect(
                            color = c.accent,
                            topLeft = Offset(left, top),
                            size = Size(42f, 42f),
                            cornerRadius = CornerRadius(10.5f, 10.5f),
                        )
                    }
                }
            } else {
                drawRoundRect(
                    color = c.accent,
                    topLeft = Offset(170f, cardTop + 46f),
                    size = Size(40f, 40f),
                    cornerRadius = CornerRadius(11f, 11f),
                )
                drawLine(
                    color = c.onAccent,
                    start = Offset(190f, cardTop + 57f),
                    end = Offset(190f, cardTop + 75f),
                    strokeWidth = 2.4f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = c.onAccent,
                    start = Offset(181f, cardTop + 66f),
                    end = Offset(199f, cardTop + 66f),
                    strokeWidth = 2.4f,
                    cap = StrokeCap.Round,
                )
            }
            drawRoundRect(
                color = c.borderStrong,
                topLeft = Offset(138f, cardTop + 106f),
                size = Size(104f, 5f),
                cornerRadius = CornerRadius(2.5f, 2.5f),
            )
            drawRoundRect(
                color = c.border,
                topLeft = Offset(160f, cardTop + 117f),
                size = Size(60f, 4f),
                cornerRadius = CornerRadius(2f, 2f),
            )

            // Floating Modern Flat mini Dock
            drawRoundRect(
                color = c.surface,
                topLeft = Offset(96f, 172f),
                size = Size(128f, 21f),
                cornerRadius = CornerRadius(10.5f, 10.5f),
            )
            drawRoundRect(
                color = c.border,
                topLeft = Offset(96.5f, 172.5f),
                size = Size(127f, 20f),
                cornerRadius = CornerRadius(10.5f, 10.5f),
                style = Stroke(1f),
            )
            drawRoundRect(
                color = c.accent,
                topLeft = Offset(104f, 177f),
                size = Size(30f, 11f),
                cornerRadius = CornerRadius(5.5f, 5.5f),
            )
            for (i in 0 until 4) {
                drawRoundRect(
                    color = c.borderStrong,
                    topLeft = Offset(142f + i * 18f, 177f),
                    size = Size(11f, 11f),
                    cornerRadius = CornerRadius(4f, 4f),
                )
            }
            canvas.restore()
        }
    }
}

@Composable
private fun SavedSetsSectionHeader(
    compact: Boolean,
    hasSaved: Boolean,
    actionsEnabled: Boolean,
    onManage: () -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = FlatTheme.colors
    val controls: @Composable () -> Unit = {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FlatSecondaryButton(
                text = stringResource(R.string.home_manage),
                onClick = onManage,
                enabled = actionsEnabled,
                height = 40.dp,
                cornerRadius = 11.dp,
            )
            if (hasSaved) {
                val createDesc = stringResource(R.string.home_new_accessibility)
                FlatSecondaryButton(
                    text = stringResource(R.string.home_new),
                    onClick = onCreate,
                    enabled = actionsEnabled,
                    iconKind = WorkbenchIcon.Kind.PLUS,
                    height = 40.dp,
                    cornerRadius = 11.dp,
                    modifier = Modifier.semantics { contentDescription = createDesc },
                )
            }
        }
    }

    if (compact) {
        Column(modifier = modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.home_sets),
                color = c.ink,
                fontSize = 21.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.home_saved_hint),
                color = c.inkMuted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(10.dp))
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                controls()
            }
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.home_sets),
                    color = c.ink,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.home_saved_hint),
                    color = c.inkMuted,
                    fontSize = 12.sp,
                )
            }
            controls()
        }
    }
}

@Composable
private fun EmptySavedSetsCard(
    compact: Boolean,
    enabled: Boolean,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = FlatTheme.colors
    val createDesc = stringResource(R.string.home_new_accessibility)
    FlatCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        backgroundColor = c.surfaceMuted,
        borderColor = c.border,
    ) {
        if (compact) {
            Column(modifier = Modifier.padding(22.dp)) {
                EmptyIconBadge()
                Spacer(Modifier.height(12.dp))
                EmptySetCopy()
                Spacer(Modifier.height(16.dp))
                FlatPrimaryButton(
                    text = stringResource(R.string.home_new),
                    onClick = onCreate,
                    enabled = enabled,
                    iconKind = WorkbenchIcon.Kind.PLUS,
                    modifier = Modifier.semantics { contentDescription = createDesc },
                )
            }
        } else {
            Row(
                modifier = Modifier.padding(22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EmptyIconBadge()
                Spacer(Modifier.width(18.dp))
                Box(modifier = Modifier.weight(1f)) {
                    EmptySetCopy()
                }
                Spacer(Modifier.width(18.dp))
                FlatPrimaryButton(
                    text = stringResource(R.string.home_new),
                    onClick = onCreate,
                    enabled = enabled,
                    iconKind = WorkbenchIcon.Kind.PLUS,
                    modifier = Modifier.semantics { contentDescription = createDesc },
                )
            }
        }
    }
}

@Composable
private fun EmptyIconBadge() {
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

@Composable
private fun EmptySetCopy() {
    val c = FlatTheme.colors
    Column {
        Text(
            text = stringResource(R.string.home_sets_empty),
            color = c.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = stringResource(R.string.home_sets_detail),
            color = c.inkMuted,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
    }
}

@Composable
private fun SavedSetsGrid(
    saved: List<WorkspaceDefinition>,
    columns: Int,
    assets: Map<String, HomeAppAssets.Entry>,
    authorized: Boolean,
    actionsEnabled: Boolean,
    onOpen: (String) -> Unit,
    onActivate: () -> Unit,
) {
    val rows = remember(saved, columns) { saved.chunked(columns) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        rows.forEachIndexed { rowIdx, rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                rowItems.forEachIndexed { colIdx, definition ->
                    val index = rowIdx * columns + colIdx
                    SavedSetCard(
                        definition = definition,
                        assets = assets,
                        authorized = authorized,
                        enabled = actionsEnabled,
                        onClick = { if (authorized) onOpen(definition.id) else onActivate() },
                        modifier = Modifier
                            .weight(1f)
                            .flatReveal(delayMillis = min(300, 120 + index * 40), offsetYDp = 14f),
                    )
                }
                repeat(columns - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SavedSetCard(
    definition: WorkspaceDefinition,
    assets: Map<String, HomeAppAssets.Entry>,
    authorized: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = FlatTheme.colors
    val context = LocalContext.current
    val apps = remember(definition) { definition.cards.flatMap { it.apps } }
    val cardDesc = stringResource(R.string.home_set_open, definition.name, apps.size)

    FlatCard(
        modifier = modifier
            .semantics { contentDescription = cardDesc }
            .flatSpringPress(pressedScale = 0.972f, enabled = enabled, role = Role.Button, onClick = onClick),
        cornerRadius = 18.dp,
        backgroundColor = c.surface,
        borderColor = c.border,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    apps.take(4).forEach { app ->
                        FramedAppIcon(app = app, assets = assets, size = 38.dp)
                    }
                    if (apps.size > 4) {
                        Box(
                            modifier = Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(c.surfaceSubtle)
                                .padding(horizontal = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "+${apps.size - 4}",
                                color = c.inkMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                FlatIcon(kind = WorkbenchIcon.Kind.NEXT, tint = c.inkMuted, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = definition.name,
                color = c.ink,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = summaryText(definition, assets, context),
                color = c.inkMuted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = countLabelText(definition, context) + if (!authorized) " · 点击激活" else "",
                color = c.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun FramedAppIcon(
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

private fun countLabelText(definition: WorkspaceDefinition, context: android.content.Context): String {
    val total = definition.cards.sumOf { it.apps.size }
    val split = definition.cards.any { it.apps.size > 1 }
    return context.getString(if (split) R.string.home_split_count else R.string.home_apps_count, total)
}

private fun summaryText(
    definition: WorkspaceDefinition,
    assets: Map<String, HomeAppAssets.Entry>,
    context: android.content.Context,
): String {
    val total = definition.cards.sumOf { it.apps.size }
    if (assets.isEmpty() && total > 0) return context.getString(R.string.home_loading_apps)
    val labels = ArrayList<String>()
    for (card in definition.cards) {
        for (app in card.apps) {
            labels.add(assets[app.component]?.label ?: app.packageName)
        }
    }
    return labels.joinToString(" · ")
}
