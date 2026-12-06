package cn.paperfly.workbench.live

/** Keep intermediate configurations invisible, and always undo temporary visibility changes. */
internal object TaskRestore {
    interface Backend {
        @Throws(Exception::class)
        fun hide()

        @Throws(Exception::class)
        fun move()

        @Throws(Exception::class)
        fun show()
    }

    @JvmStatic
    @Throws(Exception::class)
    fun run(backend: Backend) {
        var failure: Throwable? = null
        try {
            backend.hide()
            backend.move()
        } catch (error: Throwable) {
            failure = error
            throw error
        } finally {
            // A Binder exception may arrive after applying hide; always reveal and retry once.
            try {
                backend.show()
            } catch (first: Exception) {
                try {
                    backend.show()
                } catch (retry: Exception) {
                    first.addSuppressed(retry)
                    if (failure != null) failure.addSuppressed(first) else throw first
                }
            }
        }
    }
}
