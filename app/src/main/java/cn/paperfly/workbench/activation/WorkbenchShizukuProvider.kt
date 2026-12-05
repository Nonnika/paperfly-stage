package cn.paperfly.workbench.activation

import android.os.Binder
import android.os.Bundle
import android.os.Process
import rikka.shizuku.ShizukuProvider

/** The official Shizuku handshake, limited to the installed manager's privileged service. */
class WorkbenchShizukuProvider : ShizukuProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val uid = Binder.getCallingUid()
        // ContentProvider.call does not apply the ordinary read/write permission checks.
        if ((METHOD_SEND_BINDER == method && (uid == 2000 || uid == 0)) ||
            (METHOD_GET_BINDER == method && uid == Process.myUid())
        ) {
            return super.call(method, arg, extras) ?: Bundle()
        }
        throw SecurityException("Unexpected Shizuku handshake caller")
    }

    companion object {
        init {
            disableAutomaticSuiInitialization()
        }
    }
}
