package cn.paperfly.workbench.activation.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.DrawableIcon
import cn.paperfly.workbench.ui.ExpressiveLoadingIndicator
import cn.paperfly.workbench.ui.ExpressiveMotion
import cn.paperfly.workbench.ui.FlatCard
import cn.paperfly.workbench.ui.FlatPrimaryButton
import cn.paperfly.workbench.ui.FlatSecondaryButton
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.ScallopCookieShape
import cn.paperfly.workbench.ui.WorkbenchIcon

internal data class ActivationUiState(
    val ready: Boolean = false,
    val busy: Boolean = false,
    val nativeBusy: Boolean = false,
    val statusHeadline: String = "正在检查连接…",
    val statusDetail: String = "",
    val primaryLabel: String = "连接并继续",
    val shizukuVisible: Boolean = true,
    val shizukuPrioritized: Boolean = false,
    val shizukuBadge: String? = null,
    val shizukuBadgePositive: Boolean = false,
    val shizukuStatus: String = "",
    val shizukuActionLabel: String? = null,
    val shizukuPrimaryAction: Boolean = false,
    val shizukuSecondaryActionLabel: String? = null,
    val autoShizukuEnabled: Boolean = true,
    val rootSupported: Boolean = false,
    val rootVisibleButton: Boolean = true,
    val autoRootEnabled: Boolean = true,
    val showChargingGuide: Boolean = false,
    val advancedVisible: Boolean = false,
)

internal interface ActivationActions {
    fun home()
    fun cancel()
    fun primaryConnectOrEnter()
    fun requestPreparation()
    fun shizukuAction()
    fun shizukuSecondaryAction()
    fun setAutoShizuku(enabled: Boolean)
    fun rootActivate()
    fun setAutoRoot(enabled: Boolean)
    fun openSettings()
    fun toggleAdvanced()
    fun pair(portText: String, codeText: String): Boolean
    fun connectPort(portText: String)
    fun showLicenses()
}

