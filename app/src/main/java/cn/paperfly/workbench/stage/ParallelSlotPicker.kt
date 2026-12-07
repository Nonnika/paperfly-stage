package cn.paperfly.workbench.stage

import android.app.Activity
import android.app.Dialog
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.DialogRow
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import java.util.function.Consumer

/** Asks which of the four filled grid slots a newly opened app should replace. */
internal object ParallelSlotPicker {
    class Slot(@JvmField val cardId: String, @JvmField val title: String, @JvmField val number: Int)

    @JvmStatic
    fun show(activity: Activity, slots: List<Slot>, select: Consumer<String>, show: Consumer<Dialog>) {
        val dialog = WorkbenchDialog(
            activity,
            activity.getString(R.string.stage_slot_picker_title),
            activity.getString(R.string.stage_slot_picker_detail),
            440,
        )
        dialog.setComposeContent {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = activity.getString(R.string.stage_slot_picker_note),
                    color = FlatTheme.colors.inkMuted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                slots.forEach { slot ->
                    DialogRow(
                        icon = WorkbenchIcon.Kind.APPS,
                        label = activity.getString(R.string.stage_slot_row, slot.number, slot.title),
                        detail = activity.getString(R.string.stage_slot_row_detail),
                        danger = false,
                        onClick = { select.accept(slot.cardId) },
                    )
                }
            }
        }
        dialog.action(activity.getString(R.string.common_cancel), false) { dialog.dismiss() }
        show.accept(dialog)
    }
}
