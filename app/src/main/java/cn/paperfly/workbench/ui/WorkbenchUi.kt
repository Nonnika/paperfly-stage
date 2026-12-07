package cn.paperfly.workbench.ui

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import cn.paperfly.workbench.R
import cn.paperfly.workbench.stage.UiMotion
import java.util.function.IntConsumer
import kotlin.math.max
import kotlin.math.roundToInt

/** Shared Modern Flat Porcelain & Cobalt primitives, independent of storage and live windows. */
internal object WorkbenchUi {
    @JvmField val INK = 0xff0f172a.toInt()
    @JvmField val MUTED = 0xff64748b.toInt()
    @JvmField val ACCENT = 0xff2563eb.toInt()
    @JvmField val ON_ACCENT = 0xffffffff.toInt()
    @JvmField val SURFACE = 0xf2f8fafc.toInt()
    @JvmField val TILE = 0xfff1f5f9.toInt()
    @JvmField val FIELD = 0xffeef2f6.toInt()
    @JvmField val GROUP = 0xfff1f5f9.toInt()
    @JvmField val LINE = 0x1c0f172a
    @JvmField val RIM = 0x220f172a
    @JvmField val DANGER = 0xffdc2626.toInt()
    @JvmField val DANGER_SURFACE = 0x16ef4444
    @JvmField val SUCCESS = 0xff16a34a.toInt()

    private val MEDIUM: Typeface
        get() = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    @JvmStatic
    fun dp(c: Context, value: Float): Int = (value * c.resources.displayMetrics.density).roundToInt()

    @JvmOverloads
    fun applySoftShadow(view: View, elevationDp: Float, spotAlpha: Int = 0x5c, ambientAlpha: Int = 0x30) {
        view.elevation = 0f
    }

    @JvmStatic
    fun glassPanel(c: Context, radius: Float, frosted: Boolean): Drawable = GlassDrawable.panel(c, radius, frosted)

    @JvmStatic
    fun panel(c: Context, radius: Float): Drawable = GlassDrawable.panel(c, radius, false)

}