@Composable
internal fun ActivationScreen(
    state: ActivationUiState,
    actions: ActivationActions,
) {
    val c = FlatTheme.colors
    val context = LocalContext.current
    val logoDrawable = remember(context) { context.getDrawable(R.drawable.ic_workbench) }
    val scroll = rememberScrollState()
    var pairingPort by rememberSaveable { mutableStateOf("") }
    var pairingCode by remember { mutableStateOf("") }
    var connectPort by rememberSaveable { mutableStateOf("") }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(c.canvas)
            .safeDrawingPadding()
            .verticalScroll(scroll),
        contentAlignment = Alignment.TopCenter,
    ) {
        val wide = maxWidth >= 760.dp
        Column(
            modifier = Modifier
                .widthIn(max = 980.dp)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FlatSecondaryButton(
                    text = "首页",
                    onClick = actions::home,
                    iconKind = WorkbenchIcon.Kind.BACK,
                    height = 46.dp,
                    cornerRadius = 23.dp,
                )
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(c.surfaceContainerHigh)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = "安全连接 · 仅限本机",
                        color = c.inkMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))

            val introBlock: @Composable (Modifier) -> Unit = { mod ->
                Column(modifier = mod) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(ScallopCookieShape(lobes = 8, amplitudeFraction = 0.085f))
                            .background(c.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        DrawableIcon(
                            drawable = logoDrawable,
                            contentDescription = null,
                            modifier = Modifier.size(44.dp),
                            cornerRadius = 14.dp,
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = "开启工作台",
                        color = c.ink,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.8).sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "在这台平板上完成一次安全连接，即可把多个应用放在一起使用。",
                        color = c.inkMuted,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                    )
                    Spacer(Modifier.height(22.dp))
                    ActivationStatusCard(state = state, onCancel = actions::cancel)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "配对信息仅保存在本机，不会上传。连接完成后即可进入工作台。",
                        color = c.inkMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                }
            }

            val actionsBlock: @Composable (Modifier) -> Unit = { mod ->
                Column(
                    modifier = mod.animateContentSize(ExpressiveMotion.defaultSpatial()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (state.shizukuVisible && state.shizukuPrioritized) {
                        ShizukuActivationCard(state = state, actions = actions)
                    }

                    FlatCard(
                        cornerRadius = 28.dp,
                        backgroundColor = c.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(24.dp)) {
                            Text(
                                text = "无线调试",
                                color = c.ink,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "之前连接过这台平板，直接继续即可。",
                                color = c.inkMuted,
                                fontSize = 14.sp,
                            )
                            Spacer(Modifier.height(18.dp))
                            FlatPrimaryButton(
                                text = state.primaryLabel,
                                onClick = actions::primaryConnectOrEnter,
                                enabled = !state.busy,
                                modifier = Modifier.fillMaxWidth(),
                                height = 52.dp,
                                cornerRadius = 26.dp,
                            )
                            Spacer(Modifier.height(10.dp))
                            FlatSecondaryButton(
                                text = "首次连接 / 重新配对",
                                onClick = actions::requestPreparation,
                                enabled = !state.busy,
                                modifier = Modifier.fillMaxWidth(),
                                height = 50.dp,
                                cornerRadius = 25.dp,
                            )
                        }
                    }

                    if (state.shizukuVisible && !state.shizukuPrioritized) {
                        ShizukuActivationCard(state = state, actions = actions)
                    }

                    if (state.rootSupported) {
                        FlatCard(
                            cornerRadius = 28.dp,
                            backgroundColor = c.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(24.dp)) {
                                Text(
                                    text = "Root 激活",
                                    color = c.ink,
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "设备已 Root 时，可通过 Root 管理器授权。",
                                    color = c.inkMuted,
                                    fontSize = 14.sp,
                                )
                                if (state.rootVisibleButton) {
                                    Spacer(Modifier.height(14.dp))
                                    FlatSecondaryButton(
                                        text = "使用 Root 直接激活",
                                        onClick = actions::rootActivate,
                                        enabled = !state.busy,
                                        modifier = Modifier.fillMaxWidth(),
                                        height = 50.dp,
                                        cornerRadius = 25.dp,
                                    )
                                }
                                Spacer(Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.activation_auto_root),
                                        color = c.ink,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Switch(
                                        checked = state.autoRootEnabled,
                                        onCheckedChange = actions::setAutoRoot,
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = c.onAccent,
                                            checkedTrackColor = c.accent,
                                            uncheckedThumbColor = c.borderStrong,
                                            uncheckedTrackColor = c.surfaceContainerHighest,
                                            uncheckedBorderColor = c.borderStrong,
                                        ),
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Root 激活成功后生效。服务断开时，打开 App 即可尝试恢复。",
                                    color = c.inkMuted,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    }

                    ActivationGuideCard(
                        ready = state.ready,
                        nativeBusy = state.nativeBusy,
                        showChargingGuide = state.showChargingGuide,
                        onOpenSettings = actions::openSettings,
                    )

                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(c.surfaceContainerHigh)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = actions::toggleAdvanced,
                            )
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (state.advancedVisible) "收起高级选项  ⌃" else "高级选项  ›",
                            color = c.accent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    AnimatedVisibility(visible = state.advancedVisible) {
                        FlatCard(
                            cornerRadius = 28.dp,
                            backgroundColor = c.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "仅在自动发现不可用时填写端口。手动配对时请分屏显示系统设置和本页，并保持配对弹窗打开。",
                                    color = c.inkMuted,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                )
                                FlatNumberField(
                                    value = pairingPort,
                                    onValueChange = { pairingPort = it },
                                    label = "配对端口（通常自动发现）",
                                )
                                FlatNumberField(
                                    value = pairingCode,
                                    onValueChange = { pairingCode = it },
                                    label = "6 位配对码",
                                    password = true,
                                )
                                FlatPrimaryButton(
                                    text = "配对并连接",
                                    onClick = {
                                        if (actions.pair(pairingPort, pairingCode)) {
                                            pairingCode = ""
                                        }
                                    },
                                    enabled = !state.busy,
                                    modifier = Modifier.fillMaxWidth(),
                                    height = 50.dp,
                                )
                                FlatNumberField(
                                    value = connectPort,
                                    onValueChange = { connectPort = it },
                                    label = "连接端口（不是配对端口）",
                                )
                                FlatSecondaryButton(
                                    text = "使用连接端口连接",
                                    onClick = { actions.connectPort(connectPort) },
                                    enabled = !state.busy,
                                    modifier = Modifier.fillMaxWidth(),
                                    height = 48.dp,
                                )
                                FlatSecondaryButton(
                                    text = "开源组件许可",
                                    onClick = actions::showLicenses,
                                    modifier = Modifier.fillMaxWidth(),
                                    height = 48.dp,
                                )
                            }
                        }
                    }
                }
            }

            if (wide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                ) {
                    introBlock(Modifier.weight(0.9f))
                    Spacer(Modifier.width(30.dp))
                    actionsBlock(Modifier.weight(1.1f))
                }
            } else {
                introBlock(Modifier.fillMaxWidth())
                Spacer(Modifier.height(22.dp))
                actionsBlock(Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun ShizukuActivationCard(
    state: ActivationUiState,
    actions: ActivationActions,
) {
    val c = FlatTheme.colors
    FlatCard(
        cornerRadius = 28.dp,
        backgroundColor = c.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(24.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.activation_shizuku_title),
                    color = c.ink,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (state.shizukuBadge != null) {
                    val badgeBg = when {
                        state.shizukuBadgePositive -> c.tertiaryContainer
                        state.shizukuPrimaryAction -> c.primaryContainer
                        else -> c.surfaceContainerHigh
                    }
                    val badgeInk = when {
                        state.shizukuBadgePositive -> c.onTertiaryContainer
                        state.shizukuPrimaryAction -> c.onPrimaryContainer
                        else -> c.inkMuted
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(badgeBg)
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = state.shizukuBadge,
                            color = badgeInk,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = state.shizukuStatus,
                color = c.inkMuted,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            if (state.shizukuActionLabel != null) {
                Spacer(Modifier.height(16.dp))
                if (state.shizukuPrimaryAction) {
                    FlatPrimaryButton(
                        text = state.shizukuActionLabel,
                        onClick = actions::shizukuAction,
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                        height = 52.dp,
                    )
                } else {
                    FlatSecondaryButton(
                        text = state.shizukuActionLabel,
                        onClick = actions::shizukuAction,
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                        height = 50.dp,
                    )
                }
            }
            if (state.shizukuSecondaryActionLabel != null) {
                Spacer(Modifier.height(10.dp))
                FlatSecondaryButton(
                    text = state.shizukuSecondaryActionLabel,
                    onClick = actions::shizukuSecondaryAction,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                    height = 48.dp,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.activation_shizuku_auto),
                    color = c.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = state.autoShizukuEnabled,
                    onCheckedChange = actions::setAutoShizuku,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = c.onAccent,
                        checkedTrackColor = c.accent,
                        uncheckedThumbColor = c.borderStrong,
                        uncheckedTrackColor = c.surfaceContainerHighest,
                        uncheckedBorderColor = c.borderStrong,
                    ),
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.activation_shizuku_auto_detail),
                color = c.inkMuted,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
        }
    }
}

@Composable
private fun ActivationStatusCard(
    state: ActivationUiState,
    onCancel: () -> Unit,
) {
    val c = FlatTheme.colors
    val cardBg by animateColorAsState(
        targetValue = when {
            state.ready -> c.tertiaryContainer
            state.busy -> c.secondaryContainer
            else -> c.surfaceContainerHigh
        },
        animationSpec = ExpressiveMotion.defaultEffects(),
        label = "activationBg",
    )
    val headlineColor = when {
        state.ready -> c.onTertiaryContainer
        state.busy -> c.onSecondaryContainer
        else -> c.ink
    }
    val dotColor by animateColorAsState(
        targetValue = when {
            state.ready -> c.tertiary
            state.busy -> c.accent
            else -> c.inkMuted
        },
        animationSpec = ExpressiveMotion.fastEffects(),
        label = "activationDot",
    )
    FlatCard(
        cornerRadius = 26.dp,
        backgroundColor = cardBg,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.busy) {
                    ExpressiveLoadingIndicator(
                        size = 26.dp,
                        color = c.accent,
                        containerColor = c.surfaceContainerLowest.copy(alpha = 0.65f),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = state.statusHeadline,
                    color = headlineColor,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (state.nativeBusy) {
                    Spacer(Modifier.width(8.dp))
                    FlatSecondaryButton(
                        text = "取消",
                        onClick = onCancel,
                        height = 40.dp,
                    )
                }
            }
            if (state.statusDetail.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = state.statusDetail,
                    color = if (state.ready) c.onTertiaryContainer.copy(alpha = 0.85f) else c.inkMuted,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(start = if (state.busy) 38.dp else 24.dp),
                )
            }
        }
    }
}

