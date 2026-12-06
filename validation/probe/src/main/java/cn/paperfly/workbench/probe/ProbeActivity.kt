package cn.paperfly.workbench.probe

import android.app.Activity
import android.content.ClipData
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.DragEvent
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.util.UUID

/** Disposable, account-free validation fixture. Never a dependency of the Workbench APK. */
class ProbeActivity : Activity() {
    private var taps = 0
    private var ticks = 0
    private val handler = Handler(Looper.getMainLooper())
    private val identity = UUID.randomUUID().toString().substring(0, 8)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(24, 24, 24, 24)
        root.setBackgroundColor(Color.rgb(236, 246, 246))
        setContentView(root)

        val heading = TextView(this)
        heading.textSize = 24f
        heading.text = "验证窗口 $identity · task $taskId"
        root.addView(heading)

        val counter = TextView(this)
        counter.textSize = 22f
        root.addView(counter)

        val tap = Button(this)
        tap.text = "计数 +1"
        tap.setOnClickListener {
            taps++
            counter.text = "点击 $taps · 帧心跳 $ticks"
        }
        root.addView(tap, LinearLayout.LayoutParams(-1, 90))

        val editor = EditText(this)
        editor.setSingleLine()
        editor.hint = "键盘输入验证"
        editor.contentDescription = "验证输入框"
        root.addView(editor, LinearLayout.LayoutParams(-1, 100))

        val drag = TextView(this)
        drag.text = "长按拖动：WorkBench drag payload"
        drag.textSize = 20f
        drag.gravity = Gravity.CENTER
        drag.setBackgroundColor(0xffb5dfe4.toInt())
        root.addView(drag, LinearLayout.LayoutParams(-1, 120))
        drag.setOnLongClickListener { v ->
            val started = v.startDragAndDrop(
                ClipData.newPlainText("Workbench validation", "WorkBench drag payload"),
                View.DragShadowBuilder(v),
                null,
                View.DRAG_FLAG_GLOBAL,
            )
            Log.i("WorkbenchProbe", "DRAG_START $started task=$taskId")
            started
        }

        val drop = TextView(this)
        drop.text = "拖放接收区"
        drop.textSize = 22f
        drop.gravity = Gravity.CENTER
        drop.setBackgroundColor(0xffd5e4c5.toInt())
        root.addView(drop, LinearLayout.LayoutParams(-1, 0, 1f))
        drop.setOnDragListener { _, event ->
            Log.i("WorkbenchProbe", "DRAG event=${event.action} task=$taskId")
            if (event.action == DragEvent.ACTION_DROP) {
                drop.text = "已收到：${event.clipData.getItemAt(0).coerceToText(this)}"
                Log.i("WorkbenchProbe", "DROP_SUCCESS task=$taskId")
            }
            true
        }

        handler.post(object : Runnable {
            override fun run() {
                counter.text = "点击 $taps · 帧心跳 ${++ticks}"
                handler.postDelayed(this, 1000)
            }
        })
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
