package app.pumpkindroid.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationCompat
import app.pumpkindroid.MainActivity
import app.pumpkindroid.R
import app.pumpkindroid.data.Loc

/**
 * Keeps the app process (and therefore the Pumpkin child process) alive while a server runs.
 * Also holds a partial wake lock and a high performance Wi-Fi lock so the phone does not drop
 * the game's network traffic when the screen turns off.
 */
class ServerService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val summary = intent?.getStringExtra(EXTRA_TEXT)
        startForeground(NOTIFICATION_ID, buildNotification(summary))
        acquireLocks()
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        runCatching { wifiLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
        wifiLock = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun acquireLocks() {
        if (wakeLock == null) {
            val power = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PumpkinDroid:server")
        }
        if (wifiLock == null) {
            val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            wifiLock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "PumpkinDroid:wifi")
        }
        runCatching { wakeLock?.takeUnless { it.isHeld }?.acquire() }
        runCatching { wifiLock?.takeUnless { it.isHeld }?.acquire() }
    }

    private fun buildNotification(summary: String?): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = summary?.takeIf { it.isNotBlank() } ?: Loc.t("service.running")
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pumpkin)
            .setContentTitle("PumpkinDroid")
            .setContentText(text)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(open)
            .build()
    }

    private fun createChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "服务器运行状态",
                NotificationManager.IMPORTANCE_LOW,
            ).apply { description = "服务器运行时保持应用存活" }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "pumpkin_servers"
        private const val NOTIFICATION_ID = 1001
        private const val EXTRA_TEXT = "server_summary"

        fun start(context: Context, text: String?) {
            val intent = Intent(context, ServerService::class.java).putExtra(EXTRA_TEXT, text)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, ServerService::class.java)) }
        }
    }
}
