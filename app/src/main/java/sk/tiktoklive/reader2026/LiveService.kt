package sk.tiktoklive.reader2026

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import sk.tiktoklive.reader2026.i18n.L10n

class LiveService : Service() {
    private fun lang(): String = L10n.resolve(
        getSharedPreferences("i18n", Context.MODE_PRIVATE).getString("language", "") ?: "")
    private fun tr(key: String, vararg a: Any) = L10n.t(lang(), key, *a)
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return try { onStartCommandInner(intent, flags, startId) }
        catch (_: Throwable) { try { stopSelf() } catch (_: Throwable) {}; START_NOT_STICKY }
    }
    private fun onStartCommandInner(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = getSharedPreferences("watchdog", Context.MODE_PRIVATE)
        if (intent?.action == ACTION_STOP) {
            prefs.edit().putBoolean("shouldRun", false).apply()
            LiveEvents.stopRequests.tryEmit(Unit)
            stopSelf()
            return START_NOT_STICKY
        }
        var user = intent?.getStringExtra("user") ?: ""
        val restartedBySystem = intent == null || user.isBlank()
        if (user.isBlank()) user = prefs.getString("liveUser", "") ?: ""
        if (!restartedBySystem) {
            prefs.edit().putBoolean("shouldRun", true).putString("liveUser", user).apply()
        }
        createChannel()
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, LiveService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(tr("notif_title"))
            .setContentText(if (user.isBlank()) tr("notif_text") else tr("notif_text_user", user))
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, tr("stop"), stopIntent)
            .setOngoing(true)
            .build()
        // mediaPlayback: čítanie komentárov nahlas. Typ dataSync má od
        // Androidu 15 prísne limity a jeho odmietnutie zhadzovalo aplikáciu.
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(1, notif)
            }
        } catch (t: Throwable) {
            try { startForeground(1, notif) } catch (_: Throwable) {
                // Ani záloha neprešla: servis korektne ukončíme, aplikácia beží ďalej.
                try {
                    getSharedPreferences("citacka", Context.MODE_PRIVATE).edit()
                        .putString("last_error", "Servis na pozadí: ${t.javaClass.name}: ${t.message}")
                        .apply()
                } catch (_: Throwable) {}
                stopSelf()
                return START_NOT_STICKY
            }
        }
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "citacka:live")
            wakeLock?.setReferenceCounted(false)
            // 12 h: 4 h zámok vypršal počas dlhého LIVE a čítanie zhaslo.
            wakeLock?.acquire(12 * 60 * 60 * 1000L)
        } catch (_: Throwable) {}
        return START_STICKY
    }

    /** Android 15+ časový limit FGS: korektne skonči a ponúkni obnovenie. */
    override fun onTimeout(startId: Int) {
        try { super.onTimeout(startId) } catch (_: Throwable) {}
        try { stopSelf() } catch (_: Throwable) {}
    }

    override fun onDestroy() {
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Throwable) {}
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, tr("channel_live"), NotificationManager.IMPORTANCE_LOW)
            )
            listOf("darceky" to tr("channel_gifts"), "sledovatelia" to tr("channel_followers"),
                "udalosti" to tr("channel_events")).forEach { (id, name) ->
                nm.createNotificationChannel(
                    NotificationChannel(id, name, NotificationManager.IMPORTANCE_LOW))
            }
        }
    }

    companion object {
        const val CHANNEL = "live_citanie"
        const val ACTION_STOP = "sk.tiktoklive.reader2026.STOP"
        fun start(ctx: Context, user: String) {
            try {
                val i = Intent(ctx, LiveService::class.java).putExtra("user", user)
                if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
            } catch (_: Throwable) { /* služba nesmie zhodiť appku */ }
        }
        fun stop(ctx: Context) {
            try { ctx.stopService(Intent(ctx, LiveService::class.java)) } catch (_: Throwable) {}
        }
    }
}
