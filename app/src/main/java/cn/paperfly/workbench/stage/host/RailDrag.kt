package cn.paperfly.workbench.stage.host

import android.view.MotionEvent
import cn.paperfly.workbench.stage.RailGesture
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.host.adaptFullscreenPrimary
import cn.paperfly.workbench.stage.host.applyFrame
import cn.paperfly.workbench.stage.host.arrange
import cn.paperfly.workbench.stage.host.cardMembers
import cn.paperfly.workbench.stage.host.groupChanged
import cn.paperfly.workbench.stage.host.saveState
import cn.paperfly.workbench.stage.host.sideTilt
import cn.paperfly.workbench.stage.host.startAnimation
import cn.paperfly.workbench.stage.window.AppWindow
import kotlin.math.sign

internal fun StageScreen.beginRailDrag(direct: Boolean) {
    val side = railGesture.cardId?.let { id -> windows.firstOrNull { it.id == id } } ?: return
    if (!railGesture.tracking || railGesture.dragArmed) return
    railGesture.dragArmed = true
    railGesture.dragDirect = direct
    main.removeCallbacks(armRailDrag)
    for (member in cardMembers(side)) member.railDragging = true
    side.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
}

internal fun StageScreen.handleRailTouch(window: AppWindow?, event: MotionEvent): Boolean {
    if (ending || resizing) return false
    var action = event.actionMasked
    if (action == MotionEvent.ACTION_DOWN) {
        if (window == null || window.closing || slots.primaryCard(window.id)) return false
        scene.getLocationOnScreen(controlLocation)
        val localY = event.rawY - controlLocation[1]
        if (localY < railTop() || localY > railBottom()) return false
        railGesture.cardId = window.id
        railGesture.tracking = true
        railGesture.gestureOffset = railGesture.offset
        railGesture.gestureWidth = target(slots.slotOf(window.id)).width()
        val decor = host.window.decorView
        decor.getLocationOnScreen(controlLocation)
        railGesture.windowLeft = controlLocation[0].toFloat()
        railGesture.windowRight = railGesture.windowLeft + decor.width
        railGesture.detector!!.begin(event.rawX, event.rawY)
        railGesture.dragArmed = false
        railGesture.dragDirect = false
        main.removeCallbacks(armRailDrag)
        main.postDelayed(armRailDrag, 450)
        return true
    }
    if (!railGesture.tracking) return true
    if (action == MotionEvent.ACTION_POINTER_DOWN) action = MotionEvent.ACTION_CANCEL
    railGesture.detector!!.move(event.rawX, event.rawY)
    if (action == MotionEvent.ACTION_MOVE && !railGesture.dragArmed && railGesture.cardId != null &&
        railGesture.detector!!.towardMain(style.railRight)
    ) {
        beginRailDrag(true)
    }
    if (action == MotionEvent.ACTION_MOVE) {
        val side = railGesture.cardId?.let { id -> windows.firstOrNull { it.id == id } }
        if (railGesture.dragArmed && side != null) {
            val progress = railGesture.detector!!.mergeProgress(railWidth(), style.railRight)
            val sideCard = slots.card(side.id)
            if (sideCard != null) {
                val flatGroup = sideCard.effectiveFreeform()
                val tilt = if (flatGroup) 0f else sideTilt()
                val targetTilt = (tilt * (1 - progress)).toDouble()
                val dx = railGesture.detector!!.dx.toDouble()
                val dy = railGesture.detector!!.dy.toDouble()
                for (i in windows.indices) {
                    val member = windows[i]
                    if (slots.card(member.id) !== sideCard) continue
                    member.sweep.snap(dx)
                    member.sweepY.snap(dy)
                    member.tilt.snap(targetTilt)
                }
            }
            applyFrame()
            return true
        }
        if (!railGesture.detector!!.tap()) main.removeCallbacks(armRailDrag)
        if (railGesture.detector!!.axis == RailGesture.VERTICAL) {
            railGesture.offset = railGesture.gestureOffset - railGesture.detector!!.dy
            arrange(false)
        } else if (railGesture.detector!!.axis == RailGesture.HORIZONTAL && side != null) {
            val sideCard = slots.card(side.id)
            if (sideCard != null) {
                val dx = railGesture.detector!!.dx.toDouble()
                val dragZ = dp(22f).toFloat()
                for (i in windows.indices) {
                    val member = windows[i]
                    if (slots.card(member.id) !== sideCard) continue
                    member.sweep.snap(dx)
                    member.translationZ = dragZ
                }
            }
            applyFrame()
        }
    } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
        main.removeCallbacks(armRailDrag)
        if (railGesture.dragArmed) {
            val dragged = railGesture.cardId?.let { id -> windows.firstOrNull { it.id == id } }
            val direct = railGesture.dragDirect
            railGesture.dragArmed = false
            railGesture.dragDirect = false
            railGesture.tracking = false
            railGesture.cardId = null
            if (dragged != null) {
                val members = cardMembers(dragged)
                scene.getLocationOnScreen(controlLocation)
                val x = event.rawX - controlLocation[0]
                val drop = action == MotionEvent.ACTION_UP &&
                    (if (style.railRight) x < scene.width - railWidth() else x > railWidth())
                if (drop) {
                    resumeRailCard(dragged, {
                        for (member in members) {
                            member.sweep.target(0.0)
                            member.sweepY.target(0.0)
                        }
                        liveReflow = true
                        slots.mergeIntoPrimary(dragged.id)
                        groupChanged()
                    }, {
                        for (member in members) {
                            member.sweep.target(0.0)
                            member.sweepY.target(0.0)
                        }
                        arrange(true)
                    })
                } else if (action == MotionEvent.ACTION_UP && direct &&
                    railGesture.detector!!.dismiss(railGesture.gestureWidth, dp(54f).toFloat(), railGesture.windowLeft, railGesture.windowRight)
                ) {
                    for (member in members) {
                        member.railDragging = false
                        member.closing = true
                        member.sweep.target((sign(railGesture.detector!!.dx) * (railGesture.gestureWidth + dp(100f))).toDouble())
                        member.sweepY.target(0.0)
                    }
                    startAnimation()
                } else {
                    for (member in members) {
                        member.sweep.target(0.0)
                        member.sweepY.target(0.0)
                    }
                    arrange(true)
                }
            }
            return true
        }
        val chosen = railGesture.cardId?.let { id -> windows.firstOrNull { it.id == id } }
        railGesture.tracking = false
        railGesture.cardId = null
        if (chosen != null) {
            if (action == MotionEvent.ACTION_UP &&
                railGesture.detector!!.dismiss(railGesture.gestureWidth, dp(54f).toFloat(), railGesture.windowLeft, railGesture.windowRight)
            ) {
                for (member in cardMembers(chosen)) {
                    member.closing = true
                    member.sweep.target((sign(railGesture.detector!!.dx) * (railGesture.gestureWidth + dp(100f))).toDouble())
                }
                startAnimation()
            } else if (action == MotionEvent.ACTION_UP && railGesture.detector!!.tap()) {
                chosen.performClick()
            } else {
                for (member in cardMembers(chosen)) member.sweep.target(0.0)
                startAnimation()
            }
        }
        if (railGesture.detector!!.axis == RailGesture.VERTICAL) saveState()
        adaptFullscreenPrimary()
    }
    return true
}