@Composable
private fun ActivationGuideCard(
    ready: Boolean,
    nativeBusy: Boolean,
    showChargingGuide: Boolean,
    onOpenSettings: () -> Unit,
) {
    val c = FlatTheme.colors
    val step1Color by animateColorAsState(
        targetValue = if (ready) c.tertiary else c.accent,
        animationSpec = ExpressiveMotion.fastEffects(),
        label = "step1",
    )
    val step2Color by animateColorAsState(
        targetValue = if (ready) c.tertiary else if (nativeBusy) c.accent else c.surfaceContainerHighest,
        animationSpec = ExpressiveMotion.fastEffects(),
        label = "step2",
    )
    val step3Color by animateColorAsState(
        targetValue = if (ready) c.tertiary else c.surfaceContainerHighest,
        animationSpec = ExpressiveMotion.fastEffects(),
        label = "step3",
    )
    FlatCard(
        cornerRadius = 28.dp,
        backgroundColor = c.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(22.dp)) {
            Text(
                text = "3 步完成首次连接",
                color = c.ink,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(step1Color),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(step2Color),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(step3Color),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "1. 在开发者选项中开启“无线调试”\n2. 选择“使用配对码配对”，保持弹窗打开\n3. 下拉通知，在激活通知中输入 6 位配对码",
                color = c.ink,
                fontSize = 14.sp,
                lineHeight = 22.sp,
            )
            if (showChargingGuide) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "荣耀 / 华为还需开启“仅充电模式下允许 ADB 调试”，避免拔线后调试服务停止。",
                    color = c.inkMuted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            }
            Spacer(Modifier.height(16.dp))
            FlatSecondaryButton(
                text = "打开无线调试设置",
                onClick = onOpenSettings,
                modifier = Modifier.fillMaxWidth(),
                height = 48.dp,
            )
        }
    }
}

@Composable
private fun FlatNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    password: Boolean = false,
) {
    val c = FlatTheme.colors
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        label = { Text(text = label, fontSize = 13.sp) },
        keyboardOptions = KeyboardOptions(
            keyboardType = if (password) KeyboardType.NumberPassword else KeyboardType.Number,
        ),
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        shape = RoundedCornerShape(20.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = c.accent,
            unfocusedBorderColor = Color.Transparent,
            focusedContainerColor = c.surfaceContainerLowest,
            unfocusedContainerColor = c.surfaceContainerHighest,
            focusedTextColor = c.ink,
            unfocusedTextColor = c.ink,
            focusedLabelColor = c.accent,
            unfocusedLabelColor = c.inkMuted,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
