package dev.mimir.control.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dev.mimir.control.data.model.AiEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

data class ParsedVoiceCommand(
    val targetAi: AiEntry?,
    val instruction: String,
    val rawTranscript: String,
    val matchedByCommand: Boolean
)

/**
 * Pure deterministic voice command router and speech text helper.
 * Routes spoken instructions strictly to the commanded AI without any local LLM reasoning or prompt rewriting.
 */
object VoiceCommandRouter {

    private val leadingActionVerbs = listOf(
        "hey mimir",
        "ok mimir",
        "hi mimir",
        "mimir",
        "please"
    )

    private val directVerbs = listOf(
        "send to",
        "forward to",
        "route to",
        "command",
        "ask",
        "tell",
        "use",
        "hey",
        "hi"
    )

    private val connectorWords = listOf("to", "about", "for")

    fun route(
        transcript: String,
        enabledAis: List<AiEntry>,
        fallbackAi: AiEntry? = null
    ): ParsedVoiceCommand {
        val raw = transcript.trim()
        if (raw.isEmpty() || enabledAis.isEmpty()) {
            return ParsedVoiceCommand(
                targetAi = fallbackAi ?: enabledAis.firstOrNull(),
                instruction = raw,
                rawTranscript = raw,
                matchedByCommand = false
            )
        }

        var working = raw
        var strippedPrefix = true
        while (strippedPrefix) {
            strippedPrefix = false
            val lower = working.lowercase(Locale.ROOT)
            for (prefix in leadingActionVerbs) {
                if (lower.startsWith(prefix)) {
                    val rest = working.substring(prefix.length).trimStart(' ', ',', ':', ';', '-')
                    if (rest.isNotEmpty()) {
                        working = rest
                        strippedPrefix = true
                        break
                    }
                }
            }
        }

        // Build candidate match names sorted longest-first so "ChatGPT Work" matches before "ChatGPT"
        val candidates = enabledAis.flatMap { ai ->
            buildList {
                if (ai.accountLabel.isNotBlank()) {
                    add("${ai.name.trim()} ${ai.accountLabel.trim()}" to ai)
                    add(ai.accountLabel.trim() to ai)
                }
                add(ai.name.trim() to ai)
            }
        }.filter { it.first.isNotBlank() }
            .sortedByDescending { it.first.length }

        // Check "<verb> <AI> [to|about|for|:|,] <instruction>"
        val workingLower = working.lowercase(Locale.ROOT)
        for (verb in directVerbs) {
            if (workingLower.startsWith("$verb ")) {
                val afterVerb = working.substring(verb.length).trimStart(' ', ',', ':')
                val matched = matchLeadingAi(afterVerb, candidates)
                if (matched != null) {
                    val (ai, restAfterAi) = matched
                    val instruction = stripOptionalConnector(restAfterAi)
                    return ParsedVoiceCommand(
                        targetAi = ai,
                        instruction = instruction,
                        rawTranscript = raw,
                        matchedByCommand = true
                    )
                }
            }
        }

        // Check direct address "<AI>, <instruction>" or "<AI>: <instruction>" or "<AI> <instruction>"
        val directMatched = matchLeadingAi(working, candidates)
        if (directMatched != null) {
            val (ai, restAfterAi) = directMatched
            val instruction = stripOptionalConnector(restAfterAi)
            if (instruction.isNotEmpty()) {
                return ParsedVoiceCommand(
                    targetAi = ai,
                    instruction = instruction,
                    rawTranscript = raw,
                    matchedByCommand = true
                )
            }
        }

        // No explicit AI name in voice transcript -> keep entire spoken text verbatim for chosen target
        return ParsedVoiceCommand(
            targetAi = fallbackAi ?: enabledAis.firstOrNull(),
            instruction = raw,
            rawTranscript = raw,
            matchedByCommand = false
        )
    }

    private fun matchLeadingAi(
        input: String,
        candidates: List<Pair<String, AiEntry>>
    ): Pair<AiEntry, String>? {
        val lower = input.lowercase(Locale.ROOT)
        for ((label, ai) in candidates) {
            val labelLower = label.lowercase(Locale.ROOT)
            if (lower.startsWith(labelLower)) {
                val nextIndex = label.length
                val boundaryOk = nextIndex >= input.length ||
                    input[nextIndex] in charArrayOf(' ', ',', ':', ';', '-', '.', '!', '?')
                if (boundaryOk) {
                    val remainder = input.substring(nextIndex).trimStart(' ', ',', ':', ';', '-')
                    return ai to remainder
                }
            }
        }
        return null
    }

    private fun stripOptionalConnector(input: String): String {
        val trimmed = input.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        for (conn in connectorWords) {
            if (lower.startsWith("$conn ")) {
                val rest = trimmed.substring(conn.length).trimStart(' ', ',', ':')
                if (rest.isNotEmpty()) return rest
            }
        }
        return trimmed
    }

