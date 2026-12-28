package dev.mimir.control.ssh

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import android.os.IBinder
import androidx.core.app.NotificationCompat
import dev.mimir.control.MainActivity
import dev.mimir.control.MimirApplication
import dev.mimir.control.R
import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.data.model.TunnelState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class SshTunnelService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var keepAliveJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        registerNetworkWatcher()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISCONNECT) {
            serviceScope.launch {
                (application as MimirApplication).sshManager.disconnectTunnel()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return START_NOT_STICKY
        }

        val forceReconnect = intent?.action == ACTION_RECONNECT
        startForeground(NOTIFICATION_ID, buildNotification("Connecting SSH tunnel..."))
        serviceScope.launch {
            val app = application as MimirApplication
            val settings = app.settingsStore.settingsFlow.first()
            val server = settings.servers.firstOrNull { !it.isHermes } ?: Defaults.defaultServers.first()
            val tsState = TailscaleDetector.inspectState(this@SshTunnelService, server.tailscaleHost)
            val hostOverride = if (tsState.isTailscaleVpnActive && tsState.isTailnetSshReachable) {
                server.tailscaleHost
            } else {
                null
            }
            val result = app.sshManager.connectLifeOsTunnel(
                server = server,
                services = Defaults.defaultLifeOsServices,
                includeVaultwarden = settings.showVaultwarden,
                hostOverride = hostOverride,
                forceReconnect = forceReconnect
            )
            if (result.isSuccess) {
                val snap = result.getOrNull()
                updateNotification("Connected to ${server.name} (${snap?.forwardedPorts?.size ?: 0} ports)")
                startReconnectLoop()
            } else {
                // Stop foreground service immediately if initial connect fails (do not leave a dead service running)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun startReconnectLoop() {
        keepAliveJob?.cancel()
        keepAliveJob = serviceScope.launch {
            val app = application as MimirApplication
            var backoffMs = 2_000L
            while (true) {
                delay(10_000L)
                val snap = app.sshManager.tunnelSnapshot.value
                if (snap.state == TunnelState.DISCONNECTED) break
                if (!app.sshManager.isTunnelAlive()) {
                    updateNotification("Reconnecting SSH tunnel...")
                    val settings = app.settingsStore.settingsFlow.first()
                    val server = settings.servers.firstOrNull { !it.isHermes } ?: Defaults.defaultServers.first()
                    val res = app.sshManager.connectLifeOsTunnel(
                        server = server,
                        services = Defaults.defaultLifeOsServices,
                        includeVaultwarden = settings.showVaultwarden,
                        hostOverride = snap.connectedViaHost
                    )
                    if (res.isSuccess) {
                        backoffMs = 2_000L
                        updateNotification("Connected to ${server.name}")
                    } else {
                        delay(backoffMs)
                        backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
                    }
                }
            }
        }
    }

    private fun registerNetworkWatcher() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                serviceScope.launch {
                    val app = application as MimirApplication
                    val snap = app.sshManager.tunnelSnapshot.value
                    if (snap.state == TunnelState.CONNECTED && !app.sshManager.isTunnelAlive()) {
                        val settings = app.settingsStore.settingsFlow.first()
                        val server = settings.servers.firstOrNull { !it.isHermes } ?: Defaults.defaultServers.first()
                        app.sshManager.connectLifeOsTunnel(
                            server = server,
                            services = Defaults.defaultLifeOsServices,
                            includeVaultwarden = settings.showVaultwarden,
                            hostOverride = snap.connectedViaHost
                        )
                    }
                }
            }
        }
        networkCallback = callback
        runCatching {
            cm.registerNetworkCallback(NetworkRequest.Builder().build(), callback)
        }
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.tunnel_notification_channel),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.tunnel_notification_channel_desc)
        }
        nm.createNotificationChannel(channel)
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val disconnectIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, SshTunnelService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Mimir SSH Tunnel")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Disconnect", disconnectIntent)
            .build()
    }

    override fun onDestroy() {
        keepAliveJob?.cancel()
        networkCallback?.let { cb ->
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            runCatching { cm.unregisterNetworkCallback(cb) }
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "mimir_ssh_tunnel"
        const val NOTIFICATION_ID = 7701
        const val ACTION_CONNECT = "dev.mimir.control.TUNNEL_CONNECT"
        const val ACTION_RECONNECT = "dev.mimir.control.TUNNEL_RECONNECT"
        const val ACTION_DISCONNECT = "dev.mimir.control.TUNNEL_DISCONNECT"

        fun startTunnel(context: Context, forceReconnect: Boolean = false) {
            val action = if (forceReconnect) ACTION_RECONNECT else ACTION_CONNECT
            val intent = Intent(context, SshTunnelService::class.java).setAction(action)
            context.startForegroundService(intent)
        }

        fun stopTunnel(context: Context) {
            val intent = Intent(context, SshTunnelService::class.java).setAction(ACTION_DISCONNECT)
            context.startService(intent)
        }
    }
}
