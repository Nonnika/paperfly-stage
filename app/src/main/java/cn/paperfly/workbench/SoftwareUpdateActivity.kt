package cn.paperfly.workbench

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import cn.paperfly.workbench.update.UpdateClient
import cn.paperfly.workbench.update.UpdateRelease
import java.io.File
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.Executors
import javax.net.ssl.SSLException
import kotlin.math.max
import kotlin.math.min

/** Foreground update flow, separate from activation, workspace storage and shell permissions. */
class SoftwareUpdateActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var client: UpdateClient? = null
    private val github = UpdateClient.usesGitHub()
    private var release: UpdateRelease? = null
    private var downloaded: File? = null
    private lateinit var box: LinearLayout
    private lateinit var title: TextView
    private lateinit var detail: TextView
    private lateinit var notes: TextView
    private lateinit var progress: ProgressBar
    private lateinit var action: Button
    private var busy = false
    private var closed = false
    private var resumed = false
    private var awaitingPermission = false

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        client = UpdateClient(this)
        window.statusBarColor = HomeScreen.PAPER
        window.navigationBarColor = HomeScreen.PAPER
        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.setBackgroundColor(HomeScreen.PAPER)
        val outer = WorkbenchUi.column(this)
        outer.gravity = Gravity.CENTER
        outer.setPadding(dp(20f), dp(24f), dp(20f), dp(24f))
        scroll.addView(outer)
        box = WorkbenchUi.column(this)
        box.setPadding(dp(28f), dp(24f), dp(28f), dp(28f))
        box.background = WorkbenchUi.shape(this, 0xffffffff.toInt(), 24f)
        outer.addView(box, LinearLayout.LayoutParams(-1, -2))
        val back = button("返回主页", false)
        back.setOnClickListener { finish() }
        box.addView(back, LinearLayout.LayoutParams(-2, dp(48f)))
        space(24)
        val icon = ImageView(this)
        icon.setImageResource(R.drawable.ic_workbench)
        box.addView(icon, LinearLayout.LayoutParams(dp(72f), dp(72f)))
        space(20)
        box.addView(WorkbenchUi.text(this, "软件更新", 28, INK))
        space(10)
        box.addView(WorkbenchUi.text(this, "开放工作台 · 当前版本 " + BuildConfig.VERSION_NAME, 14, MUTED))
        space(28)
        title = WorkbenchUi.text(this, "正在检查更新…", 20, INK)
        box.addView(title)
        space(10)
        detail = WorkbenchUi.text(this, checkingSource(), 14, MUTED)
        detail.setLineSpacing(dp(3f).toFloat(), 1f)
        box.addView(detail)
        space(16)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progress.max = 100
        progress.visibility = View.GONE
        box.addView(progress, LinearLayout.LayoutParams(-1, dp(6f)))
        space(20)
        action = button("检查更新", true)
        box.addView(action, LinearLayout.LayoutParams(-1, dp(52f)))
        space(16)
        val hint = if (github) {
            "更新后按提示重新激活，应用组合和工作台设置会保留。"
        } else {
            "连接到 NAS 所在网络即可更新。更新后按提示重新激活，应用组合和工作台设置会保留。"
        }
        box.addView(WorkbenchUi.text(this, hint, 12, MUTED))
        if (github) {
            space(16)
            val releases = button("查看 GitHub 发布页", false)
            releases.setOnClickListener { openGitHub() }
            box.addView(releases, LinearLayout.LayoutParams(-1, dp(48f)))
        }
        notes = WorkbenchUi.text(this, "", 15, INK)
        notes.setLineSpacing(dp(4f).toFloat(), 1f)
        notes.setPadding(0, dp(20f), 0, 0)
        notes.visibility = View.GONE
        box.addView(notes)
        setContentView(scroll)
        fit()
        check()
    }

    private fun fit() {
        val lp = box.layoutParams
        lp.width = max(
            dp(240f),
            min(dp(660f), windowManager.currentWindowMetrics.bounds.width() - dp(40f)),
        )
        box.layoutParams = lp
    }

    override fun onConfigurationChanged(config: Configuration) {
        super.onConfigurationChanged(config)
        fit()
    }

    private fun button(text: String, primary: Boolean): Button {
        val b = WorkbenchUi.button(this, text, primary)
        b.setTextColor(if (primary) 0xffffffff.toInt() else INK)
        b.background = WorkbenchUi.touch(this, if (primary) 0xff4c607a.toInt() else 0xffe9edf3.toInt(), 14f)
        return b
    }

    private fun dp(value: Float): Int = WorkbenchUi.dp(this, value)

    private fun space(size: Int) {
        WorkbenchUi.space(box, size)
    }

    private fun idle(label: String, next: Runnable) {
        busy = false
        action.isEnabled = true
        action.text = label
        action.setOnClickListener { next.run() }
        progress.visibility = View.GONE
    }

    private fun working(message: String) {
        busy = true
        title.text = message
        action.isEnabled = false
        progress.visibility = View.VISIBLE
        progress.isIndeterminate = true
    }

    private fun checkingSource(): String =
        if (github) "连接 GitHub Releases" else "连接 NAS 更新中心"

    private fun openGitHub() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(UpdateClient.GITHUB_RELEASE_PAGE)))
        } catch (error: ActivityNotFoundException) {
            Toast.makeText(this, "请使用浏览器打开项目发布页", Toast.LENGTH_LONG).show()
        }
    }

    private fun check() {
        if (busy || closed) return
        release = null
        downloaded = null
        notes.text = ""
        notes.visibility = View.GONE
        working("正在检查更新…")
        detail.text = checkingSource()
        val activeClient = client ?: return
        worker.execute {
            try {
                val found = activeClient.check()
                main.post {
                    if (closed) return@post
                    release = found
                    if (found == null) {
                        title.text = "已是最新版本"
                        detail.text = "当前版本 " + BuildConfig.VERSION_NAME
                        idle("重新检查") { check() }
                    } else {
                        title.text = "发现新版本 " + found.version
                        detail.text = String.format(Locale.CHINA, "安装包 %.1f MB", found.size / 1048576.0)
                        notes.text = found.notes
                        notes.visibility = if (found.notes.isEmpty()) View.GONE else View.VISIBLE
                        idle("下载并安装") { download() }
                    }
                }
            } catch (error: Exception) {
                error("暂时无法检查更新", error) { check() }
            }
        }
    }

    private fun download() {
        val selected = release ?: return
        if (busy || closed) return
        val activeClient = client ?: return
        working("正在下载 " + selected.version)
        progress.isIndeterminate = false
        progress.progress = 0
        worker.execute {
            try {
                val file = activeClient.download(selected) { bytes ->
                    main.post {
                        if (!closed) {
                            val percent = (bytes * 100 / selected.size).toInt()
                            progress.progress = percent
                            detail.text = "已下载 $percent%"
                        }
                    }
                }
                main.post {
                    if (closed) return@post
                    downloaded = file
                    title.text = "更新包已就绪"
                    detail.text = "已完成完整性与应用签名核对"
                    idle("安装更新") { install() }
                    if (resumed) install()
                }
            } catch (error: Exception) {
                error("下载未完成", error) { download() }
            }
        }
    }

    private fun install() {
        val file = downloaded ?: return
        val selected = release ?: return
        if (busy || closed) return
        if (!packageManager.canRequestPackageInstalls()) {
            title.text = "允许安装工作台更新"
            detail.text = "请在下一页允许“开放工作台”安装应用，返回后继续安装。"
            idle("前往允许安装") {
                awaitingPermission = true
                try {
                    startActivityForResult(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:$packageName"),
                        ),
                        41,
                    )
                } catch (error: RuntimeException) {
                    awaitingPermission = false
                    title.text = "无法打开安装设置"
                    detail.text = "可在系统设置中允许开放工作台安装应用后重试。"
                    idle("重试安装") { install() }
                }
            }
            return
        }
        val activeClient = client ?: return
        working("正在准备安装…")
        worker.execute {
            try {
                activeClient.verify(file, selected)
                main.post {
                    if (closed) return@post
                    idle("再次安装") { install() }
                    if (!resumed) {
                        title.text = "更新包已就绪"
                        return@post
                    }
                    try {
                        val uri = Uri.parse("content://$packageName.updates/verified.apk")
                        val intent = Intent(Intent.ACTION_INSTALL_PACKAGE)
                            .setDataAndType(uri, "application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            .putExtra(Intent.EXTRA_RETURN_RESULT, true)
                        startActivityForResult(intent, 42)
                        title.text = "请在系统页面完成安装"
                        detail.text = "安装完成后重新打开开放工作台。"
                    } catch (error: RuntimeException) {
                        title.text = "无法打开系统安装程序"
                        detail.text = "请稍后重试安装。"
                    }
                }
            } catch (error: Exception) {
                downloaded = null
                error("更新包不可安装", error) { download() }
            }
        }
    }

    private fun error(heading: String, error: Exception, retry: Runnable) {
        main.post {
            if (closed) return@post
            title.text = heading
            val network = error is ConnectException || error is SocketTimeoutException ||
                error is UnknownHostException || error is SSLException
            var message = error.message
            if (network) {
                message = if (github) {
                    "无法连接 GitHub，请检查网络后重试。"
                } else {
                    "无法连接 NAS，请确认设备与 NAS 在同一网络后重试。"
                }
            }
            detail.text = message ?: "请稍后重试。"
            idle("重试", retry)
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (awaitingPermission) {
            awaitingPermission = false
            if (packageManager.canRequestPackageInstalls()) install()
        }
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == 42 && result != RESULT_OK) {
            title.text = "安装尚未完成"
            detail.text = "更新包已保留，可以再次安装。"
        }
    }

    override fun onDestroy() {
        closed = true
        client?.close()
        worker.shutdownNow()
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private companion object {
        private val INK = 0xff24282f.toInt()
        private val MUTED = 0xff6f747c.toInt()
    }
}
