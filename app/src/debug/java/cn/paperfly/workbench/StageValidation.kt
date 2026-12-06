package cn.paperfly.workbench

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import cn.paperfly.workbench.bridge.ActivationHost
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import org.json.JSONObject

import androidx.activity.ComponentActivity

/** Offline device QA, armed only by a file in this debuggable app's private directory. No exported entry point. */
internal class StageValidation private constructor(private val activity: ComponentActivity) {
    private val main = Handler(Looper.getMainLooper())
    private val result = JSONObject()
    private val directory: File = File(activity.filesDir, "offline-validation").apply { mkdirs() }
    private val deadline = SystemClock.elapsedRealtime() + 28800000
    private var runId: String? = null
    private val bridgeObserver = Runnable {
        if (!ActivationHost.ready()) fail(IOException("Helper Binder died during offline validation"))
    }
    private var calculator: Any? = null
    private var clock: Any? = null
    private var original: Any? = null

    private fun field(target: Any, name: String): Any? {
        val f = target.javaClass.getDeclaredField(name)
        f.isAccessible = true
        return f.get(target)
    }

    private fun select(window: Any) {
        val m = ComponentActivity::class.java.getDeclaredMethod("select", window.javaClass)
        m.isAccessible = true
        m.invoke(activity, window)
    }

    private fun step(delay: Long, action: Checked) {
        main.postDelayed({
            try {
                action.run()
            } catch (error: Exception) {
                fail(error)
            }
        }, delay)
    }

    fun interface Checked {
        @Throws(Exception::class)
        fun run()
    }

    private fun poll() {
        try {
            val signal = File(activity.getExternalFilesDir(null), "offline-transports-off.json")
            if (signal.exists()) {
                val data = StringBuilder()
                BufferedReader(java.io.FileReader(signal)).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        data.append(line)
                        line = reader.readLine()
                    }
                }
                val state = JSONObject(data.toString())
                if (runId == state.optString("run_id")) {
                    for (key in arrayOf(
                        "usb_debugging", "wireless_debugging", "helper_pid",
                        "adbd_pid_after_8s", "at", "usb_connected", "condition",
                    )) {
                        result.put(key, state.get(key))
                    }
                    run()
                    return
                }
            }
            if (SystemClock.elapsedRealtime() > deadline) {
                fail(IOException("Timed out waiting for the offline validation signal"))
                return
            }
            main.postDelayed({ poll() }, 500)
        } catch (error: Exception) {
            fail(error)
        }
    }

    @Throws(Exception::class)
    private fun run() {
        result.put("started_at", System.currentTimeMillis())
            .put("binder_after_debug_off", ActivationHost.ready())
        if (!ActivationHost.ready()) throw IOException("Helper Binder died after debugging was disabled")
        @Suppress("UNCHECKED_CAST")
        val windows = field(activity, "windows") as List<Any>
        val slots = field(activity, "slots")!!
        val primary = slots.javaClass.getDeclaredMethod("primary").apply { isAccessible = true }
        val primaryId = primary.invoke(slots) as Int
        for (window in windows) {
            val component = field(window, "component") as String
            if (component.startsWith("com.hihonor.calculator/")) calculator = window
            if (component.startsWith("com.hihonor.deskclock/")) clock = window
            if (field(window, "id") as Int == primaryId) original = window
        }
        if (calculator == null || clock == null || original == null) {
            throw IOException("Required existing QA windows are not ready")
        }
        result.put("calculator_display", field(calculator!!, "display"))
            .put("clock_display", field(clock!!, "display"))
        select(calculator!!)
        step(900) {
            picture(calculator!!, "before")
            tap(.14f, .52f)
            step(180) {
                tap(.14f, .82f)
                step(180) {
                    tap(.86f, .82f)
                    step(180) {
                        tap(.14f, .82f)
                        step(180) {
                            tap(.86f, .93f)
                            step(500) {
                                picture(calculator!!, "after-input")
                                result.put("binder_after_input", ActivationHost.ready())
                                val back = ComponentActivity::class.java.getDeclaredMethod("sendBack")
                                back.isAccessible = true
                                back.invoke(activity)
                                step(800) {
                                    picture(calculator!!, "after-back")
                                    select(clock!!)
                                    step(900) {
                                        picture(clock!!, "clock-swapped")
                                        select(calculator!!)
                                        step(900) {
                                            tap(.14f, .52f)
                                            step(200) {
                                                select(original!!)
                                                step(900) {
                                                    result.put("binder_after_back_and_swap", ActivationHost.ready())
                                                        .put("completed_at", System.currentTimeMillis())
                                                        .put("phase", "complete")
                                                        .put("calculator_display_after", field(calculator!!, "display"))
                                                        .put("clock_display_after", field(clock!!, "display"))
                                                    save()
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Throws(Exception::class)
    private fun tap(x: Float, y: Float) {
        val window = calculator as View
        val width = field(calculator!!, "canvasWidth") as Int
        val height = field(calculator!!, "canvasHeight") as Int
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x * width, y * height, 0)
        window.dispatchTouchEvent(down)
        down.recycle()
        val up = MotionEvent.obtain(now, now + 35, MotionEvent.ACTION_UP, x * width, y * height, 0)
        window.dispatchTouchEvent(up)
        up.recycle()
    }

    @Throws(Exception::class)
    private fun picture(window: Any, name: String) {
        val bitmap = (field(window, "texture") as TextureView).getBitmap()
            ?: throw IOException("Missing live surface")
        try {
            FileOutputStream(File(directory, "$name.png")).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            bitmap.recycle()
        }
        result.put("${name}_frames", field(window, "frames"))
    }

    private fun fail(error: Exception) {
        try {
            result.put("phase", "failed").put("error", error.toString())
                .put("binder_at_failure", ActivationHost.ready())
            save()
        } catch (ignored: Exception) {
        }
    }

    @Throws(Exception::class)
    private fun save() {
        if (result.has("completed_at") || result.has("error")) {
            ActivationHost.unobserve(bridgeObserver)
            main.removeCallbacksAndMessages(null)
        }
        FileOutputStream(File(directory, "result.json")).use {
            it.write(result.toString(2).toByteArray(StandardCharsets.UTF_8))
        }
    }

    companion object {
        @JvmStatic
        fun attach(activity: ComponentActivity) {
            val arm = File(activity.filesDir, "offline-validation-pending")
            val id = try {
                BufferedReader(java.io.FileReader(arm)).use { it.readLine() }
            } catch (error: Exception) {
                return
            }
            if (id == null || !id.matches(Regex("[0-9a-f]{32}")) || !arm.delete()) return
            val validation = StageValidation(activity)
            validation.runId = id
            try {
                validation.result.put("phase", "waiting").put("run_id", id)
                validation.save()
            } catch (error: Exception) {
                validation.fail(error)
                return
            }
            ActivationHost.observe(validation.bridgeObserver)
            validation.poll()
        }
    }
}
