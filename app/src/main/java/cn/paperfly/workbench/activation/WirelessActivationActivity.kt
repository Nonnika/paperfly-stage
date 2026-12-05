package cn.paperfly.workbench.activation

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import cn.paperfly.workbench.ActivationHost
import cn.paperfly.workbench.MainActivity
import cn.paperfly.workbench.R
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.min
import kotlin.math.roundToInt

/** A task-oriented connection wizard; all pairing and service behavior stays in the activation model. */
class WirelessActivationActivity : Activity(), WirelessActivation.Listener {
    private var activation: WirelessActivation? = null
    private var rootActivation: RootActivation? = null
    private var shizukuActivation: ShizukuActivation? = null
    private val rootChanged = RootActivation.Listener { _ -> changed(activation!!.snapshot()) }
    private val shizukuChanged = Runnable { changed(activation!!.snapshot()) }
    private var statusHeadline: TextView? = null
    private var status: TextView? = null
    private var advancedToggle: TextView? = null
    private var statusDot: View? = null
    private var pairingPortField: EditText? = null
    private var codeField: EditText? = null
    private var connectPortField: EditText? = null
    private var prepareButton: Button? = null
    private var pairButton: Button? = null
    private var connectButton: Button? = null
    private var automaticConnect: Button? = null
    private var cancelButton: Button? = null
    private var rootConnect: Button? = null
    private var advanced: LinearLayout? = null
    private var launchSettingsAfterPermission = false
    private var resumed = false
    private var returnAfterActivation = false
    private var navigatingHome = false
    private var advancedVisible = false
    private var rootRequested = false
    private var shizukuCard: LinearLayout? = null
    private var shizukuStatus: TextView? = null
    private var shizukuAction: Button? = null
    private var shizukuRequested = false
    private var step1Bar: View? = null
    private var step2Bar: View? = null
    private var step3Bar: View? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        returnAfterActivation = (state != null && state.getBoolean(RETURN_AFTER_ACTIVATION)) ||
            intent.getBooleanExtra(RETURN_AFTER_ACTIVATION, false)
        rootRequested = state != null && state.getBoolean(ROOT_REQUESTED)
        rootActivation = RootActivation.get(this)
        shizukuRequested = state != null && state.getBoolean(SHIZUKU_REQUESTED)
        shizukuActivation = ShizukuActivation.get(this)
        advancedVisible = state != null && state.getBoolean(SHOW_ADVANCED)
        activation = WirelessActivation.get(this)
        window.statusBarColor = PAPER
        window.navigationBarColor = PAPER
        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.isVerticalScrollBarEnabled = false
        scroll.setBackgroundColor(PAPER)
        val outer = column()
        outer.gravity = Gravity.CENTER_HORIZONTAL
        scroll.addView(outer)
        val width = windowManager.currentWindowMetrics.bounds.width()
        val wide = width >= dp(760f)
        val box = column()
        box.setPadding(dp(24f), dp(16f), dp(24f), dp(28f))
        outer.addView(box, LinearLayout.LayoutParams(min(width, dp(980f)), -2))
        setContentView(scroll)

        val navigation = row()
        val back = button("‹  首页", false)
        back.setOnClickListener { home() }
        navigation.addView(back, LinearLayout.LayoutParams(-2, dp(48f)))
        val local = text("安全连接 · 仅限本机", 13, MUTED, false)
        local.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        navigation.addView(local, LinearLayout.LayoutParams(0, dp(48f), 1f))
        box.addView(navigation)

        val content = LinearLayout(this)
        content.orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        content.gravity = Gravity.TOP
        add(box, content, 20f)
        val intro = column()
        val actions = column()
        if (wide) {
            content.addView(intro, LinearLayout.LayoutParams(0, -2, .9f))
            val ap = LinearLayout.LayoutParams(0, -2, 1.1f)
            ap.leftMargin = dp(32f)
            content.addView(actions, ap)
        } else {
            content.addView(intro, LinearLayout.LayoutParams(-1, -2))
            content.addView(actions, LinearLayout.LayoutParams(-1, -2))
        }

