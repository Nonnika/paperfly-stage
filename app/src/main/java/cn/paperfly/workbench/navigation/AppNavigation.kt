package cn.paperfly.workbench.navigation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import cn.paperfly.workbench.R
import cn.paperfly.workbench.activation.ui.ActivationScreen
import cn.paperfly.workbench.activation.viewmodel.ActivationEffect
import cn.paperfly.workbench.activation.viewmodel.ActivationViewModel
import cn.paperfly.workbench.bridge.Activation
import cn.paperfly.workbench.update.UpdateClient
import cn.paperfly.workbench.update.ui.SoftwareUpdateScreen
import cn.paperfly.workbench.update.viewmodel.SoftwareUpdateViewModel
import cn.paperfly.workbench.update.viewmodel.UpdateEffect

/** Every full-screen destination hosted by [cn.paperfly.workbench.MainActivity]. */
sealed interface AppScreen {
    object Home : AppScreen
    object Stage : AppScreen
    object SoftwareUpdate : AppScreen
    object Activation : AppScreen
}

/** Holds the current destination. Home is the root; every other screen returns to it on back. */
class AppNavigator : ViewModel() {
    var current: AppScreen by mutableStateOf(AppScreen.Home)
        private set

    fun open(screen: AppScreen) {
        current = screen
    }

    fun back() {
        current = AppScreen.Home
    }
}

/** Chooses which screen to draw for the navigator's current destination. */
@Composable
internal fun AppRoot(
    navigator: AppNavigator,
    updateViewModel: SoftwareUpdateViewModel,
    activationViewModel: ActivationViewModel,
    onCloseSubScreen: () -> Unit,
    onLeaveActivation: (enterWorkbench: Boolean) -> Unit,
    home: @Composable () -> Unit,
) {
    when (navigator.current) {
        // The workbench scene is a native view hosted by the Activity, so Compose leaves its frame
        // empty instead of drawing the home screen underneath it.
        AppScreen.Home -> home()
        AppScreen.Stage -> Unit
        AppScreen.SoftwareUpdate -> SoftwareUpdateRoute(updateViewModel, onBack = onCloseSubScreen)
        AppScreen.Activation -> ActivationRoute(activationViewModel, onBack = { onLeaveActivation(false) }, onLeave = onLeaveActivation)
    }
}

/** Connects [SoftwareUpdateViewModel] to the update screen and to the Activity-only system calls. */
@Composable
private fun SoftwareUpdateRoute(viewModel: SoftwareUpdateViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()

    val installerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        viewModel.onInstallerFinished(it.resultCode == android.app.Activity.RESULT_OK)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    DisposableEffect(viewModel) {
        onDispose(viewModel::onScreenClosed)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.onScreenResumed()
                Lifecycle.Event.ON_PAUSE -> viewModel.onScreenPaused()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onScreenPaused()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            try {
                when (effect) {
                    UpdateEffect.OpenInstallPermissionSettings -> permissionLauncher.launch(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
                    )
                    is UpdateEffect.LaunchInstaller -> installerLauncher.launch(
                        @Suppress("DEPRECATION")
                        Intent(Intent.ACTION_INSTALL_PACKAGE)
                            .setDataAndType(effect.apkUri, "application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            .putExtra(Intent.EXTRA_RETURN_RESULT, true),
                    )
                }
            } catch (error: RuntimeException) {
                Toast.makeText(context, "无法打开系统页面，请稍后重试", Toast.LENGTH_LONG).show()
            }
        }
    }

    BackHandler(onBack = onBack)
    SoftwareUpdateScreen(
        state = state,
        onBack = onBack,
        onPrimaryAction = viewModel::onPrimaryAction,
        onOpenGitHub = {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(UpdateClient.GITHUB_RELEASE_PAGE)))
            } catch (error: ActivityNotFoundException) {
                Toast.makeText(context, "请使用浏览器打开项目发布页", Toast.LENGTH_LONG).show()
            }
        },
    )
}

/** Connects [ActivationViewModel] to the wizard screen and to everything that needs an Activity. */
@Composable
private fun ActivationRoute(
    viewModel: ActivationViewModel,
    onBack: () -> Unit,
    onLeave: (enterWorkbench: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    var disconnectConfirmation by remember { mutableStateOf<(() -> Unit)?>(null) }
    var licenseText by remember { mutableStateOf<String?>(null) }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.onNotificationPermissionResult(it)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onScreenStarted()
                Lifecycle.Event.ON_RESUME -> viewModel.onScreenResumed()
                Lifecycle.Event.ON_PAUSE -> viewModel.onScreenPaused()
                Lifecycle.Event.ON_STOP -> viewModel.onScreenStopped()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onScreenPaused()
            viewModel.onScreenStopped()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is ActivationEffect.ShowToast -> Toast.makeText(context, effect.text, Toast.LENGTH_LONG).show()
                ActivationEffect.OpenWirelessDebuggingSettings -> openWirelessDebuggingSettings(context)
                is ActivationEffect.OpenShizukuManager -> openShizukuManager(context, effect.packageName)
                ActivationEffect.RequestNotificationPermission ->
                    notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                is ActivationEffect.ConfirmShizukuDisconnect -> disconnectConfirmation = effect.onConfirm
                is ActivationEffect.ShowLicenses -> licenseText = effect.text
                is ActivationEffect.LeaveScreen -> onLeave(effect.enterWorkbench)
            }
        }
    }

    BackHandler(onBack = onBack)
    ActivationScreen(state = state, actions = viewModel)

    disconnectConfirmation?.let { confirm ->
        AlertDialog(
            onDismissRequest = { disconnectConfirmation = null },
            title = { Text(stringResource(R.string.activation_disconnect_title)) },
            text = { Text(stringResource(R.string.activation_disconnect_detail)) },
            dismissButton = {
                TextButton(onClick = { disconnectConfirmation = null }) { Text(stringResource(android.R.string.cancel)) }
            },
            confirmButton = {
                TextButton(onClick = { disconnectConfirmation = null; confirm() }) {
                    Text(stringResource(R.string.activation_disconnect))
                }
            },
        )
    }
    licenseText?.let { notices ->
        AlertDialog(
            onDismissRequest = { licenseText = null },
            title = { Text("开源组件许可") },
            text = { Text(notices, fontSize = 12.sp, modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { licenseText = null }) { Text("完成") } },
        )
    }
}

private fun openShizukuManager(context: Context, packageName: String) {
    val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
    if (launchIntent != null) {
        try {
            context.startActivity(launchIntent)
            return
        } catch (unavailable: ActivityNotFoundException) {
        } catch (unavailable: SecurityException) {
        }
    }
    Toast.makeText(context, R.string.activation_shizuku_open_unavailable, Toast.LENGTH_LONG).show()
}

/** Tries the most specific Wireless debugging page first and falls back to broader settings pages. */
private fun openWirelessDebuggingSettings(context: Context) {
    val attempts = listOf(
        Intent("android.settings.WIRELESS_DEBUGGING_SETTINGS"),
        Intent().setClassName("com.android.settings", "com.android.settings.Settings\$WirelessDebuggingActivity"),
        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).putExtra(":settings:fragment_args_key", "toggle_adb_wireless"),
        Intent(Settings.ACTION_SETTINGS),
    )
    for (intent in attempts) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (unavailable: Exception) {
        }
    }
}
