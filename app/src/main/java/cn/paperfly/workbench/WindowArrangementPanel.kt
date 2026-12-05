package cn.paperfly.workbench

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Layout controls independent of session ownership and live displays. */
internal object WindowArrangementPanel {
    interface Actions {
        fun split()
        fun freeform()
        fun tile()
        fun cascade()
    }

    @JvmStatic
    fun create(activity: Activity, freeform: Boolean, actions: Actions): WorkbenchDialog {
        val dialog = WorkbenchDialog(activity, "布局方式", "选择当前多应用卡片的排列方式", 480)
        val c = dialog.context
        val modes = LinearLayout(c)
        modes.isBaselineAligned = false
        modes.addView(
            modeCard(dialog, "分屏", "并排平铺，可拖动分隔条调整比例", false, !freeform) { actions.freeform() },
            modeParams(c, false),
        )
        modes.addView(
            modeCard(dialog, "自由", "自由移动、缩放，也可整理或层叠", true, freeform) { actions.freeform() },
            modeParams(c, true),
        )
        dialog.body.addView(modes)
        if (freeform) {
            WorkbenchUi.section(dialog.body, "自由模式")
            dialog.row(WorkbenchIcon.Kind.APPS, "整理为网格", "按行列整齐排列当前组应用", false, false) { actions.tile() }
            dialog.row(WorkbenchIcon.Kind.COLLECTION, "层叠排列", "错开叠放当前组应用，便于切换", false, false) { actions.cascade() }
        } else {
            WorkbenchUi.section(dialog.body, "分屏模式")
            dialog.row(WorkbenchIcon.Kind.SPLIT, "分屏比例与方向", "调整占比，选择自动、左右或上下排列", true, false) { actions.split() }
        }
        return dialog
    }

    private fun modeParams(c: Context, trailing: Boolean): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, -2, 1f).apply {
            if (trailing) leftMargin = WorkbenchUi.dp(c, 12f)
        }

    private fun modeCard(
        dialog: WorkbenchDialog,
        label: String,
        description: String,
        freeform: Boolean,
        selected: Boolean,
        select: Runnable,
    ): LinearLayout {
        val c = dialog.context
        val card = WorkbenchUi.column(c)
        card.minimumHeight = WorkbenchUi.dp(c, 184f)
        card.setPadding(
            WorkbenchUi.dp(c, 14f), WorkbenchUi.dp(c, 14f),
            WorkbenchUi.dp(c, 14f), WorkbenchUi.dp(c, 14f),
        )
        card.background = WorkbenchUi.touch(c, if (selected) WorkbenchUi.TILE else 0x381c2128, 18f)
        val outline: GradientDrawable = WorkbenchUi.shape(c, 0, 18f)
        outline.setStroke(
            WorkbenchUi.dp(c, if (selected) 1.5f else 1f),
            if (selected) WorkbenchUi.ACCENT else WorkbenchUi.LINE,
        )
        card.foreground = outline
        card.isSelected = selected
        card.isFocusable = true
        card.contentDescription = label + "，" + (if (selected) "当前模式" else "点按切换") + "。 " + description
        card.tooltipText = description

        val heading = LinearLayout(c)
        heading.gravity = Gravity.CENTER_VERTICAL
        val title = WorkbenchUi.text(c, label, 17, WorkbenchUi.INK)
        title.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        heading.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        val state = WorkbenchUi.text(
            c, if (selected) "当前" else "切换", 11,
            if (selected) WorkbenchUi.ACCENT else WorkbenchUi.MUTED,
        )
        state.gravity = Gravity.CENTER
        state.setPadding(
            WorkbenchUi.dp(c, 8f), WorkbenchUi.dp(c, 4f), WorkbenchUi.dp(c, 8f), WorkbenchUi.dp(c, 4f),
        )
        if (selected) state.background = WorkbenchUi.shape(c, 0x38ffffff, 10f)
        heading.addView(state)
        card.addView(heading)

        val preview = ImageView(c)
        preview.setImageDrawable(WindowArrangementPreview(freeform))
        preview.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val previewParams = LinearLayout.LayoutParams(-1, WorkbenchUi.dp(c, 64f))
        previewParams.topMargin = WorkbenchUi.dp(c, 12f)
        previewParams.bottomMargin = WorkbenchUi.dp(c, 12f)
        card.addView(preview, previewParams)

        val detail = WorkbenchUi.text(c, description, 12, WorkbenchUi.MUTED)
        detail.maxLines = 3
        detail.setLineSpacing(0f, 1.12f)
        card.addView(detail)
        if (!selected) card.setOnClickListener { dialog.runAfterDismiss(select) }
        return card
    }
}
