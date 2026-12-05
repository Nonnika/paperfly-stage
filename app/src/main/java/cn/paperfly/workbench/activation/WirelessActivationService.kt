package cn.paperfly.workbench.activation

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import cn.paperfly.workbench.MainActivity
import cn.paperfly.workbench.R

/** A user-started pairing session keeps discovery alive while the system pairing dialog is open. */
class WirelessActivationService : Service(), WirelessActivation.Listener {
    private val main = Handler(Looper.getMainLooper())
    private var activation: WirelessActivation? = null
    private var listening = false
    private val expire = Runnable {
        activation?.cancel()
        stopSelf()
    }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "无线激活", NotificationManager.IMPORTANCE_DEFAULT),
        )
        activation = WirelessActivation.get(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        val current = activation ?: return START_NOT_STICKY
        startForeground(NOTIFICATION, notification(current.snapshot()))
        if (!listening) {
            listening = true
            current.discover(this, true)
            current.observe(this)
        }
        main.removeCallbacks(expire)
        main.postDelayed(expire, 180000)
        val action = intent?.action ?: PREPARE
        if (CANCEL == action) {
            current.cancel()
            stopSelf()
            return START_NOT_STICKY
        }
        if (PAIR == action && intent != null) {
            val reply: Bundle? = RemoteInput.getResultsFromIntent(intent)
            val code = reply?.getCharSequence(REPLY)?.toString() ?: intent.getStringExtra("code")
            current.pair(code ?: "", intent.getIntExtra("port", 0))
            intent.removeExtra("code")
        } else if (CONNECT == action && intent != null) {
            current.activate(intent.getIntExtra("port", 0))
        } else {
            current.prepare()
        }
        return START_NOT_STICKY
    }

    override fun changed(state: WirelessActivation.Snapshot) {
        val manager = getSystemService(NotificationManager::class.java)
        if (state.ready && !state.busy) {
            // No ADB session or foreground pairing service is required after bootstrap.
            stopForeground(STOP_FOREGROUND_REMOVE)
            val open = PendingIntent.getActivity(
                this, 3,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            manager.notify(
                42,
                Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_workbench)
                    .setContentTitle("工作台已激活").setContentText("点击回到开放工作台，无需保持调试连接")
                    .setContentIntent(open).setAutoCancel(true).build(),
            )
            stopSelf()
        } else {
            manager.notify(NOTIFICATION, notification(state))
        }
    }

    private fun notification(state: WirelessActivation.Snapshot): Notification {
        val open = Intent(this, WirelessActivationActivity::class.java)
            .putExtra(WirelessActivationActivity.RETURN_AFTER_ACTIVATION, true)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val content = PendingIntent.getActivity(
            this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val reply = Intent(this, WirelessActivationService::class.java).setAction(PAIR)
        var replyFlags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) replyFlags = replyFlags or PendingIntent.FLAG_MUTABLE
        val pairing = PendingIntent.getForegroundService(this, 1, reply, replyFlags)
        val input = RemoteInput.Builder(REPLY)
            .setLabel(if (state.pairingPort != 0) "输入 6 位配对码" else "输入配对码，或“端口 配对码”")
            .build()
        val action = Notification.Action.Builder(null, "输入配对码", pairing).addRemoteInput(input).build()
        val cancelIntent = Intent(this, WirelessActivationService::class.java).setAction(CANCEL)
        val stopping = PendingIntent.getService(
            this, 2, cancelIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_workbench)
            .setContentTitle("开放工作台 · 无线激活")
            .setContentText(state.message)
            .setStyle(
                Notification.BigTextStyle().bigText(
                    state.message + "\n请保持系统配对弹窗打开，再下拉通知输入配对码。",
                ),
            )
            .setContentIntent(content).setOnlyAlertOnce(true).setOngoing(true)
            .addAction(action).addAction(Notification.Action.Builder(null, "取消", stopping).build()).build()
    }

    override fun onDestroy() {
        main.removeCallbacks(expire)
        val current = activation
        if (listening && current != null) {
            current.unobserve(this)
            current.discover(this, false)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val PREPARE = "prepare"
        const val PAIR = "pair"
        const val CONNECT = "connect"
        const val CANCEL = "cancel"
        private const val CHANNEL = "wireless_activation"
        private const val REPLY = "pairing_code"
        private const val NOTIFICATION = 41
    }
}