    /**
     * Strips markdown punctuation gently so Android TTS reads the exact AI answer naturally without altering words.
     */
    fun sanitizeForSpeech(rawText: String): String {
        return rawText
            .replace(Regex("""```[a-zA-Z0-9_-]*\n?"""), " ")
            .replace("```", " ")
            .replace(Regex("""\[([^\]]+)\]\([^)]+\)"""), "$1")
            .replace(Regex("""[*`~]+"""), "")
            .replace(Regex("""^\s*[#>*-]+\s*""", RegexOption.MULTILINE), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    /**
     * Splits long AI answers at sentence boundaries within Android TTS's per-utterance character limit.
     */
    fun splitSpeechChunks(cleanText: String, maxChars: Int = 3400): List<String> {
        val text = cleanText.trim()
        if (text.isEmpty()) return emptyList()
        if (text.length <= maxChars) return listOf(text)

        val chunks = mutableListOf<String>()
        var idx = 0
        while (idx < text.length) {
            val endLimit = (idx + maxChars).coerceAtMost(text.length)
            if (endLimit == text.length) {
                chunks += text.substring(idx).trim()
                break
            }
            var breakPos = text.lastIndexOfAny(charArrayOf('.', '!', '?', '\n'), endLimit - 1)
            if (breakPos <= idx + maxChars / 2) {
                breakPos = text.lastIndexOf(' ', endLimit - 1)
            }
            if (breakPos <= idx) {
                breakPos = endLimit
            } else {
                breakPos += 1
            }
            chunks += text.substring(idx, breakPos).trim()
            idx = breakPos
        }
        return chunks.filter { it.isNotEmpty() }
    }
}

/**
 * Android TextToSpeech speaker wrapper that speaks AI replies aloud immediately and exposes live playback state.
 */
class MimirVoiceSpeaker(private val appContext: Context) {

    private var tts: TextToSpeech? = null
    private var ttsInitialized = false
    private var pendingChunks: List<String> = emptyList()
    private var activeFinalUtteranceId: String? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _speakingTitle = MutableStateFlow<String?>(null)
    val speakingTitle: StateFlow<String?> = _speakingTitle.asStateFlow()

    private val _lastSpokenText = MutableStateFlow<String?>(null)
    val lastSpokenText: StateFlow<String?> = _lastSpokenText.asStateFlow()

    private val _ttsError = MutableStateFlow<String?>(null)
    val ttsError: StateFlow<String?> = _ttsError.asStateFlow()

    private fun ensureInitialized() {
        if (tts != null) return
        runCatching {
            tts = TextToSpeech(appContext.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts ?: return@TextToSpeech
                    val langRes = runCatching { engine.setLanguage(Locale.getDefault()) }
                        .getOrDefault(TextToSpeech.LANG_MISSING_DATA)
                    if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                        runCatching { engine.setLanguage(Locale.US) }
                    }
                    ttsInitialized = true
                    _ttsError.value = null
                    val queued = pendingChunks
                    if (queued.isNotEmpty()) {
                        pendingChunks = emptyList()
                        enqueueChunks(queued)
                    }
                } else {
                    ttsInitialized = false
                    _isSpeaking.value = false
                    _ttsError.value = "Text-to-speech engine unavailable on this device."
                }
            }.apply {
                setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == null || utteranceId == activeFinalUtteranceId) {
                            _isSpeaking.value = false
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _isSpeaking.value = false
                    }
                })
            }
        }.onFailure {
            _isSpeaking.value = false
            _ttsError.value = it.message ?: "Speech output unavailable"
        }
    }

    fun speak(title: String, rawText: String) {
        val clean = VoiceCommandRouter.sanitizeForSpeech(rawText)
        if (clean.isEmpty()) return
        val maxLen = runCatching { TextToSpeech.getMaxSpeechInputLength() }
            .getOrDefault(3400)
            .coerceIn(1000, 3800)
        val chunks = VoiceCommandRouter.splitSpeechChunks(clean, maxLen)
        if (chunks.isEmpty()) return

        _speakingTitle.value = title
        _lastSpokenText.value = rawText.trim()
        _ttsError.value = null
        _isSpeaking.value = true

        ensureInitialized()
        if (!ttsInitialized) {
            pendingChunks = chunks
            return
        }
        enqueueChunks(chunks)
    }

    private fun enqueueChunks(chunks: List<String>) {
        val engine = tts ?: return
        var lastId = ""
        chunks.forEachIndexed { idx, chunk ->
            val uid = "mimir_tts_${UUID.randomUUID()}"
            lastId = uid
            val mode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, uid)
            }
            runCatching {
                engine.speak(chunk, mode, params, uid)
            }
        }
        activeFinalUtteranceId = lastId
    }

    fun replay() {
        val title = _speakingTitle.value ?: "AI Response"
        val txt = _lastSpokenText.value ?: return
        speak(title, txt)
    }

    fun stop() {
        pendingChunks = emptyList()
        activeFinalUtteranceId = null
        _isSpeaking.value = false
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        ttsInitialized = false
    }
}
