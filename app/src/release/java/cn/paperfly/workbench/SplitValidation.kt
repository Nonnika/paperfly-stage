package cn.paperfly.workbench

/** Device validation is available only in debug builds. */
internal object SplitValidation {
    @JvmStatic
    fun attach(activity: StageActivity) {}
}
