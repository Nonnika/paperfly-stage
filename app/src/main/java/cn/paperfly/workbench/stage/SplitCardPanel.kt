package cn.paperfly.workbench.stage

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.ui.DialogRow
import cn.paperfly.workbench.ui.FlatSecondaryButton
import cn.paperfly.workbench.ui.FlatSegmentedControl
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import java.util.function.BiConsumer
import java.util.function.IntConsumer
import kotlin.math.roundToInt

/** Group editing presentation; CardSession remains the only source of live group ownership. */
internal object SplitCardPanel {
    class Item(@JvmField val id: Int, @JvmField val name: String)

    @JvmStatic
    fun create(
        activity: Activity,
        card: WorkspaceCard,
        name: String,
        choices: List<Item>,
        split: Runnable,
        merge: IntConsumer,
        apply: BiConsumer<List<Float>, Int>,
    ): WorkbenchDialog {
        val dialog = WorkbenchDialog(
            activity,
            activity.getString(R.string.split_card_title),
            activity.getString(R.string.split_card_detail, name, card.apps.size),
            480,
        )
        dialog.setComposeContent {
            SplitCardBody(card, choices, split, merge, apply, dialog)
        }
        dialog.action(activity.getString(R.string.common_done), false) { dialog.dismiss() }
        dialog.action(activity.getString(R.string.split_card_apply), true) {}
        return dialog
    }

    @Composable
    private fun SplitCardBody(
        card: WorkspaceCard,
        choices: List<Item>,
        split: Runnable,
        merge: IntConsumer,
        apply: BiConsumer<List<Float>, Int>,
        dialog: WorkbenchDialog,
    ) {
        val colors = FlatTheme.colors
        val weights = remember { mutableStateListOf<Float>().apply { addAll(card.weights) } }
        var axis by remember { mutableIntStateOf(card.axis) }
        val proportionalText = weights.joinToString(" · ") { "${(it * 100).roundToInt()}%" }

        dialog.setSaveHandler { commit ->
            commit()
            apply.accept(weights.toList(), axis)
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.split_card_arrangement),
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )
            FlatSegmentedControl(
                options = listOf(
                    stringResource(R.string.split_card_auto),
                    stringResource(R.string.split_card_horizontal),
                    stringResource(R.string.split_card_vertical),
                ),
                selectedIndex = axis,
                onSelect = { axis = it },
            )
            Spacer(Modifier.height(18.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.primaryContainer)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    text = proportionalText,
                    color = colors.onPrimaryContainer,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            weights.forEachIndexed { index, weight ->
                Slider(
                    value = weight,
                    onValueChange = { weights[index] = it },
                    valueRange = 0.1f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.accent,
                        activeTrackColor = colors.accent,
                        inactiveTrackColor = colors.primaryContainer,
                    ),
                )
            }
            Text(
                text = stringResource(R.string.split_card_weights_hint),
                color = colors.inkMuted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            Spacer(Modifier.height(10.dp))
            FlatSecondaryButton(
                text = stringResource(R.string.split_card_equalize),
                onClick = {
                    val even = 1f / weights.size
                    for (i in weights.indices) weights[i] = even
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            DialogRow(
                icon = WorkbenchIcon.Kind.SPLIT,
                label = stringResource(R.string.split_card_detach),
                detail = stringResource(
                    if (card.apps.size > 1) R.string.split_card_detach_many else R.string.split_card_detach_one,
                ),
                danger = false,
                onClick = { dialog.runAfterDismiss(split) },
            )
            Text(
                text = stringResource(R.string.split_card_merge_section),
                color = colors.ink,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
            )
            if (choices.isEmpty()) {
                Text(
                    text = stringResource(R.string.split_card_merge_empty),
                    color = colors.inkMuted,
                    fontSize = 13.sp,
                )
            }
            choices.forEach { item ->
                DialogRow(
                    icon = WorkbenchIcon.Kind.PLUS,
                    label = item.name,
                    detail = stringResource(R.string.split_card_merge_detail),
                    danger = false,
                    onClick = { merge.accept(item.id) },
                )
            }
        }
    }
}
