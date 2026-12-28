package dev.mimir.control

import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.data.model.OpenInMode
import dev.mimir.control.network.EndpointPolicy
import dev.mimir.control.ssh.AllowListedCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultsAndPolicyTest {

    @Test
    fun preconfiguredAisAndCatalogueMatchSpec() {
        assertEquals(6, Defaults.defaultAis.size)
        assertTrue(Defaults.defaultAis.all { it.isEnabled })
        assertEquals(OpenInMode.CUSTOM_TAB, Defaults.defaultAis.first { it.id == "gemini" }.openInMode)
        assertEquals(OpenInMode.TELEGRAM_APP, Defaults.defaultAis.first { it.id == "hermes" }.openInMode)

        assertEquals(10, Defaults.catalogueAis.size)
        assertTrue(Defaults.catalogueAis.none { it.isEnabled })
        assertEquals(7, Defaults.defaultTemplates.size)
    }

    @Test
    fun serversAndLifeOsPortsMatchRealState() {
        val dt = Defaults.defaultServers.first { it.id == "deeptutor_micro" }
        val hm = Defaults.defaultServers.first { it.id == "hermes_server" }
        assertEquals("", dt.host)
        assertEquals("", dt.pinnedEd25519Fingerprint)
        assertEquals("", hm.host)
        assertEquals("", hm.pinnedEd25519Fingerprint)
        assertTrue(Defaults.defaultLifeOsServices.all { it.loginUsernameHint.isEmpty() })

        val vaultwarden = Defaults.defaultLifeOsServices.first { it.id == "vaultwarden" }
        assertFalse(vaultwarden.isVisible)
        assertEquals(8222, vaultwarden.remotePort)
        assertEquals(7, Defaults.defaultLifeOsServices.count { it.isVisible })
    }

    @Test
    fun endpointPolicyAllowsHttpsAndLocalTunnelOnly() {
        assertTrue(EndpointPolicy.isSafeUrl("https://chatgpt.com"))
        assertTrue(EndpointPolicy.isSafeUrl("http://127.0.0.1:5230/"))
        assertTrue(EndpointPolicy.isSafeUrl("http://host.tail1234.ts.net:3782"))
        assertTrue(EndpointPolicy.isSafeUrl("http://100.100.10.5:8080"))

        assertFalse(EndpointPolicy.isSafeUrl("http://203.0.113.10:8080"))
        assertFalse(EndpointPolicy.isSafeUrl("http://app.invalid"))
        assertFalse(EndpointPolicy.isSafeUrl("file:///etc/passwd"))
    }

    @Test
    fun destructiveCommandsRequireConfirmation() {
        assertTrue(AllowListedCommand.HERMES_GATEWAY_RESTART.requiresConfirmation)
        assertTrue(AllowListedCommand.HERMES_GATEWAY_STOP.requiresConfirmation)
        assertFalse(AllowListedCommand.SYSTEM_STATUS.requiresConfirmation)
    }
}
