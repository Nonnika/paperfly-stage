package cn.paperfly.workbench.stage

import android.app.Activity
import android.graphics.drawable.Drawable
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.DrawableIcon
import cn.paperfly.workbench.ui.FlatSecondaryButton
import cn.paperfly.workbench.ui.FlatTheme
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon

/** On-demand actions for the two windows adjacent to a divider; no persistent canvas controls. */
internal object SplitWindowMenu {
    class Item(
        @JvmField val name: String,
        @JvmField val position: String,
        @JvmField val icon: Drawable?,
        @JvmField val close: Runnable,
    )

    @JvmStatic
    fun create(activity: Activity, anchor: View, items: List<Item>, layout: Runnable): WorkbenchDialog =
        create(activity, android.graphics.Rect(anchor.left, anchor.top, anchor.right, anchor.bottom), items, layout)

    @JvmStatic
    fun create(activity: Activity, anchor: android.graphics.Rect, items: List<Item>, layout: Runnable): WorkbenchDialog {
        val dialog = WorkbenchDialog(
            activity,
            activity.getString(R.string.split_menu_title),
            activity.getString(R.string.split_menu_detail),
            320,
        ).anchoredTo(anchor)
        dialog.setComposeContent {
            Column(modifier = Modifier.fillMaxWidth()) {
                items.forEach { item ->
                    SplitWindowRow(item) { dialog.runAfterDismiss(item.close) }
                }
            }
        }
        dialog.divider()
        dialog.row(WorkbenchIcon.Kind.SPLIT, activity.getString(R.string.split_menu_layout), null, true, false, layout)
        return dialog
    }

    @Composable
    private fun SplitWindowRow(item: Item, onClose: () -> Unit) {
        val colors = FlatTheme.colors
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DrawableIcon(
                drawable = item.icon,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    color = colors.ink,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.padding(top = 5.dp))
                Text(text = item.position, color = colors.inkMuted, fontSize = 12.sp)
            }
            Spacer(Modifier.width(8.dp))
            FlatSecondaryButton(
                text = stringResource(R.string.split_menu_close),
                onClick = onClose,
                danger = true,
                modifier = Modifier.width(64.dp),
                height = 48.dp,
            )
        }
    }
}
