package com.materialapps.reader.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.*
import java.util.Locale

/**
 * Controller around the Android system [TextToSpeech] engine for read-aloud playback.
 *
 * No speech model is bundled (0 MB added) and this API does not itself require the
 * `INTERNET` permission. Voice and language availability vary by engine (for example
 * Google Speech Services versus Pico) and by device, so callers should prefer a voice
 * from [offlineVoices] when offline playback matters and should handle the
 * `onReady(false)` case when the default locale is missing or unsupported.
 *
 * Sentences are spoken one at a time under the utterance id `sentence-N`, where `N` is
 * the sentence's index in the list passed to [speakSentences]. When an utterance
 * finishes, [onSentenceDone] is invoked with that original index so the UI can highlight
 * or advance the current sentence. The callback arrives on a TTS binder thread, not on
 * the main thread: the UI must hop to the main thread (for example via its coroutine
 * scope or Compose state) before touching UI state.
 *
 * Pause is represented by [stop]; there is no separate pause operation. To resume, the
 * UI calls [speakSentences] again with the remaining sentences. Indices reported after
 * such a resume are positions in the list passed to that later call, so a UI resuming
 * from an offset must add that offset itself if it needs document-global indices.
 *
 * Nothing about the spoken text is logged.
 *
 * @param context any context; only its application context is retained.
 * @param onSentenceDone invoked on a TTS binder thread with the original caller index
 * of a sentence that finished speaking.
 * @param onReady invoked once engine initialisation settles: `true` only when
 * initialisation succeeded and the default locale is available.
 */
