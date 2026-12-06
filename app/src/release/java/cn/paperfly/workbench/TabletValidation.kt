package cn.paperfly.workbench

/** Device validation is available only in debug builds. */
internal object TabletValidation {
    @JvmStatic
    fun attach(activity: StageActivity) {}
}
