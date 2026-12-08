package cn.paperfly.workbench.home.ui

import android.graphics.drawable.Drawable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.home.data.AppCatalog
import cn.paperfly.workbench.home.domain.AppListOrder
import cn.paperfly.workbench.ui.DrawableIcon
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatIconButton
import cn.paperfly.workbench.ui.FlatPrimaryButton
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.flatSpringPress
import kotlinx.coroutines.launch

internal class AppPickerUiState {
    var title by mutableStateOf("")
    var subtitle by mutableStateOf("")
    var choosing by mutableStateOf(false)
    var pinning by mutableStateOf(false)
    var folder by mutableStateOf(false)
    var bounded by mutableStateOf(true)
    var searchQuery by mutableStateOf("")
    var order by mutableStateOf(AppListOrder.Mode.RECENT)
    var filtered by mutableStateOf<List<AppCatalog.Entry>>(emptyList())
    var selectedByPackage by mutableStateOf<Map<String, AppPickerDialog.Item>>(emptyMap())
    var statusText by mutableStateOf("")
    var statusRetry by mutableStateOf(false)
    var emptyText by mutableStateOf("正在读取应用…")
    var emptyRetry by mutableStateOf(false)
    var hintText by mutableStateOf("")
    var showIndex by mutableStateOf(false)
    var sections by mutableStateOf<List<Pair<String, Int>>>(emptyList())
}

internal interface AppPickerActions {
    fun onDone()
    fun onSearchChange(query: String)
    fun onOrderChange(mode: AppListOrder.Mode)
    fun onTapApp(entry: AppCatalog.Entry)
    fun onRetryCatalog()
    fun loadIcon(component: String): Drawable?
    fun iconVersion(): Int
}