class ReaderTts(
    context: Context,
    private val onSentenceDone: (sentenceIndex: Int) -> Unit,
    private val onReady: (success: Boolean) -> Unit,
) {
    private val appContext: Context = context.applicationContext

    private var tts: TextToSpeech? = null

    /**
     * Whether the engine finished initialising with an available default locale.
     * Remains `false` until that point and after [shutdown].
     */
    var isReady: Boolean = false
        private set

    private var isShutdown: Boolean = false

    // Last requested rate/pitch, coerced and reapplied to the engine whenever a
    // voice changes and again when the engine becomes ready.
    private var speechRate: Float = 1.0f
    private var speechPitch: Float = 1.0f

    // Last requested book language tag, applied at init-ready when set before
    // the engine is ready (see setBookLanguage).
    private var pendingLanguage: String? = null

    private val queueLock = Any()

    // Pending (originalIndex, text) pairs for the current speakSentences() call.
    // originalIndex is the position in the caller's list, so blank sentences skipped
    // by speakSentences() do not shift the indices reported for the remaining ones.
    private val pendingQueue = mutableListOf<Pair<Int, String>>()

    init {
        tts = TextToSpeech(appContext) { status ->
            if (isShutdown) {
                isReady = false
                runCatching { onReady(false) }
            } else if (status == TextToSpeech.SUCCESS) {
                // `tts` is assigned before this listener runs in normal engine
                // operation; read it back through the qualified this because the
                // lambda still refers to the enclosing ReaderTts instance.
                val engine = this@ReaderTts.tts
                if (engine == null) {
                    isReady = false
                    runCatching { onReady(false) }
                } else {
                    val languageResult = engine.setLanguage(Locale.getDefault())
                    val languageAvailable =
                        languageResult != TextToSpeech.LANG_MISSING_DATA &&
                            languageResult != TextToSpeech.LANG_NOT_SUPPORTED
                    isReady = languageAvailable
                    if (languageAvailable) {
                        // Compile-check note for the cloud build: the String-based
                        // UtteranceProgressListener callbacks below are overridden on
                        // purpose. Do not add Bundle overloads without first verifying
                        // them against the SDK stubs used by that build.
                        engine.setOnUtteranceProgressListener(
                            object : UtteranceProgressListener() {
                                override fun onStart(utteranceId: String) {
                                    // No-op: the fixed API advances/highlights on done.
                                }

                                override fun onDone(utteranceId: String) {
                                    this@ReaderTts.handleUtteranceDone(utteranceId)
                                }

                                override fun onError(utteranceId: String) {
                                    this@ReaderTts.handleUtteranceError(utteranceId)
                                }
                            },
                        )
                        engine.setSpeechRate(speechRate)
                        engine.setPitch(speechPitch)
                        // Apply a book language requested before init finished
                        // BEFORE the onReady callback, so the UI sees the
                        // correct voice when it reports readiness.
                        pendingLanguage?.let { pending ->
                            this@ReaderTts.applyLanguage(
                                Locale.forLanguageTag(pending.trim()),
                            )
                        }
                    }
                    runCatching { onReady(languageAvailable) }
                }
            } else {
                isReady = false
                runCatching { onReady(false) }
            }
        }
    }

    /**
     * All voices advertised by the engine, sorted by voice name.
     *
     * Empty until [isReady] is true (and whenever the engine reports no voice set).
     */
    fun availableVoices(): List<Voice> {
        if (!isReady) {
            return emptyList()
        }
        val engine = tts ?: return emptyList()
        val voices = engine.voices ?: return emptyList()
        return voices.sortedBy { it.name }
    }

    /**
     * Voices that do not require a network connection, sorted by name.
     *
     * Prefer one of these when offline read-aloud is required; whether a voice is
     * truly usable offline still depends on the installed engine and its data.
     */
    fun offlineVoices(): List<Voice> {
        return availableVoices().filter { !it.isNetworkConnectionRequired }
    }

    /**
     * Applies [voice] to the engine, then reapplies the current rate and pitch.
     *
     * @return the engine result ([TextToSpeech.SUCCESS] on success), or
     * [TextToSpeech.ERROR] if this controller has no live engine.
     */
    fun setVoice(voice: Voice): Int {
        if (isShutdown) {
            return TextToSpeech.ERROR
        }
        val engine = tts ?: return TextToSpeech.ERROR
        val result = engine.setVoice(voice)
        engine.setSpeechRate(speechRate)
        engine.setPitch(speechPitch)
        return result
    }

    /**
     * Prefers the book's own language over the device default for speech.
     *
     * A non-blank [languageTag] (e.g. "en-us" from the parsed book) takes
     * precedence: it is remembered as pending and, once the engine is
     * [isReady], applied immediately via [applyLanguage] (which also picks a
     * matching offline-or-online voice by language). When called before the
     * engine is ready the tag is stored and applied on the init-ready path,
     * before the ready callback fires. A null/blank tag is a no-op returning
     * [TextToSpeech.ERROR] and never changes the engine language. When the
     * engine does not support the book language, [applyLanguage] keeps the
     * engine's device-default voice as the fallback.
     *
     * @return the engine language result, or [TextToSpeech.ERROR] when there
     * is no live ready engine yet (the pending tag is still applied later).
     */
    fun setBookLanguage(languageTag: String?): Int {
        if (languageTag.isNullOrBlank()) {
            return TextToSpeech.ERROR
        }
        pendingLanguage = languageTag.trim()
        val engine = tts
        if (engine == null || !isReady) {
            return TextToSpeech.ERROR
        }
        return applyLanguage(Locale.forLanguageTag(languageTag.trim()))
    }

    /**
     * Applies [locale] to the engine and, on success, selects a voice whose
     * language matches it (preferring non-network voices, then higher
     * quality). On [TextToSpeech.LANG_MISSING_DATA] or
     * [TextToSpeech.LANG_NOT_SUPPORTED] the engine's current (device-default)
     * voice is kept — a mismatched voice is never forced.
     */
    private fun applyLanguage(locale: Locale): Int {
        val t = tts ?: return TextToSpeech.ERROR
        val result = t.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA ||
            result == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            return result
        }
        val voice = t.voices?.filter {
            it.locale.language.equals(locale.language, ignoreCase = true)
        }?.sortedWith(
            compareBy<Voice> { it.isNetworkConnectionRequired }
                .thenByDescending { it.quality },
        )?.firstOrNull()
        if (voice != null) {
            t.setVoice(voice)
        }
        return result
    }

    /**
     * Sets the speech rate, coerced to `0.5..2.0`, and applies it if possible.
     *
     * The coerced value is remembered and reapplied when the engine becomes ready
     * and whenever [setVoice] succeeds in applying a voice.
     */
    fun setRate(rate: Float) {
        speechRate = rate.coerceIn(0.5f, 2.0f)
        tts?.setSpeechRate(speechRate)
    }

    /**
     * Sets the pitch, coerced to `0.5..1.5`, and applies it if possible.
     *
     * The coerced value is remembered and reapplied when the engine becomes ready
     * and whenever [setVoice] succeeds in applying a voice.
     */
    fun setPitch(pitch: Float) {
        speechPitch = pitch.coerceIn(0.5f, 1.5f)
        tts?.setPitch(speechPitch)
    }

    /**
     * Replaces any current playback with [sentences], spoken in list order.
     *
     * The caller passes pre-split sentences (see [SentenceSplitter.split]). Each
     * sentence is trimmed; blank sentences are skipped while the remaining ones keep
     * their original positions from [sentences], which are the indices encoded in
     * the `sentence-N` utterance ids and later reported to the done callback. An
     * empty list, a list containing only blanks, a shut-down controller, or a
     * controller that is not [isReady] yet is a no-op. Current playback is stopped
     * before the new queue is spoken.
     */
    fun speakSentences(sentences: List<String>) {
        if (sentences.isEmpty()) {
            return
        }
        val prepared: List<Pair<Int, String>> = sentences
            .mapIndexed { originalIndex, sentence -> originalIndex to sentence.trim() }
            .filter { it.second.isNotEmpty() }
        if (prepared.isEmpty() || isShutdown || !isReady) {
            return
        }
        val engine = tts ?: return

        stop()
        synchronized(queueLock) {
            pendingQueue.clear()
            pendingQueue.addAll(prepared)
        }

        val params = Bundle()
        for ((originalIndex, sentence) in prepared) {
            engine.speak(
                sentence,
                TextToSpeech.QUEUE_ADD,
                params,
                UTTERANCE_PREFIX + originalIndex,
            )
        }
    }

    /**
     * Stops current speech and clears the pending queue.
     *
     * This also resets the internal playback position: no current index is exposed
     * by this class, and done callbacks for utterances cleared here are suppressed.
     * The UI owns its own index/highlight state and should reset it when it calls
     * this; to resume afterwards it calls [speakSentences] with the remaining
     * sentences (see the class KDoc about index offsets after a resume).
     */
    fun stop() {
        synchronized(queueLock) {
            pendingQueue.clear()
        }
        tts?.stop()
    }

    /**
     * Stops playback and shuts the engine down. Safe to call more than once;
     * subsequent calls are no-ops.
     */
    fun shutdown() {
        if (isShutdown) {
            return
        }
        isShutdown = true
        isReady = false
        stop()
        val engine = tts
        tts = null
        engine?.shutdown()
    }

    private fun handleUtteranceDone(utteranceId: String) {
        val originalIndex = parseOriginalIndex(utteranceId) ?: return
        val removed = synchronized(queueLock) {
            val position = pendingQueue.indexOfFirst { it.first == originalIndex }
            if (position >= 0) {
                pendingQueue.removeAt(position)
            } else {
                null
            }
        }
        // Only report completion for utterances still in the live queue. If stop()
        // cleared the queue first, this utterance belongs to discarded playback.
        if (removed != null) {
            runCatching { onSentenceDone(originalIndex) }
        }
    }

    private fun handleUtteranceError(utteranceId: String) {
        val originalIndex = parseOriginalIndex(utteranceId) ?: return
        synchronized(queueLock) {
            val position = pendingQueue.indexOfFirst { it.first == originalIndex }
            if (position >= 0) {
                pendingQueue.removeAt(position)
            }
        }
        // Deliberately no onSentenceDone callback: a failed sentence is dropped
        // from the queue and the UI is not told that it completed.
    }

    private fun parseOriginalIndex(utteranceId: String): Int? {
        if (!utteranceId.startsWith(UTTERANCE_PREFIX)) {
            return null
        }
        return utteranceId.substring(UTTERANCE_PREFIX.length).toIntOrNull()
    }

    private companion object {
        const val UTTERANCE_PREFIX = "sentence-"
    }
}