        val mark = ImageView(this)
        mark.setImageResource(R.drawable.ic_workbench)
        intro.addView(mark, LinearLayout.LayoutParams(dp(64f), dp(64f)))
        add(intro, text("开启工作台", 32, INK, true), 20f)
        add(intro, text("在这台平板上完成一次安全连接，即可把多个应用放在一起使用。", 16, MUTED, false), 12f)
        val stateCard = card(ICE)
        stateCard.setPadding(dp(18f), dp(16f), dp(18f), dp(16f))
        val stateRow = row()
        val dot = View(this)
        val dotBackground = round(STEEL)
        dotBackground.shape = GradientDrawable.OVAL
        dot.background = dotBackground
        statusDot = dot
        stateRow.addView(dot, LinearLayout.LayoutParams(dp(10f), dp(10f)))
        val headline = text("正在检查连接…", 17, INK, true)
        val hp = LinearLayout.LayoutParams(0, -2, 1f)
        hp.leftMargin = dp(12f)
        stateRow.addView(headline, hp)
        statusHeadline = headline
        val cancel = button("取消", false)
        cancel.setOnClickListener {
            if (rootActivation!!.snapshot().busy) {
                rootActivation!!.cancel()
            } else {
                service(WirelessActivationService.CANCEL, null, 0)
            }
        }
        cancel.visibility = View.GONE
        stateRow.addView(cancel, LinearLayout.LayoutParams(dp(76f), dp(44f)))
        cancelButton = cancel
        stateCard.addView(stateRow)
        val statusText = text("", 14, MUTED, false)
        statusText.setPadding(dp(22f), dp(8f), 0, 0)
        stateCard.addView(statusText)
        status = statusText
        add(intro, stateCard, 24f)
        add(intro, text("配对信息仅保存在本机，不会上传。连接完成后即可进入工作台。", 13, MUTED, false), 18f)

        val connectCard = card(Color.WHITE)
        connectCard.setPadding(dp(22f), dp(22f), dp(22f), dp(22f))
        connectCard.addView(text("无线调试", 21, INK, true))
        add(connectCard, text("之前连接过这台平板，直接继续即可。", 14, MUTED, false), 8f)
        val automatic = button("连接并继续", true)
        automatic.setOnClickListener {
            if (ActivationPresentation.primaryAction(activation!!.snapshot().ready) ==
                ActivationPresentation.PrimaryAction.ENTER_WORKBENCH
            ) {
                enterWorkbench()
            } else {
                service(WirelessActivationService.CONNECT, null, 0)
            }
        }
        automaticConnect = automatic
        add(connectCard, automatic, 18f)
        val prepare = button("首次连接 / 重新配对", false)
        prepare.setOnClickListener { requestPreparation() }
        prepareButton = prepare
        add(connectCard, prepare, 10f)
        add(actions, connectCard, 0f)

        add(actions, makeShizukuCard(), 14f)
        if (RootActivation.supported()) add(actions, rootCard(), 14f)

        val guide = card(0xffeceef2.toInt())
        guide.setPadding(dp(20f), dp(18f), dp(20f), dp(18f))
        guide.addView(text("3 步完成首次连接", 17, INK, true))
        val steps = row()
        step1Bar = stepPill(STEEL)
        step2Bar = stepPill(0x2822252b)
        step3Bar = stepPill(0x2822252b)
        steps.addView(step1Bar, stepParams(false))
        steps.addView(step2Bar, stepParams(true))
        steps.addView(step3Bar, stepParams(true))
        add(guide, steps, 10f)
        add(guide, text("1. 在开发者选项中开启“无线调试”\n2. 选择“使用配对码配对”，保持弹窗打开\n3. 下拉通知，在激活通知中输入 6 位配对码", 14, INK, false), 12f)
        if (AdbPrerequisites.needsChargingGuide(Build.MANUFACTURER)) {
            add(guide, text("荣耀 / 华为还需开启“仅充电模式下允许 ADB 调试”，避免拔线后调试服务停止。", 13, MUTED, false), 12f)
        }
        val settingsButton = button("打开无线调试设置", false)
        settingsButton.setOnClickListener { openSettings() }
        add(guide, settingsButton, 12f)
        add(actions, guide, 14f)

