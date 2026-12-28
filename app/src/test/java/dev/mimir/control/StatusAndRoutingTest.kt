package dev.mimir.control

import dev.mimir.control.network.EndpointPolicy
import dev.mimir.control.network.HermesStatusParser
import dev.mimir.control.network.HostMatcher
import dev.mimir.control.network.ServiceProbePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StatusAndRoutingTest {

    @Test
    fun hostMatcherBlocksHostileLookalikeDomains() {
        assertTrue(HostMatcher.isExactOrSubdomain("claude.ai", "claude.ai"))
        assertTrue(HostMatcher.isExactOrSubdomain("app.claude.ai", "claude.ai"))
        assertFalse(HostMatcher.isExactOrSubdomain("evilclaude.ai", "claude.ai"))
        assertFalse(HostMatcher.isExactOrSubdomain("claude.ai.attacker.com", "claude.ai"))

        // Perplexity apex and www both allowed
        assertTrue(HostMatcher.isAllowedWebViewNavigation("perplexity.ai", "https://www.perplexity.ai"))
        assertTrue(HostMatcher.isAllowedWebViewNavigation("www.perplexity.ai", "https://www.perplexity.ai"))
        assertFalse(HostMatcher.isAllowedWebViewNavigation("evilperplexity.ai", "https://www.perplexity.ai"))

        // Google sign-in detection
        assertTrue(HostMatcher.isGoogleSignInHost("accounts.google.com"))
        assertFalse(HostMatcher.isGoogleSignInHost("evilaccounts.google.com"))

        // Life OS same-origin restriction
        assertTrue(HostMatcher.isSameOrigin("http://127.0.0.1:5230/explore", "http://127.0.0.1:5230/"))
        assertFalse(HostMatcher.isSameOrigin("http://127.0.0.1:8080/", "http://127.0.0.1:5230/"))
        assertFalse(HostMatcher.isSameOrigin("https://evil.example/", "http://127.0.0.1:5230/"))
    }

    @Test
    fun hermesGatewayParserHandlesInactiveAndFailedAccurately() {
        assertTrue(HermesStatusParser.parseGatewayActive("active\n", 0))
        assertFalse(HermesStatusParser.parseGatewayActive("inactive\n", 3))
        assertFalse(HermesStatusParser.parseGatewayActive("inactive\n", 0))
        assertFalse(HermesStatusParser.parseGatewayActive("failed\n", 3))
        assertFalse(HermesStatusParser.parseGatewayActive("deactivating\n", 0))
        assertFalse(HermesStatusParser.parseGatewayActive("activating\n", 0))
        assertFalse(HermesStatusParser.parseGatewayActive("unknown\n", 3))
    }

    @Test
    fun serviceProbePolicyDistinguishesRealHealthFrom404And500() {
        val memosOk = ServiceProbePolicy.evaluateResponse("memos", 200, """{"totalSize":14}""", 18) { "14 notes" }
        assertTrue(memosOk.isReachable)
        assertEquals("14 notes", memosOk.metricText)

        val memosAuth = ServiceProbePolicy.evaluateResponse("memos", 401, "", 15) { null }
        assertTrue(memosAuth.isReachable)
        assertEquals("Sign in", memosAuth.metricText)

        val memos404 = ServiceProbePolicy.evaluateResponse("memos", 404, "", 10) { null }
        assertFalse(memos404.isReachable)

        val ntfy404 = ServiceProbePolicy.evaluateResponse("ntfy", 404, "", 12) { null }
        assertFalse(ntfy404.isReachable)

        val dt502 = ServiceProbePolicy.evaluateResponse("deeptutor", 502, "", 20) { null }
        assertFalse(dt502.isReachable)
    }

    @Test
    fun endpointPolicyAllowsTailscaleAndLoopbackOnly() {
        assertTrue(EndpointPolicy.isSafeUrl("https://claude.ai"))
        assertTrue(EndpointPolicy.isSafeUrl("http://127.0.0.1:5230"))
        assertTrue(EndpointPolicy.isSafeUrl("http://deeptutor.tail1234.ts.net:8080"))
        assertTrue(EndpointPolicy.isSafeUrl("http://100.88.12.4:8080"))

        assertFalse(EndpointPolicy.isSafeUrl("http://203.0.113.10:8080"))
        assertFalse(EndpointPolicy.isSafeUrl("http://192.168.1.24:8000"))
    }
}
