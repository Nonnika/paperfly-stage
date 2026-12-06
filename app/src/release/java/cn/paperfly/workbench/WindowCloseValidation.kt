package cn.paperfly.workbench

import androidx.activity.ComponentActivity

/** Device validation is available only in debug builds. */
internal object WindowCloseValidation {
    @JvmStatic
    fun attach(activity: ComponentActivity) {}
}
