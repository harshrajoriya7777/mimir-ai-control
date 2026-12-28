package dev.mimir.control.network

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import dev.mimir.control.MainActivity
import dev.mimir.control.MimirApplication
import dev.mimir.control.R
import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.ssh.TailscaleDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Foreground service maintaining a real streaming / long-poll subscription to the
 * configured private ntfy topic over SSH tunnel or Tailscale. Stops cleanly when disabled.
 */
class NtfySubscriptionService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var streamJob: Job? = null
    private val json = Json { ignoreUnknownKeys = true }

    private val streamClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // streaming NDJSON
        .build()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            streamJob?.cancel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(SERVICE_NOTIFICATION_ID, buildStatusNotification("Connecting ntfy stream..."))
        startSubscriptionLoop()
        return START_STICKY
    }

    private fun startSubscriptionLoop() {
        streamJob?.cancel()
        streamJob = scope.launch {
            val app = application as MimirApplication
            var lastSeenId: String? = null
            var backoffMs = 2_000L

            while (isActive) {
                val settings = app.settingsStore.settingsFlow.first()
                val topic = settings.ntfyTopic.trim()
                if (!settings.ntfyNotificationsEnabled || topic.isEmpty()) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return@launch
                }

                val ntfyService = Defaults.defaultLifeOsServices.first { it.id == "ntfy" }
                val tunnelUrl = app.sshManager.getLocalUrlForService(ntfyService)
                val lifeOsServer = settings.servers.firstOrNull { !it.isHermes } ?: Defaults.defaultServers.first()
                val ts = TailscaleDetector.inspectState(this@NtfySubscriptionService, lifeOsServer.tailscaleHost)
                val tsUrl = if (ts.isTailscaleVpnActive && ts.isDirectLifeOsExposedOnTailnet && lifeOsServer.tailscaleHost.isNotBlank()) {
                    "http://${lifeOsServer.tailscaleHost}:${ntfyService.remotePort}"
                } else {
                    null
                }
                val baseUrl = tunnelUrl ?: tsUrl

                if (baseUrl == null || !EndpointPolicy.isSafeUrl(baseUrl)) {
                    updateStatusNotification("Waiting for SSH tunnel or Tailscale for topic '$topic'")
                    delay(5_000L)
                    continue
                }

                val sinceParam = if (lastSeenId != null) "&since=$lastSeenId" else "&since=10m"
                val streamUrl = "${baseUrl.trimEnd('/')}/$topic/json?$sinceParam".replace("?&", "?")
                try {
                    updateStatusNotification("Subscribed to '$topic'")
                    val req = Request.Builder().url(streamUrl).get().build()
                    streamClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            throw RuntimeException("HTTP ${resp.code}")
                        }
                        backoffMs = 2_000L
                        val source = resp.body?.source() ?: throw RuntimeException("Empty ntfy stream")
                        while (isActive && !source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            if (line.isBlank()) continue
                            runCatching {
                                val obj = json.parseToJsonElement(line) as? JsonObject ?: return@runCatching
                                if (obj["event"]?.jsonPrimitive?.content != "message") return@runCatching
                                val msgId = obj["id"]?.jsonPrimitive?.content
                                if (msgId != null && msgId == lastSeenId) return@runCatching
                                lastSeenId = msgId
                                val title = obj["title"]?.jsonPrimitive?.content ?: "Mimir ntfy ($topic)"
                                val body = obj["message"]?.jsonPrimitive?.content ?: return@runCatching
                                postAlertNotification(title, body, msgId.hashCode())
                            }
                        }
                    }
                } catch (_: Exception) {
                    updateStatusNotification("Reconnecting '$topic'...")
                    delay(backoffMs)
                    backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
                }
            }
        }
    }

    private fun ensureChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val statusChannel = NotificationChannel(
            STATUS_CHANNEL_ID,
            getString(R.string.ntfy_service_channel),
            NotificationManager.IMPORTANCE_MIN
        )
        val alertChannel = NotificationChannel(
            ALERT_CHANNEL_ID,
            getString(R.string.ntfy_notification_channel),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.ntfy_notification_channel_desc)
        }
        nm.createNotificationChannel(statusChannel)
        nm.createNotificationChannel(alertChannel)
    }

    private fun updateStatusNotification(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(SERVICE_NOTIFICATION_ID, buildStatusNotification(text))
    }

    private fun buildStatusNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            20,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            21,
            Intent(this, NtfySubscriptionService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, STATUS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Mimir ntfy Listener")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun postAlertNotification(title: String, message: String, id: Int) {
        val openIntent = PendingIntent.getActivity(
            this,
            id,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(ALERT_NOTIFICATION_BASE + (id and 0x0FFF), notif)
    }

    override fun onDestroy() {
        streamJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val STATUS_CHANNEL_ID = "mimir_ntfy_listener"
        const val ALERT_CHANNEL_ID = "mimir_ntfy_alerts"
        const val SERVICE_NOTIFICATION_ID = 7702
        const val ALERT_NOTIFICATION_BASE = 8000
        const val ACTION_START = "dev.mimir.control.NTFY_START"
        const val ACTION_STOP = "dev.mimir.control.NTFY_STOP"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, NtfySubscriptionService::class.java).setAction(ACTION_START))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, NtfySubscriptionService::class.java).setAction(ACTION_STOP))
        }
    }
}
