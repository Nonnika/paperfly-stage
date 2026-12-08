package cn.paperfly.workbench.update.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cn.paperfly.workbench.BuildConfig
import cn.paperfly.workbench.update.UpdateClient
import cn.paperfly.workbench.update.UpdateRelease
import cn.paperfly.workbench.update.ui.SoftwareUpdateUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLException

/** One-shot requests the ViewModel cannot perform itself because they need an Activity. */
sealed interface UpdateEffect {
    /** Ask the system to let this app install packages. */
    object OpenInstallPermissionSettings : UpdateEffect

    /** Hand the verified APK to the system package installer. */
    data class LaunchInstaller(val apkUri: Uri) : UpdateEffect
}

/**
 * Drives the software-update screen: check → download → verify → install.
 *
 * The screen only renders [uiState], forwards button taps to [onPrimaryAction] and executes [effects].
 */
internal class SoftwareUpdateViewModel(application: Application) : AndroidViewModel(application) {

    private val usesGitHub = UpdateClient.usesGitHub()
    private val _uiState = MutableStateFlow(SoftwareUpdateUiState(github = usesGitHub))
    private val _effects = Channel<UpdateEffect>(Channel.BUFFERED)

    val uiState: StateFlow<SoftwareUpdateUiState> = _uiState.asStateFlow()
    val effects = _effects.receiveAsFlow()

    private var client: UpdateClient? = null
    private var release: UpdateRelease? = null
    private var downloadedApk: File? = null
    private var primaryAction: () -> Unit = {}
    private var job: Job? = null
    private var screenVisible = false
    private var waitingForInstallPermission = false

    private var isBusy = false
    private val checkingSource get() = if (usesGitHub) "连接 GitHub Releases" else "连接 NAS 更新中心"

    // region Screen lifecycle

    /** Called every time the user navigates to the update screen. Starts a fresh check. */
    fun onScreenOpened() {
        job?.cancel()
        isBusy = false
        client?.close()
        client = UpdateClient(getApplication())
        release = null
        downloadedApk = null
        waitingForInstallPermission = false
        _uiState.value = SoftwareUpdateUiState(detail = checkingSource, github = usesGitHub)
        checkForUpdate()
    }

    fun onScreenClosed() {
        job?.cancel()
        client?.close()
        client = null
    }

    fun onScreenResumed() {
        screenVisible = true
        if (waitingForInstallPermission) {
            waitingForInstallPermission = false
            if (canInstallPackages()) install()
        }
    }

    fun onScreenPaused() {
        screenVisible = false
    }

    // endregion

    // region User input

    fun onPrimaryAction() = primaryAction()

    fun onInstallerFinished(succeeded: Boolean) {
        if (succeeded) return
        showStatus("安装尚未完成", "更新包已保留，可以再次安装。")
    }

    // endregion

    // region Update flow

    private fun checkForUpdate() {
        val activeClient = client ?: return
        release = null
        downloadedApk = null
        _uiState.update { it.copy(notes = "", detail = checkingSource) }
        runStep("正在检查更新…", onError = "暂时无法检查更新", retry = ::checkForUpdate) {
            val found = withContext(Dispatchers.IO) { activeClient.check() }
            release = found
            if (found == null) {
                showStatus("已是最新版本", "当前版本 " + BuildConfig.VERSION_NAME)
                waitForUser("重新检查", ::checkForUpdate)
            } else {
                _uiState.update {
                    it.copy(
                        title = "发现新版本 " + found.version,
                        detail = String.format(Locale.CHINA, "安装包 %.1f MB", found.size / 1048576.0),
                        notes = found.notes,
                    )
                }
                waitForUser("下载并安装", ::download)
            }
        }
    }

    private fun download() {
        val selected = release ?: return
        val activeClient = client ?: return
        _uiState.update { it.copy(progress = 0f, detail = "准备下载…") }
        runStep("正在下载 " + selected.version, onError = "下载未完成", retry = ::download, indeterminate = false) {
            val file = withContext(Dispatchers.IO) {
                activeClient.download(selected) { bytes ->
                    val ratio = (bytes.toFloat() / selected.size.toFloat()).coerceIn(0f, 1f)
                    _uiState.update { it.copy(progress = ratio, detail = "已下载 ${(ratio * 100f).toInt()}%") }
                }
            }
            downloadedApk = file
            showStatus("更新包已就绪", "已完成完整性与应用签名核对")
            waitForUser("安装更新", ::install)
            if (screenVisible) install()
        }
    }

    private fun install() {
        val file = downloadedApk ?: return
        val selected = release ?: return
        if (isBusy) return
        if (!canInstallPackages()) {
            askForInstallPermission()
            return
        }
        val activeClient = client ?: return
        runStep("正在准备安装…", onError = "更新包不可安装", retry = ::download, onFailure = { downloadedApk = null }) {
            withContext(Dispatchers.IO) { activeClient.verify(file, selected) }
            waitForUser("再次安装", ::install)
            if (!screenVisible) {
                showStatus("更新包已就绪")
                return@runStep
            }
            val uri = Uri.parse("content://${getApplication<Application>().packageName}.updates/verified.apk")
            _effects.trySend(UpdateEffect.LaunchInstaller(uri))
            showStatus("请在系统页面完成安装", "安装完成后重新打开开放工作台。")
        }
    }

    private fun askForInstallPermission() {
        showStatus("允许安装工作台更新", "请在下一页允许“开放工作台”安装应用，返回后继续安装。")
        waitForUser("前往允许安装") {
            waitingForInstallPermission = true
            _effects.trySend(UpdateEffect.OpenInstallPermissionSettings)
        }
    }

    // endregion

    // region State helpers

    /** Runs one network step off the main thread while showing a progress state. */
    private fun runStep(
        message: String,
        onError: String,
        retry: () -> Unit,
        indeterminate: Boolean = true,
        onFailure: () -> Unit = {},
        block: suspend () -> Unit,
    ) {
        if (isBusy) return
        isBusy = true
        _uiState.update {
            it.copy(title = message, actionEnabled = false, showProgress = true, indeterminate = indeterminate)
        }
        job = viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                onFailure()
                showStatus(onError, describe(error))
                waitForUser("重试", retry)
            }
        }
    }

    private fun waitForUser(actionLabel: String, action: () -> Unit) {
        isBusy = false
        primaryAction = action
        _uiState.update { it.copy(actionEnabled = true, actionLabel = actionLabel, showProgress = false) }
    }

    private fun showStatus(title: String, detail: String? = null) {
        _uiState.update { it.copy(title = title, detail = detail ?: it.detail) }
    }

    private fun describe(error: Exception): String {
        val isNetworkError = error is ConnectException || error is SocketTimeoutException ||
            error is UnknownHostException || error is SSLException
        return when {
            isNetworkError && usesGitHub -> "无法连接 GitHub，请检查网络后重试。"
            isNetworkError -> "无法连接 NAS，请确认设备与 NAS 在同一网络后重试。"
            else -> error.message ?: "请稍后重试。"
        }
    }

    private fun canInstallPackages() = getApplication<Application>().packageManager.canRequestPackageInstalls()

    override fun onCleared() = onScreenClosed()

    // endregion
}
