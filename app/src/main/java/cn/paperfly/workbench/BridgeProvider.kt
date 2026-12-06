package cn.paperfly.workbench

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.RemoteException
import cn.paperfly.workbench.bridge.BridgeAccess
import cn.paperfly.workbench.bridge.BridgeState

/** Transfers one typed Binder from the user-activated shell process. Exposes no data or commands. */
class BridgeProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val version = extras?.getInt("version", -1) ?: -1
        val uid = Binder.getCallingUid()
        if ("attach" != method || !BridgeAccess.accepts(uid, version, BuildConfig.VERSION_CODE)) {
            throw SecurityException("Only the matching helper may attach")
        }
        val service: IBinder? = extras!!.getBinder("service")
        val response = Bundle()
        try {
            if (service == null || "cn.paperfly.workbench.IWorkbenchService" != service.interfaceDescriptor) {
                throw SecurityException("Unexpected service interface")
            }
            val result = BridgeState.attach(service, uid, extras.getString("root_request"))
            response.putBoolean("attached", result == BridgeState.AttachResult.ATTACHED)
            response.putBoolean("pending", result == BridgeState.AttachResult.PENDING)
            response.putBoolean("in_use", result == BridgeState.AttachResult.IN_USE)
        } catch (error: RemoteException) {
            throw IllegalStateException(error)
        }
        return response
    }

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        args: Array<String>?,
        order: String?,
    ): Cursor? = throw UnsupportedOperationException()

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()

    override fun delete(uri: Uri, selection: String?, args: Array<String>?): Int =
        throw UnsupportedOperationException()

    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?): Int =
        throw UnsupportedOperationException()
}
