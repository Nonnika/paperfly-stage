package cn.paperfly.workbench.home.ui

import android.app.Activity
import android.app.Dialog
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.data.WorkspacePersistence
import cn.paperfly.workbench.home.data.WorkspaceLabels
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.stage.WorkspaceShortcuts
import cn.paperfly.workbench.ui.FlatIcon
import cn.paperfly.workbench.ui.FlatIconButton
import cn.paperfly.workbench.ui.FlatPrimaryButton
import cn.paperfly.workbench.ui.FlatTextField
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.ScallopCookieShape
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.ui.flatSpringPress
import cn.paperfly.workbench.ui.groupedItemShape
import java.util.function.Consumer

/**
 * Saved workspace sets: open one, rename it, overwrite it with the current desk, or delete it.
 */
internal class WorkspaceManagerDialog(
    private val activity: Activity,
    private val current: WorkspaceDefinition,
    private val show: Consumer<Dialog>,
    private val open: Consumer<WorkspaceDefinition>,
) {
    private val store = WorkspacePersistence.get(activity)

    @JvmOverloads
    fun display(onDone: Runnable? = null) {
        store.library({ library: WorkspaceLibrary ->
            if (activity.isFinishing) return@library
            val dialog = WorkbenchDialog(
                activity,
                activity.getString(R.string.home_sets_title),
                activity.getString(R.string.home_sets_panel_detail),
                500,
            )
            dialog.setComposeContent {
                SavedSetsBody(
                    library = library,
                    onNew = { dialog.runAfterDismiss { ApplicationSetEditor(activity, current.style, show) { display() }.display() } },
                    onSaveCurrent = {
                        dialog.runAfterDismiss {
                            name(activity.getString(R.string.home_sets_save_title), current.name) { value ->
                                store.saveAs(current, value, { toast(activity.getString(R.string.home_sets_saved)); display() }) { toast(it) }
                            }
                        }
                    },
                    onOpen = { definition ->
                        dialog.runAfterDismiss { store.activate(definition.id, { open.accept(it) }) { toast(it) } }
                    },
                    onManage = { definition -> dialog.runAfterDismiss { options(definition) } },
                    onBlank = {
                        dialog.runAfterDismiss {
                            val empty = WorkspaceDefinition(
                                WorkspaceDefinition.CURRENT_ID,
                                activity.getString(R.string.home_sets_blank_name),
                                emptyList(),
                                current.style,
                            )
                            store.saveCurrent(empty) { toast(it) }
                            open.accept(empty)
                        }
                    },
                )
            }
            dialog.action(activity.getString(R.string.common_done), false) { dialog.dismiss() }
            show.accept(dialog)
        }) { toast(it) }
    }

    private fun options(definition: WorkspaceDefinition) {
        val dialog = WorkbenchDialog(activity, definition.name, WorkspaceLabels.summary(activity, definition), 400)
        dialog.row(WorkbenchIcon.Kind.APPS, activity.getString(R.string.home_sets_open), null, false, false) {
            store.activate(definition.id, { open.accept(it) }) { toast(it) }
        }
        dialog.row(WorkbenchIcon.Kind.RENAME, activity.getString(R.string.home_sets_rename), null, true, false) {
            name(activity.getString(R.string.home_sets_rename), definition.name) { value ->
                store.rename(definition.id, value, {
                    WorkspaceShortcuts.rename(
                        activity,
                        WorkspaceDefinition(definition.id, value, definition.cards, definition.style),
                    )
                    display()
                }) { toast(it) }
            }
        }
        dialog.row(WorkbenchIcon.Kind.SAVE, activity.getString(R.string.home_sets_overwrite), null, true, false) {
            confirm(
                activity.getString(R.string.home_sets_overwrite_title),
                activity.getString(R.string.home_sets_overwrite_detail, definition.name),
                activity.getString(R.string.home_sets_overwrite),
                danger = false,
            ) {
                store.overwrite(definition.id, current, { toast(activity.getString(R.string.home_sets_overwritten)); display() }) { toast(it) }
            }
        }
        dialog.row(WorkbenchIcon.Kind.SHORTCUT, activity.getString(R.string.home_sets_pin), null, false, false) {
            WorkspaceShortcuts.pin(activity, definition)
        }
        dialog.divider()
        dialog.row(WorkbenchIcon.Kind.TRASH, activity.getString(R.string.home_sets_delete), null, false, true) {
            confirm(
                activity.getString(R.string.home_sets_delete_title),
                activity.getString(R.string.home_sets_delete_detail, definition.name),
                activity.getString(R.string.home_sets_delete),
                danger = true,
            ) {
                store.delete(definition.id, {
                    WorkspaceShortcuts.disable(activity, definition.id)
                    display()
                }) { toast(it) }
            }
        }
        show.accept(dialog)
    }

    private fun confirm(title: String, message: String, action: String, danger: Boolean, done: Runnable) {
        val dialog = WorkbenchDialog(activity, title, null, 400)
        dialog.setComposeContent {
            Text(
                text = message,
                color = FlatTheme.colors.inkMuted,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            )
        }
        dialog.action(activity.getString(R.string.common_cancel), false) { dialog.dismiss() }
        dialog.action(action, true) { dialog.runAfterDismiss(done) }
        show.accept(dialog)
    }

    private fun name(title: String, initial: String, done: Consumer<String>) {
        val dialog = WorkbenchDialog(activity, title, activity.getString(R.string.home_sets_name_detail), 400)
        dialog.setComposeContent {
            var value by remember { mutableStateOf(initial) }
            var error by remember { mutableStateOf<String?>(null) }
            FlatTextField(
                value = value,
                onValueChange = {
                    value = it
                    if (error != null) error = null
                },
                placeholder = activity.getString(R.string.home_sets_name_hint),
                error = error,
                imeAction = ImeAction.Done,
                modifier = Modifier.fillMaxWidth(),
            )
            dialog.setSaveHandler { commit ->
                val trimmed = value.trim()
                if (trimmed.isEmpty()) {
                    error = activity.getString(R.string.home_sets_need_name)
                    return@setSaveHandler
                }
                commit()
                done.accept(trimmed)
            }
        }
        dialog.action(activity.getString(R.string.common_cancel), false) { dialog.dismiss() }
        dialog.action(activity.getString(R.string.common_save), true) {}
        show.accept(dialog)
    }

    private fun toast(message: String) {
        if (!activity.isFinishing) Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
    }
}