/**
 * Splits paragraph text into sentences using deterministic, manual scanning.
 *
 * Heuristics (kept intentionally simple and unit-testable):
 * - Newlines and carriage returns are treated as spaces before scanning.
 * - A boundary occurs after `.`, `!`, `?`, or `…` when the terminator is at the end
 *   of the text or is followed by whitespace and then an uppercase letter, a digit,
 *   or an opening quote (`"`, `'`, `“`, `‘`). The terminator stays attached to its
 *   sentence, as do immediately following closing quotes/brackets.
 * - A `.` ending a known abbreviation (such as `Mr.`, `Dr.`, `vs.`, `etc.`) or a
 *   single letter (an initial, or the trailing letter of `e.g.`/`i.e.`) never ends
 *   a sentence. This is unconditional: `etc. She...` stays merged, for example.
 * - Runs such as `...` or `?!` split only after their final terminator because the
 *   earlier characters are not followed by whitespace/end.
 * - Sentences are trimmed, empty fragments are dropped, and a trailing fragment
 *   without a terminator is kept as a sentence. Paragraph-internal lowercase
 *   continuations after a terminator do not split.
 *
 * Pure Kotlin standard library only; no regular expressions are used.
 */
object SentenceSplitter {

    private val abbreviations: Set<String> = setOf(
        "approx",
        "corp",
        "dept",
        "dr",
        "etc",
        "fig",
        "govt",
        "inc",
        "jr",
        "ltd",
        "mr",
        "mrs",
        "ms",
        "mt",
        "no",
        "prof",
        "sr",
        "st",
        "univ",
        "vs",
    )

