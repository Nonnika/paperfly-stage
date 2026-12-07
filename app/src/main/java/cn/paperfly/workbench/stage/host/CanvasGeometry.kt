package cn.paperfly.workbench.stage.host

import android.os.Build
import cn.paperfly.workbench.live.LiveCanvasArea
import cn.paperfly.workbench.live.LiveCanvasPolicy
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.stage.CanvasSize
import cn.paperfly.workbench.stage.ParallelLayout
import cn.paperfly.workbench.stage.StageLayout
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.WindowCanvasPolicy
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.canvasLayout
import cn.paperfly.workbench.stage.host.layout
import cn.paperfly.workbench.stage.host.parallelMode
import cn.paperfly.workbench.stage.host.parallelTile
import cn.paperfly.workbench.stage.host.target
import cn.paperfly.workbench.stage.window.AppWindow
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

internal fun StageScreen.memberInCard(
    w: AppWindow,
    card: WorkspaceCard,
    geometry: StageLayout,
    bounds: StageLayout.Bounds,
): StageLayout.Bounds {
    val placement = card.placements[w.windowId]
    return if (card.effectiveFreeform() && placement != null) {
        geometry.freeMember(bounds, placement)
    } else {
        geometry.member(bounds, memberIndex(w, card), card.weights, card.axis)
    }
}

internal fun StageScreen.memberBounds(w: AppWindow, cardBounds: StageLayout.Bounds): StageLayout.Bounds {
    var card = slots.card(w.id) ?: return cardBounds
    if (previewing(w)) card = splitPreview ?: card
    val placement = card.placements[w.windowId]
    if (card.effectiveFreeform() && placement != null) return layout().freeMember(cardBounds, placement)
    if (card.apps.size > 1) {
        val canvas = canvasLayout()
        val reference = canvas.canvasTarget(0, 0f)
        val member = canvas.member(reference, memberIndex(w, card), card.weights, card.axis)
        return if (presentation.workspaceFullscreen() && slots.primaryCard(w.id)) {
            StageLayout.mapMemberFill(cardBounds, reference, member)
        } else {
            StageLayout.mapMember(cardBounds, reference, member)
        }
    }
    return layout().member(cardBounds, memberIndex(w, card), card.weights, card.axis)
}

internal fun StageScreen.previewing(w: AppWindow): Boolean = slots.primaryCard(w.id) && sameSplitPreview(slots.card(w.id))

internal fun StageScreen.previewingMember(w: AppWindow): Boolean {
    if (!previewing(w)) return false
    if (w.requestedCanvas != null) return true
    val card = slots.card(w.id) ?: return false
    val preview = splitPreview ?: return false
    val index = memberIndex(w, card)
    if (index < 0 || index >= card.weights.size || index >= preview.weights.size) return false
    return abs(preview.weights[index] - card.weights[index]) > 1e-5f
}

internal fun StageScreen.sameSplitPreview(card: WorkspaceCard?): Boolean {
    val preview = splitPreview ?: return false
    return card != null && !card.effectiveFreeform() && preview.id == card.id &&
        preview.axis == card.axis && preview.apps == card.apps
}

internal fun StageScreen.memberIndex(w: AppWindow, card: WorkspaceCard): Int {
    for (i in card.apps.indices) if (card.apps[i].id == w.windowId) return i
    return 0
}

internal fun StageScreen.windowTarget(w: AppWindow): StageLayout.Bounds? = windowTarget(w, null)

internal fun StageScreen.ensureCanvasQuality(w: AppWindow, cardCanvas: StageLayout.Bounds) {
    if (w.qualityChosen) return
    val displayDensity = host.resources.displayMetrics.densityDpi
    val cardWidth = max(1, floor(cardCanvas.width()).toInt())
    val cardHeight = max(1, floor(cardCanvas.height()).toInt())
    val nativeFull = CanvasSize.nativePaneWithin(cardWidth, cardHeight, displayDensity, cardWidth, cardHeight)
    val legacyFull = CanvasSize.paneWithin(cardWidth, cardHeight, displayDensity, cardWidth, cardHeight)
    val bounds = host.windowManager.maximumWindowMetrics.bounds
    val stable = LiveCanvasPolicy.stableCanvasAllowed(
        Build.MANUFACTURER, Build.DEVICE, Build.VERSION.SDK_INT, w.packageName,
    )
    val edge = CanvasSize.stableBufferEdge(
        bounds.width(), bounds.height(), host.resources.displayMetrics.density, slots.size(), style,
    )
    var nativeCost = if (stable) (edge * edge).toLong() else (nativeFull.width * nativeFull.height).toLong()
    var legacyCost = if (stable) {
        (LiveCanvasArea.BUFFER_EDGE * LiveCanvasArea.BUFFER_EDGE).toLong()
    } else {
        (legacyFull.width * legacyFull.height).toLong()
    }
    if (WindowCanvasPolicy.requiresNativeCanvas(Build.MANUFACTURER, w.component)) {
        nativeCost = (bounds.width() * bounds.height()).toLong()
        legacyCost = nativeCost
    }
    w.nativePixels = canvasBudget.reserve(w.id, nativeCost, legacyCost)
    w.plannedBufferEdge = if (stable) {
        if (w.nativePixels) edge else LiveCanvasArea.BUFFER_EDGE
    } else {
        0
    }
    w.qualityChosen = true
}

