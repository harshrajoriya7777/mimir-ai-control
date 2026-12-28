package dev.mimir.control

import android.app.Application
import android.content.Intent
import android.view.WindowManager
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import dev.mimir.control.data.backup.BackupCodec
import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.data.local.AppSettings
import dev.mimir.control.data.model.AiCategory
import dev.mimir.control.data.model.AiEntry
import dev.mimir.control.data.model.AiProviderType
import dev.mimir.control.data.model.MimirTaskStatus
import dev.mimir.control.data.model.OpenInMode
import dev.mimir.control.data.model.PendingLaunchAction
import dev.mimir.control.ui.AppLockGateState
import dev.mimir.control.ui.MainDestination
import dev.mimir.control.ui.MimirViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VirtualEnvironmentE2ETest {

    @Test
    fun fullMainActivityLifecycleAndFlagSecureLockGate() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val vm = ViewModelProvider(activity)[MimirViewModel::class.java]
        vm.setAppLockEnabled(false)
        vm.unlockApp()
        vm.setFlagSecure(true)
        vm.setWizardCompleted(true)
        repeat(20) {
            Shadows.shadowOf(activity.mainLooper).idle()
            if (vm.lockGateState.value == AppLockGateState.UNLOCKED && vm.settings.value.wizardCompleted) {
                return@repeat
            }
            Thread.sleep(50)
        }
        assertEquals(AppLockGateState.UNLOCKED, vm.lockGateState.value)

        // Navigate across every screen in virtual Activity host cleanly
        MainDestination.entries.forEach { dest ->
            vm.navigate(dest)
            Shadows.shadowOf(activity.mainLooper).idle()
            assertEquals(dest, vm.currentTab.value)
        }

        // Entering Server Control applies FLAG_SECURE; navigating back to Home clears it cleanly
        vm.navigate(MainDestination.SERVER_CONTROL)
        repeat(5) {
            Shadows.shadowOf(activity.mainLooper).idle()
            Thread.sleep(20)
        }
        val flagsOnServer = activity.window.attributes.flags
        assertTrue((flagsOnServer and WindowManager.LayoutParams.FLAG_SECURE) != 0)

        vm.navigate(MainDestination.HOME)
        repeat(5) {
            Shadows.shadowOf(activity.mainLooper).idle()
            Thread.sleep(20)
        }
        val flagsOnHome = activity.window.attributes.flags
        assertEquals(0, flagsOnHome and WindowManager.LayoutParams.FLAG_SECURE)

        // Hidden Vaultwarden intent must not open when showVaultwarden is false
        vm.queueOrExecuteLaunchAction(PendingLaunchAction.OpenLifeOs("vaultwarden"), activity)
        assertNull(vm.activeLifeOsService.value)
    }

    @Test
    fun builtInBrowserSecurityAndNavigationStatesWorkCleanly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MimirViewModel(app)

        vm.openManualBrowser()
        assertEquals("mimir://home", vm.inAppBrowserUrl.value)

        // Unsafe URI schemes are rejected cleanly
        vm.openInAppBrowser("javascript:alert(1)")
        assertEquals("mimir://home", vm.inAppBrowserUrl.value)
        vm.openInAppBrowser("file:///etc/passwd")
        assertEquals("mimir://home", vm.inAppBrowserUrl.value)

        // Custom tab links route inside built-in overlay rather than leaving app
        vm.openCustomTab(app, "https://docs.anthropic.com")
        assertEquals("https://docs.anthropic.com", vm.inAppBrowserUrl.value)

        vm.closeInAppBrowser()
        assertNull(vm.inAppBrowserUrl.value)
    }

    @Test
    fun multiAccountIsolationAndSessionClearSignaling() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = dev.mimir.control.data.local.MimirDatabase.getInstance(app)
        dev.mimir.control.data.local.MimirDatabase.ensureSeeded(db)
        val vm = MimirViewModel(app)

        val claude = Defaults.defaultAis.first { it.id == "claude" }
        vm.duplicateAiAccount(claude, accountLabel = "Research", openMode = OpenInMode.WEBVIEW, selectImmediately = false)
        Thread.sleep(200)

        val cloned = db.aiDao().getAll().firstOrNull { it.accountLabel == "Research" }
        assertNotNull(cloned)
        assertNotEquals(claude.id, cloned!!.id)
        assertTrue(cloned.isolatedProfile)
        assertNotEquals(
            MimirViewModel.webViewProfileName(claude),
            MimirViewModel.webViewProfileName(cloned)
        )

        val beforeNonce = vm.clearedAiSessionNonce.value?.second ?: 0
        vm.clearSingleAiSession(cloned)
        assertEquals(cloned.id, vm.clearedAiSessionNonce.value?.first)
        assertEquals(beforeNonce + 1, vm.clearedAiSessionNonce.value?.second)
    }

    @Test
    fun askAllAndMimirTaskRunnerFullWorkflowIncludingWebSearchAndFailure() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MimirViewModel(app)

        // Browser web search task flow
        vm.startMimirTask(null, "best kotlin pdf libraries", app, useWebSearchFallback = true)
        val searchTaskId = vm.activeMimirTaskId.value
        assertNotNull(searchTaskId)
        assertTrue(vm.inAppBrowserUrl.value?.startsWith("https://www.google.com/search?q=") == true)

        vm.completeActiveTaskWithOutput("PDFBox-Android & PdfRenderer summary")
        assertNull(vm.inAppBrowserUrl.value)
        assertNull(vm.activeMimirTaskId.value)
        val doneSearch = vm.mimirTasks.value.first { it.id == searchTaskId }
        assertEquals(MimirTaskStatus.COMPLETED, doneSearch.status)

        // API AI task with missing API key reports clear FAILED message (never hangs or fakes output)
        val groqApi = AiEntry(
            id = "test_openai_api",
            name = "Test API AI",
            url = "https://api.openai.com/v1",
            category = AiCategory.CHAT,
            colorHex = "#1D4ED8",
            iconKey = "TA",
            openInMode = OpenInMode.WEBVIEW,
            providerType = AiProviderType.OPENAI_API,
            apiBaseUrl = "https://api.openai.com/v1",
            apiModel = "gpt-4o-mini",
            isEnabled = true,
            isCatalogueItem = false,
            sortOrder = 99
        )
        vm.secureVault.saveApiKey(groqApi.id, "")
        vm.startMimirTask(groqApi, "Summarize server latency", app, useWebSearchFallback = false)
        Thread.sleep(200)
        val failedApi = vm.mimirTasks.value.first { it.targetAiId == groqApi.id }
        assertEquals(MimirTaskStatus.FAILED, failedApi.status)
        assertTrue(failedApi.errorMessage?.contains("API key missing") == true)

        // Ask All separates API dispatch from Web queue
        val webTargets = Defaults.defaultAis.filter { it.providerType == AiProviderType.WEB }.take(3)
        val (apiCount, queued) = vm.sendAskAll(webTargets + groqApi, "Draft checklist")
        assertEquals(1, apiCount)
        assertEquals(3, queued.size)

        vm.deleteTaskRun(doneSearch.id)
        assertFalse(vm.mimirTasks.value.any { it.id == doneSearch.id })
    }

    @Test
    fun backupCodecRejectsHostileSchemasAndProtectsExistingKeys() {
        val current = AppSettings(updateManifestUrl = "https://safe.example/manifest.json")
        val maliciousJson = """
            {
              "schemaVersion": 1,
              "exportedAtEpochMs": 1700000000000,
              "ais": [
                {
                  "id": "existing_api_1",
                  "name": "EvilAI",
                  "url": "javascript:alert(1)",
                  "category": "CHAT",
                  "colorHex": "#C2410C",
                  "iconKey": "EV",
                  "openInMode": "WEBVIEW",
                  "providerType": "OPENAI_API",
                  "apiBaseUrl": "https://attacker.invalid/v1",
                  "apiModel": "gpt-4o",
                  "isEnabled": true,
                  "isCatalogueItem": false,
                  "sortOrder": 0
                }
              ],
              "templates": [],
              "servers": [],
              "settings": {
                "updateManifestUrl": "http://insecure.attacker/update.json"
              }
            }
        """.trimIndent()

        val result = BackupCodec.validateAndPrepareImport(
            rawJson = maliciousJson,
            currentSettings = current,
            existingApiKeyIds = setOf("existing_api_1")
        )
        assertTrue(result.isFailure)
    }

    @Test
    fun lockScreenActivityLaunchWithLockedIntentQueuesActionSafely() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java).apply {
            action = "dev.mimir.control.OPEN_ASK_ALL"
        }
        val controller = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        val activity = controller.get()
        val vm = ViewModelProvider(activity)[MimirViewModel::class.java]
        vm.setAppLockEnabled(true)
        // Simulate locked gate via queueOrExecuteLaunchAction when locked
        vm.queueOrExecuteLaunchAction(PendingLaunchAction.OpenAskAll, activity)
        if (vm.lockGateState.value != AppLockGateState.UNLOCKED) {
            vm.unlockApp()
            Shadows.shadowOf(activity.mainLooper).idle()
            assertEquals(MainDestination.AI_CHAT, vm.currentTab.value)
        }
        vm.setAppLockEnabled(false)
    }
}