@Composable
internal fun AppPickerComposeScreen(
    state: AppPickerUiState,
    gridState: LazyGridState,
    actions: AppPickerActions,
) {
    val c = FlatTheme.colors
    val scope = rememberCoroutineScope()
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }

    val panelContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent)
                .padding(
                    horizontal = if (state.bounded) 22.dp else 28.dp,
                    vertical = if (state.bounded) 18.dp else 22.dp,
                ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.title,
                        color = c.ink,
                        fontSize = if (state.bounded) 24.sp else 28.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (state.subtitle.isNotEmpty()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = state.subtitle,
                            color = c.inkMuted,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                if (state.choosing) {
                    FlatPrimaryButton(
                        text = "选好了",
                        onClick = actions::onDone,
                        height = 44.dp,
                        cornerRadius = 22.dp,
                    )
                } else {
                    FlatIconButton(
                        kind = WorkbenchIcon.Kind.CLOSE,
                        contentDescription = "关闭",
                        onClick = actions::onDone,
                        tint = c.ink,
                        containerColor = c.surfaceContainerHigh,
                        size = 42.dp,
                        iconSize = 18.dp,
                        cornerRadius = 21.dp,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // M3 Expressive full-pill search + sort bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(if (searchFocused) c.surfaceContainerLowest else c.surfaceContainerHigh)
                        .then(
                            if (searchFocused) {
                                Modifier.border(2.dp, c.accent, CircleShape)
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FlatIcon(
                        kind = WorkbenchIcon.Kind.SEARCH,
                        tint = if (searchFocused) c.accent else c.inkMuted,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (state.searchQuery.isEmpty()) {
                            Text(
                                text = if (state.bounded) "搜索应用、拼音" else "搜索应用 · 支持拼音",
                                color = c.inkMuted,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = state.searchQuery,
                            onValueChange = actions::onSearchChange,
                            singleLine = true,
                            textStyle = TextStyle(color = c.ink, fontSize = 14.sp),
                            cursorBrush = SolidColor(c.accent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { searchFocused = it.isFocused },
                        )
                    }
                    if (state.searchQuery.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(c.surfaceContainerHighest)
                                .semantics { contentDescription = "清除搜索" }
                                .flatSpringPress(pressedScale = 0.90f, role = Role.Button) {
                                    actions.onSearchChange("")
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            FlatIcon(
                                kind = WorkbenchIcon.Kind.CLOSE,
                                tint = c.inkMuted,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }

                Spacer(Modifier.width(10.dp))
                Box {
                    val sortDesc = "应用排序，${state.order.label}"
                    Row(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(CircleShape)
                            .background(c.secondaryContainer)
                            .semantics { contentDescription = sortDesc }
                            .flatSpringPress(pressedScale = 0.96f, role = Role.Button) {
                                sortMenuExpanded = true
                            }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = state.order.label,
                            color = c.onSecondaryContainer,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Spacer(Modifier.width(6.dp))
                        FlatIcon(
                            kind = WorkbenchIcon.Kind.CHEVRON_DOWN,
                            tint = c.onSecondaryContainer,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false },
                        shape = RoundedCornerShape(20.dp),
                        containerColor = c.surfaceContainerHigh,
                    ) {
                        AppListOrder.Mode.entries.forEach { mode ->
                            val selected = mode == state.order
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = mode.label,
                                            color = if (selected) c.accent else c.ink,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (selected) {
                                            Spacer(Modifier.width(10.dp))
                                            FlatIcon(
                                                kind = WorkbenchIcon.Kind.CHECK,
                                                tint = c.accent,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    sortMenuExpanded = false
                                    actions.onOrderChange(mode)
                                },
                            )
                        }
                    }
                }
            }

            if (state.statusText.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = state.statusText,
                    color = if (state.statusRetry) c.accent else c.inkMuted,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .then(
                            if (state.statusRetry) {
                                Modifier.clickable { actions.onRetryCatalog() }
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }

            Spacer(Modifier.height(12.dp))

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (state.filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (state.emptyRetry) {
                                    Modifier.clickable { actions.onRetryCatalog() }
                                } else {
                                    Modifier
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = state.emptyText,
                            color = if (state.emptyRetry) c.accent else c.inkMuted,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                } else {
                    Row(modifier = Modifier.fillMaxSize()) {
                        val iconTick = actions.iconVersion()
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Adaptive(minSize = 86.dp),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        ) {
                            items(
                                items = state.filtered,
                                key = { it.component },
                                contentType = { "app" },
                            ) { entry ->
                                val selected = state.selectedByPackage[entry.packageName] != null
                                val icon = remember(entry.component, iconTick) {
                                    actions.loadIcon(entry.component)
                                }
                                val stateWord = when {
                                    !selected -> if (state.pinning) "固定应用" else if (state.choosing) "选择应用" else "添加应用"
                                    state.pinning -> "已固定"
                                    state.choosing -> "已选择"
                                    else -> "已加入"
                                }
                                val desc = "${entry.name}，$stateWord"
                                val highlightSelected = state.choosing && selected
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(20.dp))
                                        .then(
                                            if (highlightSelected) {
                                                Modifier.background(c.primaryContainer)
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .semantics { contentDescription = desc }
                                        .flatSpringPress(pressedScale = 0.91f, role = Role.Button) {
                                            actions.onTapApp(entry)
                                        }
                                        .padding(vertical = 10.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    DrawableIcon(
                                        drawable = icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(48.dp),
                                        cornerRadius = 14.dp,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        if (highlightSelected) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(c.accent),
                                            )
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        Text(
                                            text = entry.name,
                                            color = if (highlightSelected) c.onPrimaryContainer else c.ink,
                                            fontSize = 12.sp,
                                            fontWeight = if (highlightSelected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        }
                        if (state.showIndex && state.sections.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .width(24.dp)
                                    .fillMaxHeight()
                                    .padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                state.sections.forEach { (letter, pos) ->
                                    Text(
                                        text = letter,
                                        color = c.inkMuted,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .semantics { contentDescription = "跳转到 $letter" }
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                            ) {
                                                scope.launch { gridState.scrollToItem(pos) }
                                            }
                                            .padding(horizontal = 4.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (state.hintText.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = state.hintText,
                    color = c.inkMuted,
                    fontSize = 12.sp,
                )
            }
        }
    }

    if (state.bounded) {
        panelContent()
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 12.dp, horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = 900.dp)
                    .fillMaxSize(),
            ) {
                panelContent()
            }
        }
    }
}