        val toggle = text("高级选项  ›", 14, STEEL, true)
        toggle.gravity = Gravity.CENTER_VERTICAL
        toggle.setPadding(dp(4f), dp(14f), dp(4f), dp(14f))
        toggle.isFocusable = true
        toggle.background = touch(0, 12f)
        toggle.setOnClickListener { showAdvanced(!advancedVisible) }
        advancedToggle = toggle
        actions.addView(toggle)

        val advancedBox = column()
        advancedBox.setPadding(dp(16f), dp(4f), dp(16f), dp(16f))
        advancedBox.background = round(Color.WHITE)
        add(
            advancedBox,
            text("仅在自动发现不可用时填写端口。手动配对时请分屏显示系统设置和本页，并保持配对弹窗打开。", 13, MUTED, false),
            8f,
        )
        val pairPort = field(advancedBox, "配对端口（通常自动发现）", false)
        pairingPortField = pairPort
        val codeInput = field(advancedBox, "6 位配对码", true)
        codeInput.isSaveEnabled = false
        codeInput.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        codeField = codeInput
        val pair = button("配对并连接", true)
        pair.setOnClickListener {
            try {
                val port = PairingInput.port(pairPort.text.toString())
                val input = codeInput.text.toString()
                PairingInput.parse(input, port)
                codeInput.setText("")
                service(WirelessActivationService.PAIR, input, port)
            } catch (error: IllegalArgumentException) {
                Toast.makeText(this, error.message, Toast.LENGTH_LONG).show()
            }
        }
        pairButton = pair
        add(advancedBox, pair, 10f)
        val connectPort = field(advancedBox, "连接端口（不是配对端口）", false)
        connectPortField = connectPort
        val connect = button("使用连接端口连接", false)
        connect.setOnClickListener {
            try {
                service(WirelessActivationService.CONNECT, null, PairingInput.port(connectPort.text.toString()))
            } catch (error: IllegalArgumentException) {
                Toast.makeText(this, error.message, Toast.LENGTH_LONG).show()
            }
        }
        connectButton = connect
        add(advancedBox, connect, 10f)
        val licensesButton = button("开源组件许可", false)
        licensesButton.setOnClickListener { showLicenses() }
        add(advancedBox, licensesButton, 8f)
        advanced = advancedBox
        actions.addView(advancedBox)
        showAdvanced(advancedVisible)
    }

    private fun makeShizukuCard(): LinearLayout {
        val card = card(Color.WHITE)
        card.setPadding(dp(22f), dp(18f), dp(22f), dp(18f))
        card.addView(text(getString(R.string.activation_shizuku_title), 21, INK, true))
        val statusText = text("", 14, MUTED, false)
        statusText.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        add(card, statusText, 8f)
        shizukuStatus = statusText
        val action = button("", false)
        action.setOnClickListener { onShizukuAction(shizukuActivation!!.state()) }
        add(card, action, 10f)
        shizukuAction = action
        card.visibility = View.GONE
        shizukuCard = card
        return card
    }

    private fun onShizukuAction(state: ShizukuActivation.State) {
        when (state) {
            ShizukuActivation.State.NOT_RUNNING,
            ShizukuActivation.State.PERMISSION_DENIED,
            ShizukuActivation.State.UNSUPPORTED,
            -> openShizuku()
            ShizukuActivation.State.CONNECTED, ShizukuActivation.State.IN_USE -> {
                val current: IBinder = ActivationHost.connectedHelper() ?: return
                AlertDialog.Builder(this)
                    .setTitle(R.string.activation_disconnect_title)
                    .setMessage(R.string.activation_disconnect_detail)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.activation_disconnect) { _, _ ->
                        if (shizukuActivation!!.state() != state ||
                            ActivationHost.connectedHelper() !== current
                        ) {
                            return@setPositiveButton
                        }
                        shizukuRequested = false
                        rootRequested = false
                        returnAfterActivation = false
                        intent.removeExtra(RETURN_AFTER_ACTIVATION)
                        shizukuActivation!!.disconnect()
                    }.show()
            }
            ShizukuActivation.State.NEEDS_PERMISSION,
            ShizukuActivation.State.READY,
            ShizukuActivation.State.FAILED,
            -> {
                shizukuRequested = true
                rootRequested = false
                returnAfterActivation = false
                intent.removeExtra(RETURN_AFTER_ACTIVATION)
                shizukuActivation!!.activate()
                changed(activation!!.snapshot())
            }
            else -> {}
        }
    }

    private fun openShizuku() {
        val manager = packageManager.getLaunchIntentForPackage(ShizukuActivation.MANAGER_PACKAGE)
        if (manager != null) {
            try {
                startActivity(manager)
                return
            } catch (unavailable: ActivityNotFoundException) {
            } catch (unavailable: SecurityException) {
            }
        }
        Toast.makeText(this, R.string.activation_shizuku_open_unavailable, Toast.LENGTH_LONG).show()
    }

    private fun renderShizuku(state: ShizukuActivation.State, ready: Boolean, busy: Boolean) {
        val card = shizukuCard ?: return
        val statusText = shizukuStatus ?: return
        val action = shizukuAction ?: return
        card.visibility = if (state == ShizukuActivation.State.NOT_INSTALLED) View.GONE else View.VISIBLE
        if (state == ShizukuActivation.State.NOT_INSTALLED) return
        val detail = when (state) {
            ShizukuActivation.State.NOT_RUNNING -> R.string.activation_shizuku_not_running
            ShizukuActivation.State.NEEDS_PERMISSION -> R.string.activation_shizuku_needs_permission
            ShizukuActivation.State.PERMISSION_DENIED -> R.string.activation_shizuku_permission_denied
            ShizukuActivation.State.UNSUPPORTED -> R.string.activation_shizuku_unsupported
            ShizukuActivation.State.READY -> R.string.activation_shizuku_ready
            ShizukuActivation.State.CONNECTING -> R.string.activation_shizuku_connecting
            ShizukuActivation.State.CONNECTED -> R.string.activation_shizuku_connected
            ShizukuActivation.State.FAILED -> R.string.activation_shizuku_failed
            ShizukuActivation.State.IN_USE ->
                if (ready) R.string.activation_shizuku_in_use else R.string.activation_shizuku_busy
            ShizukuActivation.State.NOT_INSTALLED -> 0
        }
        val message = getString(detail)
        if (!TextUtils.equals(statusText.text, message)) statusText.text = message
        val actionText = when (state) {
            ShizukuActivation.State.NOT_RUNNING,
            ShizukuActivation.State.PERMISSION_DENIED,
            ShizukuActivation.State.UNSUPPORTED,
            -> R.string.activation_shizuku_open
            ShizukuActivation.State.NEEDS_PERMISSION -> R.string.activation_shizuku_authorize
            ShizukuActivation.State.READY -> R.string.activation_shizuku_connect
            ShizukuActivation.State.FAILED -> R.string.activation_shizuku_retry
            ShizukuActivation.State.CONNECTED -> R.string.activation_disconnect
            ShizukuActivation.State.IN_USE ->
                if (ready) R.string.activation_disconnect else 0
            else -> 0
        }
        action.visibility = if (actionText == 0) View.GONE else View.VISIBLE
        if (actionText != 0) action.setText(actionText)
        action.isEnabled = !busy
        action.alpha = if (busy) .45f else 1f
    }

    private fun rootCard(): LinearLayout {
        val card = card(Color.WHITE)
        card.setPadding(dp(22f), dp(18f), dp(22f), dp(18f))
        card.addView(text("Root 激活", 21, INK, true))
        add(card, text("设备已 Root 时，可通过 Root 管理器授权。", 14, MUTED, false), 8f)
        val connect = button("使用 Root 直接激活", false)
        connect.setOnClickListener {
            shizukuRequested = false
            rootRequested = true
            returnAfterActivation = false
            intent.removeExtra(RETURN_AFTER_ACTIVATION)
            if (!rootActivation!!.activate()) {
                rootRequested = false
                Toast.makeText(
                    this,
                    if (ActivationHost.ready()) "已有连接，可以进入工作台" else "已有激活操作正在处理，请稍候",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
        rootConnect = connect
        add(card, connect, 10f)
        val autoRoot = Switch(this)
        autoRoot.setText(R.string.activation_auto_root)
        autoRoot.setTextColor(INK)
        autoRoot.textSize = 14f
        autoRoot.minHeight = dp(48f)
        autoRoot.isChecked = rootActivation!!.autoEnabled()
        autoRoot.setOnCheckedChangeListener { _, enabled -> rootActivation!!.setAutoEnabled(enabled) }
        add(card, autoRoot, 4f)
        add(card, text("Root 激活成功后生效。服务断开时，打开 App 即可尝试恢复。", 13, MUTED, false), 3f)
        return card
    }

    private fun requestPreparation() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            launchSettingsAfterPermission = true
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 92)
        } else {
            prepare()
        }
    }

    private fun showAdvanced(show: Boolean) {
        advancedVisible = show
        advanced?.visibility = if (show) View.VISIBLE else View.GONE
        advancedToggle?.text = if (show) "收起高级选项  ⌃" else "高级选项  ›"
    }

    private fun home() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_SHOW_HOME, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
        finish()
    }

    private fun prepare() {
        service(WirelessActivationService.PREPARE, null, 0)
        openSettings()
    }

    private fun openSettings() {
        val direct = Intent("android.settings.WIRELESS_DEBUGGING_SETTINGS")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(direct)
        } catch (error: Exception) {
            try {
                startActivity(
                    Intent().setClassName("com.android.settings", "com.android.settings.Settings\$WirelessDebuggingActivity")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            } catch (unavailable: Exception) {
                try {
                    startActivity(
                        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                            .putExtra(":settings:fragment_args_key", "toggle_adb_wireless")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                } catch (e: Exception) {
                    startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
    }

    private fun service(action: String, code: String?, port: Int) {
        shizukuRequested = false
        rootRequested = false
        returnAfterActivation = WirelessActivationService.CANCEL != action
        intent.putExtra(RETURN_AFTER_ACTIVATION, returnAfterActivation)
        val service = Intent(this, WirelessActivationService::class.java).setAction(action).putExtra("port", port)
        if (code != null) service.putExtra("code", code)
        try {
            startForegroundService(service)
        } catch (error: RuntimeException) {
            Toast.makeText(this, "无法启动连接，请保持 App 在前台后重试", Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(request: Int, permissions: Array<String>, grants: IntArray) {
        super.onRequestPermissionsResult(request, permissions, grants)
        if (request == 92 && launchSettingsAfterPermission) {
            launchSettingsAfterPermission = false
            if (grants.isNotEmpty() && grants[0] == PackageManager.PERMISSION_GRANTED) {
                prepare()
            } else {
                showAdvanced(true)
                Toast.makeText(this, "通知未开启，可在高级选项中手动配对", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putBoolean(RETURN_AFTER_ACTIVATION, returnAfterActivation)
        out.putBoolean(SHOW_ADVANCED, advancedVisible)
        out.putBoolean(ROOT_REQUESTED, rootRequested)
        out.putBoolean(SHIZUKU_REQUESTED, shizukuRequested)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        returnAfterActivation = returnAfterActivation || intent.getBooleanExtra(RETURN_AFTER_ACTIVATION, false)
        changed(activation!!.snapshot())
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        changed(activation!!.snapshot())
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    private fun enterWorkbench() {
        if (navigatingHome) return
        navigatingHome = true
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }

    override fun onStart() {
        super.onStart()
        rootActivation!!.observe(rootChanged)
        shizukuActivation!!.addListener(shizukuChanged)
        activation!!.discover(this, true)
        activation!!.observe(this)
    }

    override fun onStop() {
        rootActivation!!.unobserve(rootChanged)
        shizukuActivation!!.removeListener(shizukuChanged)
        activation!!.unobserve(this)
        activation!!.discover(this, false)
        super.onStop()
    }

    override fun changed(state: WirelessActivation.Snapshot) {
        val root = rootActivation!!.snapshot()
        val shizuku = shizukuActivation!!.state()
        val shizukuBusy = shizuku == ShizukuActivation.State.CONNECTING
        val shizukuConnected = shizuku == ShizukuActivation.State.CONNECTED
        if (!shizukuBusy && !shizukuConnected) shizukuRequested = false
        val nativeBusy = state.busy || root.busy
        val busy = nativeBusy || shizukuBusy
        val ready = state.ready && !busy
        statusHeadline?.text = when {
            ready -> "连接已就绪"
            shizukuBusy -> "正在处理连接"
            nativeBusy -> "正在连接"
            else -> "还需要一次连接"
        }
        if (shizukuBusy || shizukuConnected) {
            status?.setText(R.string.activation_shizuku_method)
        } else {
            status?.text = if (root.busy || rootRequested && root.message.isNotEmpty()) root.message else state.message
        }
        status?.setTextColor(if (ready) 0xff168a56.toInt() else MUTED)
        (statusDot?.background as? GradientDrawable)?.setColor(
            if (ready) 0xff168a56.toInt() else if (busy) 0xffd99438.toInt() else 0xff8b96a6.toInt(),
        )
        step1Bar?.let { bar ->
            (bar.background as? GradientDrawable)?.setColor(if (ready) 0xff168a56.toInt() else STEEL)
            (step2Bar?.background as? GradientDrawable)?.setColor(
                if (ready) 0xff168a56.toInt() else if (nativeBusy) STEEL else 0x2822252b,
            )
            (step3Bar?.background as? GradientDrawable)?.setColor(if (ready) 0xff168a56.toInt() else 0x2822252b)
        }
        automaticConnect?.text = when {
            ready -> "进入工作台"
            busy -> "正在连接…"
            state.message.contains("未接受") || state.message.contains("失败") -> "重试连接"
            else -> "连接并继续"
        }
        for (b in listOfNotNull(prepareButton, pairButton, connectButton, automaticConnect)) {
            b.isEnabled = !busy
            b.alpha = if (busy) .45f else 1f
        }
        rootConnect?.let {
            it.visibility = if (state.ready) View.GONE else View.VISIBLE
            it.isEnabled = !busy
        }
        cancelButton?.visibility = if (nativeBusy) View.VISIBLE else View.GONE
        renderShizuku(shizuku, state.ready, busy)
        val completed = if (shizukuRequested) {
            shizukuConnected
        } else if (rootRequested) {
            root.successful && ActivationHost.rootReady()
        } else {
            returnAfterActivation
        }
        if (resumed && ready && completed) enterWorkbench()
    }

    private fun showLicenses() {
        try {
            val licenses = readNotice("third_party_notices.txt") + "\n\n" + readNotice("licenses/Shizuku-MIT.txt")
            val notice = text(licenses, 12, INK, false)
            notice.setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
            val view = ScrollView(this)
            view.addView(notice)
            AlertDialog.Builder(this).setTitle("开源组件许可").setView(view)
                .setPositiveButton("完成", null).show()
        } catch (error: Exception) {
            Toast.makeText(this, "无法读取组件许可", Toast.LENGTH_SHORT).show()
        }
    }

    @Throws(IOException::class)
    private fun readNotice(path: String): String {
        assets.open(path).use { input ->
            val bytes = ByteArrayOutputStream()
            val buffer = ByteArray(2048)
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                bytes.write(buffer, 0, count)
            }
            return bytes.toString("UTF-8")
        }
    }

    private fun column(): LinearLayout {
        val v = LinearLayout(this)
        v.orientation = LinearLayout.VERTICAL
        return v
    }

    private fun row(): LinearLayout {
        val v = LinearLayout(this)
        v.gravity = Gravity.CENTER_VERTICAL
        return v
    }

    private fun card(color: Int): LinearLayout {
        val v = column()
        v.background = round(color)
        return v
    }

    private fun text(value: String, sp: Int, color: Int, medium: Boolean): TextView {
        val v = TextView(this)
        v.text = value
        v.textSize = sp.toFloat()
        v.setTextColor(color)
        v.includeFontPadding = false
        v.setLineSpacing(dp(4f).toFloat(), 1f)
        if (medium) v.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        return v
    }

    private fun button(value: String, primary: Boolean): Button {
        val b = Button(this)
        b.text = value
        b.textSize = 15f
        b.isAllCaps = false
        b.includeFontPadding = false
        b.gravity = Gravity.CENTER
        b.setTextColor(if (primary) Color.WHITE else STEEL)
        b.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        b.setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
        b.minHeight = dp(50f)
        b.minimumHeight = dp(50f)
        b.minWidth = 0
        b.minimumWidth = 0
        b.stateListAnimator = null
        b.background = touch(if (primary) STEEL else Color.WHITE, 15f)
        return b
    }

    private fun round(color: Int): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(color)
        d.cornerRadius = dp(18f).toFloat()
        return d
    }

    private fun touch(color: Int, radius: Float): RippleDrawable {
        val shape = round(color)
        shape.cornerRadius = dp(radius).toFloat()
        val mask = round(Color.WHITE)
        mask.cornerRadius = dp(radius).toFloat()
        return RippleDrawable(ColorStateList.valueOf(0x18425c7c), shape, mask)
    }

    private fun field(parent: LinearLayout, hint: String, password: Boolean): EditText {
        val v = EditText(this)
        v.hint = hint
        v.setHintTextColor(MUTED)
        v.isSingleLine = true
        v.setTextColor(INK)
        v.textSize = 15f
        v.setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
        v.background = round(0xffeef1f5.toInt())
        v.inputType = InputType.TYPE_CLASS_NUMBER or
            (if (password) InputType.TYPE_NUMBER_VARIATION_PASSWORD else 0)
        add(parent, v, 10f)
        return v
    }

    private fun add(parent: LinearLayout, child: View, top: Float) {
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.topMargin = dp(top)
        parent.addView(child, lp)
    }

    private fun stepPill(color: Int): View {
        val v = View(this)
        v.background = round(color)
        return v
    }

    private fun stepParams(gap: Boolean): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(0, dp(4f), 1f)
        if (gap) lp.leftMargin = dp(6f)
        return lp
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        const val RETURN_AFTER_ACTIVATION = "return_after_activation"
        private const val SHOW_ADVANCED = "show_advanced"
        private const val ROOT_REQUESTED = "root_requested"
        private const val SHIZUKU_REQUESTED = "shizuku_requested"
        private const val PAPER = 0xfff4f5f7.toInt()
        private const val INK = 0xff14161a.toInt()
        private const val MUTED = 0xff606670.toInt()
        private const val STEEL = 0xff22252b.toInt()
        private const val ICE = 0xffeaecf0.toInt()
    }
}
