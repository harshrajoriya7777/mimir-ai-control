package dev.mimir.control

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.data.model.AiCategory
import dev.mimir.control.data.model.AiEntry
import dev.mimir.control.data.model.AiProviderType
import dev.mimir.control.data.model.MimirTaskStatus
import dev.mimir.control.data.model.OpenInMode
import dev.mimir.control.ui.MimirViewModel
import dev.mimir.control.voice.VoiceCommandRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoiceCommandTest {

    @Test
    fun routesVoiceCommandStrictlyToCommandedAiWithoutRewritingInstruction() {
        val workChatGpt = Defaults.defaultAis.first { it.id == "chatgpt" }.copy(
            id = "chatgpt_work",
            accountLabel = "Work"
        )
        val ais = Defaults.defaultAis + workChatGpt

        val r1 = VoiceCommandRouter.route("Ask Claude to explain Kotlin coroutines cleanly", ais)
        assertTrue(r1.matchedByCommand)
        assertEquals("claude", r1.targetAi?.id)
        assertEquals("explain Kotlin coroutines cleanly", r1.instruction)

        val r2 = VoiceCommandRouter.route("Hey Mimir, tell ChatGPT Work: draft Q4 release notes", ais)
        assertTrue(r2.matchedByCommand)
        assertEquals("chatgpt_work", r2.targetAi?.id)
        assertEquals("draft Q4 release notes", r2.instruction)

        // When no AI prefix is present, keep the entire spoken text verbatim and use fallback
        val fallback = Defaults.defaultAis.first { it.id == "gemini" }
        val r3 = VoiceCommandRouter.route("Compare WireGuard latency against Tailscale", ais, fallbackAi = fallback)
        assertFalse(r3.matchedByCommand)
        assertEquals("gemini", r3.targetAi?.id)
        assertEquals("Compare WireGuard latency against Tailscale", r3.instruction)
    }

    @Test
    fun sanitizesMarkdownAndSplitsLongResponsesWithinTtsLimit() {
        val spoken = VoiceCommandRouter.sanitizeForSpeech(
            "### Answer\n**Rust** ensures [memory safety](https://rust-lang.org) via `ownership`."
        )
        assertEquals("Answer Rust ensures memory safety via ownership.", spoken)

        val longText = List(120) { "Sentence number $it is spoken verbatim by Android TTS." }.joinToString(" ")
        val chunks = VoiceCommandRouter.splitSpeechChunks(longText, maxChars = 600)
        assertTrue(chunks.size > 2)
        assertTrue(chunks.all { it.length <= 600 })
    }

    @Test
    fun voiceDispatchTargetsOnlyCommandedAiAndSpeaksReturnedResponse() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MimirViewModel(app)
        val muse = Defaults.defaultAis.first { it.id == "muse" }
        val claude = Defaults.defaultAis.first { it.id == "claude" }

        vm.applyVoiceTranscript("Ask Claude what is SSH port forwarding")
        assertEquals("claude", vm.voiceTargetAiId.value)
        assertEquals("what is SSH port forwarding", vm.voiceInstructionText.value)

        // Dispatch strictly to Claude (not Muse or Ask All) with speakResponse = true
        val taskId = vm.dispatchVoiceCommand(claude, "what is SSH port forwarding", app, speakResponse = true)
        assertTrue(taskId != null)
        assertFalse(vm.askAllMode.value)
        assertEquals("claude", vm.selectedAiId.value)
        assertTrue(muse.id != vm.selectedAiId.value)

        val pendingTask = vm.mimirTasks.value.first { it.id == taskId }
        assertTrue(pendingTask.speakOutput)
        assertEquals("what is SSH port forwarding", pendingTask.taskPrompt)

        // Simulate returning the AI's reply and verify voiceSpeaker is triggered with exact response
        vm.completeActiveTaskWithOutput("SSH port forwarding maps a local port through an encrypted tunnel.", customTaskId = taskId)
        val completed = vm.mimirTasks.value.first { it.id == taskId }
        assertEquals(MimirTaskStatus.COMPLETED, completed.status)
        assertEquals("SSH port forwarding maps a local port through an encrypted tunnel.", vm.lastSpokenText.value)
        assertEquals("Claude says", vm.speakingTitle.value)
        assertTrue(vm.isSpeaking.value)

        vm.stopSpeaking()
        assertFalse(vm.isSpeaking.value)
    }

    @Test
    fun directVoiceCommandWithApiAiMissingKeySpeaksErrorHonestly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MimirViewModel(app)
        val apiAi = AiEntry(
            id = "voice_api_test",
            name = "CustomLLM",
            url = "https://api.test.invalid",
            category = AiCategory.CODING,
            colorHex = "#3358E6",
            iconKey = "CL",
            openInMode = OpenInMode.WEBVIEW,
            providerType = AiProviderType.OPENAI_API,
            apiBaseUrl = "https://api.test.invalid/v1",
            apiModel = "custom-1",
            isEnabled = true
        )

        val taskId = vm.dispatchVoiceCommand(apiAi, "Ping check", app, speakResponse = true)
        assertTrue(taskId != null)
        repeat(60) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            if (vm.mimirTasks.value.first { it.id == taskId }.status == MimirTaskStatus.FAILED) return@repeat
            Thread.sleep(50)
        }
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val failed = vm.mimirTasks.value.first { it.id == taskId }
        assertEquals(MimirTaskStatus.FAILED, failed.status)
        assertTrue(failed.errorMessage?.contains("API key missing") == true)
        assertEquals("CustomLLM error", vm.speakingTitle.value)
        vm.stopSpeaking()
    }
}
