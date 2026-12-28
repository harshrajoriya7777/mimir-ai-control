package dev.mimir.control.ssh

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import androidx.core.net.toUri
import dev.mimir.control.data.defaults.Defaults
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket

data class TailscaleState(
    val isAppInstalled: Boolean,
    val isTailscaleVpnActive: Boolean,
    val isTailnetSshReachable: Boolean,
    val isDirectLifeOsExposedOnTailnet: Boolean
)

object TailscaleDetector {

    fun isTailscaleInstalled(context: Context): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(Defaults.TAILSCALE_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    /**
     * Checks whether a VPN interface looks specifically like Tailscale
     * (100.64.0.0/10 CGNAT link address or *.ts.net DNS search domain),
     * rather than treating any arbitrary third-party VPN as Tailscale.
     */
    fun isTailscaleInterface(linkProperties: LinkProperties?): Boolean {
        if (linkProperties == null) return false
        return isTailscaleMetadata(
            domains = linkProperties.domains,
            hostAddresses = linkProperties.linkAddresses.mapNotNull { it.address }
        )
    }

    fun isTailscaleMetadata(domains: String?, hostAddresses: List<java.net.InetAddress>): Boolean {
        val hasTsDomain = domains
            ?.lowercase()
            ?.split(',', ' ')
            ?.any { it.trim() == "ts.net" || it.trim().endsWith(".ts.net") } == true
        if (hasTsDomain) return true

        return hostAddresses.any { addr ->
            if (addr is Inet4Address) {
                val bytes = addr.address
                val first = bytes[0].toInt() and 0xFF
                val second = bytes[1].toInt() and 0xFF
                first == 100 && second in 64..127
            } else {
                false
            }
        }
    }

    fun isTailscaleVpnActive(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val active = cm.activeNetwork
        if (active != null) {
            val caps = cm.getNetworkCapabilities(active)
            val lp = cm.getLinkProperties(active)
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true && isTailscaleInterface(lp)) {
                return true
            }
        }
        @Suppress("DEPRECATION")
        return cm.allNetworks.any { net ->
            val caps = cm.getNetworkCapabilities(net)
            val lp = cm.getLinkProperties(net)
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true && isTailscaleInterface(lp)
        }
    }

    suspend fun inspectState(context: Context, tailscaleHost: String): TailscaleState =
        withContext(Dispatchers.IO) {
            val installed = isTailscaleInstalled(context)
            val vpn = isTailscaleVpnActive(context)
            val sshOk = if (vpn && tailscaleHost.isNotBlank()) probeTcp(tailscaleHost, 22, 1100) else false
            // Life OS services are bound to 127.0.0.1 on the server unless Tailscale Serve / reverse proxy is active
            val directPortOk = if (vpn && tailscaleHost.isNotBlank()) {
                probeTcp(tailscaleHost, 8080, 900)
            } else {
                false
            }
            TailscaleState(
                isAppInstalled = installed,
                isTailscaleVpnActive = vpn,
                isTailnetSshReachable = sshOk,
                isDirectLifeOsExposedOnTailnet = directPortOk
            )
        }

    private fun probeTcp(host: String, port: Int, timeoutMs: Int): Boolean {
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                true
            }
        }.getOrDefault(false)
    }

    fun openTailscaleAppIntent(context: Context): Intent? {
        return context.packageManager.getLaunchIntentForPackage(Defaults.TAILSCALE_PACKAGE)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun installTailscaleIntent(): Intent {
        return Intent(
            Intent.ACTION_VIEW,
            "https://play.google.com/store/apps/details?id=${Defaults.TAILSCALE_PACKAGE}".toUri()
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
