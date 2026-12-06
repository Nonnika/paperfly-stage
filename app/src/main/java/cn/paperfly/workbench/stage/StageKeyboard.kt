package cn.paperfly.workbench.stage

import android.os.IBinder
import android.os.SystemClock
import android.view.KeyEvent
import cn.paperfly.workbench.IWorkbenchService

/** Tracks only keys explicitly forwarded by this host, so focus changes cannot strand modifiers. */
internal class StageKeyboard {
    private val held = HashMap<Int, HashMap<Int, KeyEvent>>()
    private val commands = HashSet<Int>()

    fun commandRelease(event: KeyEvent): Boolean =
        event.action == KeyEvent.ACTION_UP && commands.remove(event.keyCode)

    fun commandDown(event: KeyEvent) {
        commands.add(event.keyCode)
    }

    fun forward(service: IWorkbenchService?, session: IBinder?, display: Int, event: KeyEvent): Boolean {
        if (service == null || display < 0 || !InputPolicy.allowedKey(event.keyCode)) return false
        return try {
            service.liveKeyEvent(display, event, session)
            val keys = held.getOrPut(display) { HashMap() }
            if (event.action == KeyEvent.ACTION_DOWN) keys[event.keyCode] = KeyEvent(event)
            else keys.remove(event.keyCode)
            true
        } catch (ignored: Exception) {
            false
        }
    }

    fun release(service: IWorkbenchService?, session: IBinder?) {
        for ((display, keys) in held) {
            for (down in keys.values) {
                try {
                    service?.liveKeyEvent(
                        display,
                        KeyEvent(
                            down.downTime, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, down.keyCode,
                            0, 0, down.deviceId, down.scanCode, down.flags, down.source,
                        ),
                        session,
                    )
                } catch (ignored: Exception) {
                    // A dead Binder cannot receive the release; the held list is cleared below.
                }
            }
        }
        held.clear()
    }
}
