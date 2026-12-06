package cn.paperfly.workbench

import androidx.activity.ComponentActivity

/** Device validation is available only in debug builds. */
internal object DockValidation {
    @JvmStatic
    fun attach(activity: ComponentActivity) {}
}
