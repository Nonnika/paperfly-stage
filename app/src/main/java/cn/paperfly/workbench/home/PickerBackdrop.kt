package cn.paperfly.workbench.home

import android.app.Activity
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.View
import android.view.Window
import android.view.WindowManager
import cn.paperfly.workbench.R

/** Hide host content while the app drawer is visible, keeping every live TextureView attached. */
internal class PickerBackdrop(activity: Activity) : AutoCloseable {
    private val host: Window = activity.window
    private val content: View = activity.findViewById(android.R.id.content)
    private val background: Drawable? = host.decorView.background
    private val alpha = content.alpha
    private val windowAlpha = host.attributes.alpha
    private val wallpaperFlag = host.attributes.flags and WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER
    private val format = host.attributes.format

    init {
        host.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        host.setFormat(PixelFormat.TRANSLUCENT)
        host.decorView.setBackgroundColor(Color.TRANSPARENT)
        content.alpha = 0f
        host.attributes = host.attributes.also { it.alpha = 0f }
    }

    override fun close() {
        content.alpha = alpha
        host.decorView.background = background
        host.setFormat(format)
        host.setFlags(wallpaperFlag, WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        host.attributes = host.attributes.also { it.alpha = windowAlpha }
    }
}