/**
 * Body of the "saved sets" dialog: the two quick actions, the grouped list, and the blank-workspace entry.
 */
@Composable
private fun SavedSetsBody(
    library: WorkspaceLibrary,
    onNew: () -> Unit,
    onSaveCurrent: () -> Unit,
    onOpen: (WorkspaceDefinition) -> Unit,
    onManage: (WorkspaceDefinition) -> Unit,
    onBlank: () -> Unit,
) {
    val colors = FlatTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickCard(
                icon = WorkbenchIcon.Kind.PLUS,
                title = stringResource(R.string.home_sets_new),
                detail = stringResource(R.string.home_sets_new_detail),
                containerColor = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
                badgeColor = colors.surfaceContainerLowest.copy(alpha = 0.72f),
                onClick = onNew,
                modifier = Modifier.weight(1f),
            )
            QuickCard(
                icon = WorkbenchIcon.Kind.SAVE,
                title = stringResource(R.string.home_sets_save_current),
                detail = stringResource(R.string.home_sets_count, library.current.cards.sumOf { it.apps.size }),
                containerColor = colors.secondaryContainer,
                contentColor = colors.onSecondaryContainer,
                badgeColor = colors.surfaceContainerLowest.copy(alpha = 0.72f),
                onClick = onSaveCurrent,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.home_sets_saved_count, library.saved.size),
            color = colors.inkMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 4.dp),
        )
        Spacer(Modifier.height(8.dp))
        if (library.saved.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.surfaceContainerLow),
            ) {
                Text(
                    text = stringResource(R.string.home_sets_empty_panel),
                    color = colors.inkMuted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                library.saved.forEachIndexed { index, definition ->
                    val itemShape = groupedItemShape(index, library.saved.size, outerRadius = 22.dp, innerRadius = 6.dp)
                    SavedSetRow(
                        definition = definition,
                        count = WorkspaceLabels.apps(activity(), definition).size,
                        summary = WorkspaceLabels.summary(activity(), definition),
                        shape = itemShape,
                        onOpen = { onOpen(definition) },
                        onManage = { onManage(definition) },
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(colors.surfaceContainer)
                .flatSpringPress(pressedScale = 0.985f, role = Role.Button, onClick = onBlank)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(colors.tertiaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                FlatIcon(WorkbenchIcon.Kind.APPS, tint = colors.onTertiaryContainer, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.home_sets_blank),
                    color = colors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.home_sets_blank_detail),
                    color = colors.inkMuted,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun QuickCard(
    icon: WorkbenchIcon.Kind,
    title: String,
    detail: String,
    containerColor: Color,
    contentColor: Color,
    badgeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(containerColor)
            .flatSpringPress(pressedScale = 0.965f, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(ScallopCookieShape(lobes = 6, amplitudeFraction = 0.08f))
                    .background(badgeColor),
                contentAlignment = Alignment.Center,
            ) {
                FlatIcon(icon, tint = contentColor, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = title,
                color = contentColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = detail,
            color = contentColor.copy(alpha = 0.8f),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SavedSetRow(
    definition: WorkspaceDefinition,
    count: Int,
    summary: String,
    shape: RoundedCornerShape,
    onOpen: () -> Unit,
    onManage: () -> Unit,
) {
    val colors = FlatTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceContainerLow)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(colors.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            FlatIcon(WorkbenchIcon.Kind.COLLECTION, tint = colors.onPrimaryContainer, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = definition.name,
                    color = colors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.home_sets_count, count),
                    color = colors.onSecondaryContainer,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.secondaryContainer)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = summary,
                color = colors.inkMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        FlatPrimaryButton(
            text = stringResource(R.string.home_sets_open),
            onClick = onOpen,
            height = 36.dp,
            cornerRadius = 18.dp,
        )
        Spacer(Modifier.width(6.dp))
        FlatIconButton(
            kind = WorkbenchIcon.Kind.MORE,
            contentDescription = "管理 ${definition.name}",
            onClick = onManage,
            tint = colors.ink,
            containerColor = colors.surfaceContainerHigh,
            size = 36.dp,
            iconSize = 18.dp,
            cornerRadius = 18.dp,
        )
    }
}

/** The activity these composables belong to; only used for label lookups. */
@Composable
private fun activity(): android.app.Activity =
    androidx.compose.ui.platform.LocalContext.current as android.app.Activity
