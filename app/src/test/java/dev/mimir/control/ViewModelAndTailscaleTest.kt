package dev.mimir.control

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.data.local.MimirDatabase
import dev.mimir.control.data.model.AiEntry
import dev.mimir.control.data.model.AiProviderType
import dev.mimir.control.data.model.PendingLaunchAction
import dev.mimir.control.ssh.TailscaleDetector
import dev.mimir.control.ui.AppLockGateState
import dev.mimir.control.ui.MainDestination
import dev.mimir.control.ui.MimirViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ViewModelAndTailscaleTest {

    @Test
    fun tailscaleInterfaceDetectionRejectsNonTailscaleVpn() {
        assertFalse(
            TailscaleDetector.isTailscaleMetadata(
                domains = "protonvpn.net",
                hostAddresses = listOf(InetAddress.getByName("10.2.0.2"))
            )
        )
        assertTrue(
            TailscaleDetector.isTailscaleMetadata(
                domains = null,
                hostAddresses = listOf(InetAddress.getByName("100.101.42.9"))
            )
        )
        assertTrue(
            TailscaleDetector.isTailscaleMetadata(
                domains = "tail9f3a.ts.net",
                hostAddresses = emptyList()
            )
        )
    }

    @Test
    fun exportedIntentsRespectAppLockAndHiddenVaultwarden() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>() as MimirApplication
        app.settingsStore.setAppLockEnabled(true)
        app.settingsStore.setShowVaultwarden(false)

        val vm = MimirViewModel(app)
        val deadline = System.currentTimeMillis() + 5_000L
        while (vm.lockGateState.value == AppLockGateState.CHECKING && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(25)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(AppLockGateState.LOCKED, vm.lockGateState.value)

        vm.queueOrExecuteLaunchAction(PendingLaunchAction.OpenLifeOs("vaultwarden"), app)
        assertNull(vm.activeLifeOsService.value)
        assertEquals(MainDestination.HOME, vm.currentTab.value)

        vm.unlockApp()
        assertEquals(AppLockGateState.UNLOCKED, vm.lockGateState.value)
        assertNull(vm.activeLifeOsService.value)
    }

    @Test
    fun askAllSplitsApiAndWebTargetsProperly() {
        val app = ApplicationProvider.getApplicationContext<Application>() as MimirApplication
        val vm = MimirViewModel(app)
        val apiAi = AiEntry(
            id = "api_1",
            name = "MyAPI",
            url = "https://api.test.invalid/v1",
            providerType = AiProviderType.OPENAI_API,
            apiBaseUrl = "https://api.test.invalid/v1",
            apiModel = "gpt-4o"
        )
        val targets = listOf(Defaults.defaultAis.first(), apiAi)
        val (apiCount, webTargets) = vm.sendAskAll(targets, "Compare options")
        assertEquals(1, apiCount)
        assertEquals(1, webTargets.size)
        assertEquals("muse", webTargets.single().id)
    }

    @Test
    fun moveVisibleAiOrderReordersWithoutHiddenInterference() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>() as MimirApplication
        MimirDatabase.ensureSeeded(app.database)
        val vm = MimirViewModel(app)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        delay(100)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val initialVisible = vm.allAis.value.filter { it.isEnabled }.sortedBy { it.sortOrder }
        val second = initialVisible[1]
        vm.moveVisibleAiOrder(second, -1)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        delay(150)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val updatedVisible = app.database.aiDao().getAll().filter { it.isEnabled }.sortedBy { it.sortOrder }
        assertEquals(second.id, updatedVisible[0].id)
        assertEquals(initialVisible[0].id, updatedVisible[1].id)
    }

    @Test
    fun askAllIntentActivatesAskAllAndWebQueueOpenExitsIt() {
        val app = ApplicationProvider.getApplicationContext<Application>() as MimirApplication
        val vm = MimirViewModel(app)
        vm.unlockApp()

        vm.queueOrExecuteLaunchAction(PendingLaunchAction.OpenAskAll, app)
        assertEquals(MainDestination.AI_CHAT, vm.currentTab.value)
        assertTrue(vm.askAllMode.value)

        val claude = Defaults.defaultAis.first { it.id == "claude" }
        vm.openExternalOrCustomTab(app, claude, "Test prompt")
        assertFalse(vm.askAllMode.value)
        assertEquals("claude", vm.selectedAiId.value)
        assertEquals(MainDestination.AI_CHAT, vm.currentTab.value)
    }

    @Test
    fun multipleAccountsOfSameAiStaySeparateWithDistinctProfiles() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>() as MimirApplication
        MimirDatabase.ensureSeeded(app.database)
        val vm = MimirViewModel(app)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        delay(100)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val claude = Defaults.defaultAis.first { it.id == "claude" }
        vm.duplicateAiAccount(source = claude, accountLabel = "Work")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        delay(150)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val claudeAccounts = app.database.aiDao().getAll().filter { it.url == claude.url && it.isEnabled }
        assertEquals(2, claudeAccounts.size)
        val workAcct = claudeAccounts.first { it.accountLabel == "Work" }
        assertTrue(workAcct.isolatedProfile)
        assertTrue(MimirViewModel.webViewProfileName(workAcct) != MimirViewModel.webViewProfileName(claude))
    }

    @Test
    fun homeNavigationClearsLifeOsAndLinksStayInFastBrowser() {
        val app = ApplicationProvider.getApplicationContext<Application>() as MimirApplication
        val vm = MimirViewModel(app)
        vm.unlockApp()

        // Disconnected tap on Life OS service must NOT leave activeLifeOsService stuck non-null
        val deeptutor = Defaults.defaultLifeOsServices.first { it.id == "deeptutor" }
        vm.openLifeOsService(deeptutor)
        assertNull(vm.activeLifeOsService.value)
        assertEquals(MainDestination.LIFE_OS, vm.currentTab.value)

        // Internal browser catches links instead of handing off to Chrome
        vm.openCustomTab(app, "https://docs.anthropic.com")
        assertEquals("https://docs.anthropic.com", vm.inAppBrowserUrl.value)

        vm.navigate(MainDestination.HOME)
        assertNull(vm.activeLifeOsService.value)
        assertNull(vm.inAppBrowserUrl.value)
    }
}
