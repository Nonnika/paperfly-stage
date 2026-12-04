package cn.paperfly.workbench.data

import java.io.IOException

/** Persistence port; write must replace the complete document atomically or retain the previous one. */
interface WorkspaceStorage {
    /** Null only when no document exists. Corruption and I/O failures must throw. */
    @Throws(IOException::class)
    fun read(): String?

    @Throws(IOException::class)
    fun write(document: String)

    fun legacyComponents(): String
}
