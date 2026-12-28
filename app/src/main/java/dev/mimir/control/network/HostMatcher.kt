package dev.mimir.control.network

import androidx.core.net.toUri

object HostMatcher {

    /**
     * Exact host or strict dot-separated subdomain match.
     * Prevents "evilclaude.ai" from matching "claude.ai".
     */
    fun isExactOrSubdomain(host: String, allowedDomain: String): Boolean {
        val h = host.trim().lowercase().trimEnd('.')
        val d = allowedDomain.trim().lowercase().trimEnd('.').removePrefix("www.")
        if (h.isEmpty() || d.isEmpty()) return false
        return h == d || h.endsWith(".$d")
    }

    private val authSupportDomains = listOf(
        "auth0.openai.com",
        "auth.openai.com",
        "login.microsoftonline.com",
        "login.live.com",
        "appleid.apple.com",
        "challenges.cloudflare.com"
    )

    fun isGoogleSignInHost(host: String): Boolean =
        isExactOrSubdomain(host, "accounts.google.com")

    fun isAllowedWebViewNavigation(targetHost: String, providerBaseUrl: String): Boolean {
        val baseHost = runCatching { providerBaseUrl.toUri().host }.getOrNull().orEmpty()
        if (baseHost.isNotEmpty() && isExactOrSubdomain(targetHost, baseHost)) {
            return true
        }
        return authSupportDomains.any { isExactOrSubdomain(targetHost, it) }
    }

    fun isSameOrigin(targetUrl: String, expectedBaseUrl: String): Boolean {
        val t = runCatching { targetUrl.toUri() }.getOrNull() ?: return false
        val e = runCatching { expectedBaseUrl.toUri() }.getOrNull() ?: return false
        val tScheme = t.scheme?.lowercase() ?: return false
        val eScheme = e.scheme?.lowercase() ?: return false
        val tHost = t.host?.lowercase() ?: return false
        val eHost = e.host?.lowercase() ?: return false
        val tPort = if (t.port != -1) t.port else defaultPort(tScheme)
        val ePort = if (e.port != -1) e.port else defaultPort(eScheme)
        return tScheme == eScheme && tHost == eHost && tPort == ePort
    }

    private fun defaultPort(scheme: String): Int = when (scheme) {
        "https" -> 443
        "http" -> 80
        else -> -1
    }
}

data class ProbeEvaluation(
    val isReachable: Boolean,
    val metricText: String,
    val statusDetail: String
)

object ServiceProbePolicy {

    fun evaluateResponse(
        serviceId: String,
        httpCode: Int,
        body: String,
        latencyMs: Long,
        memosCountParser: (String) -> String?
    ): ProbeEvaluation {
        return when (serviceId) {
            "memos" -> when (httpCode) {
                200 -> {
                    val countLabel = memosCountParser(body) ?: "Ready"
                    ProbeEvaluation(true, countLabel, "HTTP 200 • ${latencyMs} ms")
                }
                401, 403 -> ProbeEvaluation(true, "Sign in", "Auth required (HTTP $httpCode) • ${latencyMs} ms")
                else -> ProbeEvaluation(false, "—", "Unexpected HTTP $httpCode")
            }
            "vikunja" -> when (httpCode) {
                200 -> ProbeEvaluation(true, "Ready", "HTTP 200 • ${latencyMs} ms")
                401 -> ProbeEvaluation(true, "Sign in", "Auth required (HTTP 401) • ${latencyMs} ms")
                else -> ProbeEvaluation(false, "—", "Unexpected HTTP $httpCode")
            }
            "radicale" -> when (httpCode) {
                200, 207, 301, 302, 401 -> ProbeEvaluation(true, "CalDAV", "HTTP $httpCode • ${latencyMs} ms")
                else -> ProbeEvaluation(false, "—", "Unexpected HTTP $httpCode")
            }
            "ntfy" -> when (httpCode) {
                200 -> ProbeEvaluation(true, "${latencyMs} ms", "Healthy (HTTP 200) • ${latencyMs} ms")
                else -> ProbeEvaluation(false, "—", "ntfy check HTTP $httpCode")
            }
            "gatus" -> when (httpCode) {
                200 -> ProbeEvaluation(true, "${latencyMs} ms", "Healthy (HTTP 200) • ${latencyMs} ms")
                else -> ProbeEvaluation(false, "—", "Gatus check HTTP $httpCode")
            }
            else -> when (httpCode) {
                in 200..399 -> ProbeEvaluation(true, "${latencyMs} ms", "HTTP $httpCode • ${latencyMs} ms")
                401, 403 -> ProbeEvaluation(true, "Auth req", "HTTP $httpCode • ${latencyMs} ms")
                else -> ProbeEvaluation(false, "—", "Unexpected HTTP $httpCode")
            }
        }
    }
}

object HermesStatusParser {
    /**
     * Parses `systemctl is-active` or fallback process check output.
     * "inactive", "failed", "deactivating", "unknown" must NEVER count as active.
     */
    fun parseGatewayActive(stdout: String, exitCode: Int): Boolean {
        val lines = stdout.lines().map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (lines.any { it == "inactive" || it == "failed" || it == "deactivating" || it == "activating" || it == "unknown" }) {
            return false
        }
        if (lines.any { it == "active" }) {
            return exitCode == 0
        }
        return false
    }
}