internal fun StageScreen.nativePixelCanvas(w: AppWindow): Boolean = w.qualityChosen && w.nativePixels

internal fun StageScreen.presentCanvas(pane: StageLayout.Bounds, w: AppWindow, fill: Boolean): StageLayout.Bounds {
    if (w.portraitCanvas) {
        return StageLayout.fitPortraitCanvas(pane, w.canvasWidth, w.canvasHeight, nativePixelCanvas(w))
    }
    if (nativePixelCanvas(w) && StageLayout.fitsAtNativeScale(pane, w.canvasWidth, w.canvasHeight)) {
        return StageLayout.fitCanvasAtNativeScale(pane, w.canvasWidth, w.canvasHeight)
    }
    return if (fill) pane else StageLayout.fitCanvas(pane, w.canvasWidth, w.canvasHeight)
}

internal fun StageScreen.windowTarget(w: AppWindow, tiles: ParallelLayout?): StageLayout.Bounds? {
    if (tiles != null) {
        val index = parallelTile(w)
        if (index >= 0) {
            val card = slots.card(w.id) ?: return null
            val pane = ParallelLayout.member(
                tiles.tile(index), memberIndex(w, card), card,
                dp(ParallelLayout.MEMBER_GUTTER_DP.toFloat()).toFloat(),
            )
            return if (WindowCanvasPolicy.requiresNativeCanvas(Build.MANUFACTURER, w.component)) {
                StageLayout.fitCanvas(pane, w.canvasWidth, w.canvasHeight)
            } else {
                presentCanvas(pane, w, true)
            }
        }
    }
    val pane = memberBounds(w, target(slots.slotOf(w.id)))
    if (previewingMember(w)) {
        return if (w.portraitCanvas) {
            StageLayout.fitPortraitCanvas(pane, w.canvasWidth, w.canvasHeight, nativePixelCanvas(w))
        } else {
            pane
        }
    }
    val card = slots.card(w.id) ?: return pane
    val fill = slots.primaryCard(w.id) && !card.effectiveFreeform() &&
        !WindowCanvasPolicy.requiresNativeCanvas(Build.MANUFACTURER, w.component) &&
        (presentation.workspaceFullscreen() && !w.fullscreenCanvasFailed ||
            w.requestedCanvas != null && card.id == fullscreenContentCard)
    return presentCanvas(pane, w, fill)
}

internal fun StageScreen.canvasSettling(): Boolean {
    for (w in windows) {
        if ((!parallelMode() || parallelTile(w) >= 0) &&
            (w.fullscreenPreviewBitmap != null ||
                w.requestedCanvas != null && !w.canvasCommits.interactionDeferred())
        ) {
            return true
        }
    }
    return false
}

internal fun StageScreen.finishSplitPreview() {
    if (!splitCommitting || resizing || splitDivider.dragging()) return
    for (w in windows) if (w.requestedCanvas != null && previewing(w)) return
    splitCommitting = false
    if (splitPreview != null) {
        splitPreview = null
        arrange(true)
    }
}

internal fun StageScreen.computeCardBounds(card: WorkspaceCard, out: FloatArray) {
    var left = Float.POSITIVE_INFINITY
    var top = Float.POSITIVE_INFINITY
    var right = Float.NEGATIVE_INFINITY
    var bottom = Float.NEGATIVE_INFINITY
    for (i in windows.indices) {
        val member = windows[i]
        if (slots.card(member.id) !== card) continue
        val x = (member.x.value + member.sweep.value).toFloat()
        val y = (member.y.value + member.sweepY.value).toFloat()
        left = min(left, x)
        top = min(top, y)
        right = max(right, (x + member.width.value).toFloat())
        bottom = max(bottom, (y + member.height.value).toFloat())
    }
    out[0] = left
    out[1] = top
    out[2] = right
    out[3] = bottom
}

internal fun StageScreen.currentCardBounds(w: AppWindow): StageLayout.Bounds {
    val card = slots.card(w.id)
        ?: return StageLayout.Bounds(
            Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
            Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY,
        )
    computeCardBounds(card, groupBoundsScratch)
    return StageLayout.Bounds(groupBoundsScratch[0], groupBoundsScratch[1], groupBoundsScratch[2], groupBoundsScratch[3])
}

internal fun StageScreen.cardMembers(w: AppWindow): List<AppWindow> {
    val result = ArrayList<AppWindow>()
    val card = slots.card(w.id) ?: return result
    for (member in windows) if (slots.card(member.id) === card) result.add(member)
    return result
}

internal fun StageScreen.cardName(w: AppWindow): String {
    val card = slots.card(w.id) ?: return w.name
    val snapshot = draft?.snapshot()
    if (namingDefinition !== snapshot || namingCount != windows.size) {
        namingDefinition = snapshot
        namingCount = windows.size
        cardNames.clear()
        snapshot?.cards?.forEach { item ->
            val names = ArrayList<String>()
            for (app in item.apps) {
                for (member in windows) if (member.windowId == app.id) names.add(member.name)
            }
            cardNames[item.id] = android.text.TextUtils.join(" + ", names)
        }
    }
    return cardNames[card.id] ?: w.name
}
