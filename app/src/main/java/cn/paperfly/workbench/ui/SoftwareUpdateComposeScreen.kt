package cn.paperfly.workbench.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.BuildConfig
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.WorkbenchIcon
internal data class SoftwareUpdateUiState(
    val title: String = "正在检查更新…",
    val detail: String = "",
    val notes: String = "",
    val actionLabel: String = "检查更新",
    val actionEnabled: Boolean = false,
    val showProgress: Boolean = true,
    val indeterminate: Boolean = true,
    val progress: Float = 0f,
    val github: Boolean = false,
)

@Composable
internal fun SoftwareUpdateComposeScreen(
    state: SoftwareUpdateUiState,
    onBack: () -> Unit,
    onPrimaryAction: () -> Unit,
    onOpenGitHub: () -> Unit,
) {
    val c = FlatTheme.colors
    val context = LocalContext.current
    val logoDrawable = remember(context) { context.getDrawable(R.drawable.ic_workbench) }
    val scroll = rememberScrollState()
    val animatedProgress by animateFloatAsState(
        targetValue = state.progress.coerceIn(0f, 1f),
        animationSpec = tween(160),
        label = "updateProgress",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.canvas)
            .safeDrawingPadding()
            .verticalScroll(scroll)
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        FlatCard(
            modifier = Modifier
                .widthIn(max = 660.dp)
                .fillMaxWidth()
                .flatReveal(delayMillis = 0, offsetYDp = 12f),
            cornerRadius = 24.dp,
            backgroundColor = c.surface,
            borderColor = c.border,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 26.dp, vertical = 24.dp)
                    .animateContentSize(),
            ) {
                FlatSecondaryButton(
                    text = "返回主页",
                    onClick = onBack,
                    iconKind = WorkbenchIcon.Kind.BACK,
                    height = 44.dp,
                )
                Spacer(Modifier.height(22.dp))
                DrawableIcon(
                    drawable = logoDrawable,
                    contentDescription = null,
                    modifier = Modifier.size(68.dp),
                    cornerRadius = 18.dp,
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "软件更新",
                    color = c.ink,
                    fontSize = 27.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.5).sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "开放工作台 · 当前版本 ${BuildConfig.VERSION_NAME}",
                    color = c.inkMuted,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.height(26.dp))
                Text(
                    text = state.title,
                    color = c.ink,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = state.detail,
                    color = c.inkMuted,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                )
                AnimatedVisibility(visible = state.showProgress) {
                    Column {
                        Spacer(Modifier.height(16.dp))
                        if (state.indeterminate) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = c.accent,
                                trackColor = c.surfaceMuted,
                            )
                        } else {
                            LinearProgressIndicator(
                                progress = { animatedProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = c.accent,
                                trackColor = c.surfaceMuted,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                FlatPrimaryButton(
                    text = state.actionLabel,
                    onClick = onPrimaryAction,
                    enabled = state.actionEnabled,
                    modifier = Modifier.fillMaxWidth(),
                    height = 50.dp,
                )
                Spacer(Modifier.height(14.dp))
                val hint = if (state.github) {
                    "更新后按提示重新激活，应用组合和工作台设置会保留。"
                } else {
                    "连接到 NAS 所在网络即可更新。更新后按提示重新激活，应用组合和工作台设置会保留。"
                }
                Text(
                    text = hint,
                    color = c.inkMuted,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
                if (state.github) {
                    Spacer(Modifier.height(14.dp))
                    FlatSecondaryButton(
                        text = "查看 GitHub 发布页",
                        onClick = onOpenGitHub,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                AnimatedVisibility(visible = state.notes.isNotEmpty()) {
                    Column {
                        Spacer(Modifier.height(20.dp))
                        FlatCard(
                            cornerRadius = 14.dp,
                            backgroundColor = c.surfaceSubtle,
                            borderColor = c.border,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = state.notes,
                                color = c.ink,
                                fontSize = 14.sp,
                                lineHeight = 21.sp,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
