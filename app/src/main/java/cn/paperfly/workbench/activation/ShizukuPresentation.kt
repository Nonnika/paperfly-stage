package cn.paperfly.workbench.activation

import cn.paperfly.workbench.R
import cn.paperfly.workbench.activation.ShizukuActivation.State

/** Pure mapping from the Shizuku connection [State] to what the wizard shows for it. */
internal object ShizukuPresentation {

    /** States where the Shizuku card is shown ahead of the other methods. */
    fun isPrioritized(state: State): Boolean = when (state) {
        State.NEEDS_PERMISSION, State.READY, State.CONNECTING,
        State.CONNECTED, State.FAILED, State.PERMISSION_DENIED,
        -> true
        else -> false
    }

    /** Whether tapping the Shizuku button should be styled as the screen's main action. */
    fun actionIsPrimary(state: State, canRequestPermission: Boolean): Boolean = when (state) {
        State.NEEDS_PERMISSION, State.READY, State.FAILED -> true
        State.PERMISSION_DENIED -> canRequestPermission
        else -> false
    }

    fun badge(state: State): String = when (state) {
        State.CONNECTED -> "已连接"
        State.READY -> "已授权"
        State.NEEDS_PERMISSION -> "待授权"
        State.CONNECTING -> "连接中"
        State.PERMISSION_DENIED -> "未授权"
        State.NOT_RUNNING -> "未启动"
        State.NOT_INSTALLED -> "未检测到"
        State.IN_USE -> "其他方式已连接"
        State.FAILED -> "连接失败"
        State.UNSUPPORTED -> "不支持"
    }

    fun isBadgePositive(state: State): Boolean =
        state == State.CONNECTED || state == State.READY || state == State.IN_USE

    /** String resource describing the state. [wirelessReady] distinguishes "in use by us" from "busy". */
    fun statusText(state: State, wirelessReady: Boolean): Int = when (state) {
        State.NOT_INSTALLED -> R.string.activation_shizuku_not_installed
        State.NOT_RUNNING -> R.string.activation_shizuku_not_running
        State.NEEDS_PERMISSION -> R.string.activation_shizuku_needs_permission
        State.PERMISSION_DENIED -> R.string.activation_shizuku_permission_denied
        State.UNSUPPORTED -> R.string.activation_shizuku_unsupported
        State.READY -> R.string.activation_shizuku_ready
        State.CONNECTING -> R.string.activation_shizuku_connecting
        State.CONNECTED -> R.string.activation_shizuku_connected
        State.FAILED -> R.string.activation_shizuku_failed
        State.IN_USE -> if (wirelessReady) R.string.activation_shizuku_in_use else R.string.activation_shizuku_busy
    }

    /** String resource for the main Shizuku button, or 0 for no button. */
    fun actionText(state: State, wirelessReady: Boolean, canRequestPermission: Boolean, hasManagerApp: Boolean): Int =
        when (state) {
            State.NOT_INSTALLED -> R.string.activation_shizuku_recheck
            State.NOT_RUNNING -> R.string.activation_shizuku_open
            State.PERMISSION_DENIED ->
                if (canRequestPermission) R.string.activation_shizuku_reauthorize else R.string.activation_shizuku_open
            State.UNSUPPORTED ->
                if (hasManagerApp) R.string.activation_shizuku_open else R.string.activation_shizuku_recheck
            State.NEEDS_PERMISSION -> R.string.activation_shizuku_authorize
            State.READY -> R.string.activation_shizuku_connect
            State.FAILED -> R.string.activation_shizuku_retry
            State.CONNECTED -> R.string.activation_disconnect
            State.IN_USE -> if (wirelessReady) R.string.activation_disconnect else 0
            State.CONNECTING -> 0
        }

    /** String resource for the secondary Shizuku button, or 0 for none. */
    fun secondaryActionText(state: State, canRequestPermission: Boolean, hasManagerApp: Boolean): Int =
        when (state) {
            State.NOT_RUNNING -> R.string.activation_shizuku_recheck
            State.PERMISSION_DENIED ->
                if (canRequestPermission) {
                    if (hasManagerApp) R.string.activation_shizuku_open_manager else 0
                } else {
                    R.string.activation_shizuku_recheck
                }
            State.FAILED -> if (hasManagerApp) R.string.activation_shizuku_open_manager else 0
            else -> 0
        }
}