    fun split(text: String): List<String> {
        if (text.isBlank()) {
            return emptyList()
        }

        val normalized = buildString(text.length) {
            for (ch in text) {
                append(if (ch == '\n' || ch == '\r') ' ' else ch)
            }
        }

        val sentences = mutableListOf<String>()
        var start = 0
        var index = 0
        while (index < normalized.length) {
            val ch = normalized[index]
            if (ch == '.' || ch == '!' || ch == '?' || ch == '…') {
                var end = index
                while (end + 1 < normalized.length && isClosingCharacter(normalized[end + 1])) {
                    end++
                }
                val abbreviation = ch == '.' && isAbbreviationEnding(normalized, index)
                if (!abbreviation && isBoundary(normalized, end)) {
                    val sentence = normalized.substring(start, end + 1).trim()
                    if (sentence.isNotEmpty()) {
                        sentences.add(sentence)
                    }
                    start = end + 1
                    index = end + 1
                    continue
                }
            }
            index++
        }

        val tail = normalized.substring(start).trim()
        if (tail.isNotEmpty()) {
            sentences.add(tail)
        }
        return sentences
    }

    private fun isBoundary(normalized: String, terminatorEnd: Int): Boolean {
        var nextIndex = terminatorEnd + 1
        if (nextIndex >= normalized.length) {
            return true
        }
        if (!normalized[nextIndex].isWhitespace()) {
            return false
        }
        while (nextIndex < normalized.length && normalized[nextIndex].isWhitespace()) {
            nextIndex++
        }
        if (nextIndex >= normalized.length) {
            return true
        }
        val next = normalized[nextIndex]
        return next.isUpperCase() ||
            next.isDigit() ||
            next == '"' ||
            next == '\'' ||
            next == '“' ||
            next == '‘'
    }

    private fun isClosingCharacter(ch: Char): Boolean {
        return ch == '"' ||
            ch == '\'' ||
            ch == '”' ||
            ch == '’' ||
            ch == ')' ||
            ch == ']'
    }

    private fun isAbbreviationEnding(normalized: String, dotIndex: Int): Boolean {
        var wordStart = dotIndex
        while (wordStart > 0 && normalized[wordStart - 1].isLetter()) {
            wordStart--
        }
        if (wordStart == dotIndex) {
            return false
        }
        // A one-letter word is an initial (or the trailing letter of e.g./i.e.).
        if (dotIndex - wordStart == 1) {
            return true
        }
        val word = buildString(dotIndex - wordStart) {
            for (position in wordStart until dotIndex) {
                append(normalized[position].lowercaseChar())
            }
        }
        return word in abbreviations
    }
}
