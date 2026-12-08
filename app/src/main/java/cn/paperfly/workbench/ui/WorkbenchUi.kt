package cn.paperfly.workbench.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.View
import kotlin.math.roundToInt

/** Shared Material 3 Expressive tonal palette primitives, independent of storage and live windows. */
internal object WorkbenchUi {
    @JvmField val INK = 0xff191b23.toInt()
    @JvmField val MUTED = 0xff454654.toInt()
    @JvmField val ACCENT = 0xff4555d2.toInt()
    @JvmField val ON_ACCENT = 0xffffffff.toInt()
    @JvmField val SURFACE = 0xf2f3f2fc.toInt()
    @JvmField val TILE = 0xffedecf7.toInt()
    @JvmField val FIELD = 0xffe7e6f2.toInt()
    @JvmField val GROUP = 0xffedecf7.toInt()
    @JvmField val LINE = 0x1c191b23
    @JvmField val RIM = 0x22191b23
    @JvmField val DANGER = 0xffba1a1a.toInt()
    @JvmField val DANGER_SURFACE = 0x1affdad6
    @JvmField val SUCCESS = 0xff006c53.toInt()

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
