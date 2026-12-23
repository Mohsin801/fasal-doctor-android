package pk.fasaldoctor.app.data.voice

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pk.fasaldoctor.app.domain.model.AppLanguage
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

/**
 * Reads advice aloud. Order of preference:
 * 1. Text-to-speech in the app language (Urdu: `ur-PK`), using an installed, offline voice when
 *    the engine has one. Google's engine is preferred when present, since it ships Urdu.
 * 2. For Urdu, a pre-recorded clip from `assets/voice/ur/` ([VoiceClips]) when the phone has no Urdu voice,
 *    or when speaking fails (e.g. only an online voice and no internet).
 *
 * One instance per screen (owned by its ViewModel); call [release] when done.
 */
class VoicePlayer @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    enum class Source { TTS, CLIP }

    sealed interface State {
        data object Idle : State
        data object Preparing : State
        data class Playing(val source: Source) : State
    }

    sealed interface Outcome {
        /** [voiceDataMissing]: the Urdu voice can be installed (offer [openVoiceInstall]). */
        data class Started(val source: Source, val voiceDataMissing: Boolean) : Outcome
        data class Unavailable(val voiceDataMissing: Boolean) : Outcome
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var ttsReady: CompletableDeferred<Boolean>? = null
    private var enginePackage: String? = null
    private var mediaPlayer: MediaPlayer? = null

    /** Bumped on every play/stop, so callbacks of an older session are ignored. */
    private val session = AtomicInteger()

    /** Clip to fall back to if the current TTS session fails, with its rate. */
    @Volatile private var pendingFallback: Pair<String, Float>? = null

    /**
     * Plays [parts] (sentences or list items, in order) in [language]. [clip] is the recorded
     * Urdu fallback for this advice (an asset path), if there is one. Must be called on the main thread.
     */
    suspend fun play(parts: List<String>, language: AppLanguage, clip: String?, rate: Float): Outcome {
        stop()
        val id = session.get()
        _state.value = State.Preparing

        val locale = language.locale
        val engine = if (ensureTts()) tts else null
        if (id != session.get()) return Outcome.Unavailable(voiceDataMissing = false) // stopped meanwhile

        val support = engine?.let { selectVoice(it, locale) } ?: Support.NONE
        val urduClip = clip?.takeIf { language == AppLanguage.URDU }

        if (engine != null && support == Support.READY) {
            pendingFallback = urduClip?.let { it to rate }
            if (speak(engine, parts, rate, id)) return Outcome.Started(Source.TTS, voiceDataMissing = false)
        }
        val missing = support == Support.MISSING_DATA
        if (urduClip != null && playClip(urduClip, rate, id)) return Outcome.Started(Source.CLIP, missing)
        _state.value = State.Idle
        return Outcome.Unavailable(missing)
    }

    fun stop() {
        session.incrementAndGet()
        pendingFallback = null
        tts?.stop()
        mediaPlayer?.run {
            runCatching { stop() }
            release()
        }
        mediaPlayer = null
        _state.value = State.Idle
    }

    fun release() {
        stop()
        tts?.shutdown()
        tts = null
        ttsReady = null
    }

    /** Opens the engine's "install voice data" screen. Returns false if there is none. */
    fun openVoiceInstall(): Boolean {
        val intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
            .apply { enginePackage?.let(::setPackage) }
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }

    // region Text-to-speech

    private suspend fun ensureTts(): Boolean {
        ttsReady?.let { return it.await() }
        val ready = CompletableDeferred<Boolean>()
        ttsReady = ready
        enginePackage = GOOGLE_TTS.takeIf(::isInstalled)
        tts = TextToSpeech(context, { status -> ready.complete(status == TextToSpeech.SUCCESS) }, enginePackage)
            .apply { setOnUtteranceProgressListener(progressListener) }
        val ok = ready.await()
        if (!ok) Log.w(TAG, "Text-to-speech engine failed to start")
        return ok
    }

    private enum class Support { READY, MISSING_DATA, NONE }

    /** Picks the best installed voice for [locale]: offline first, then the exact country. */
    private fun selectVoice(engine: TextToSpeech, locale: Locale): Support {
        val voices: Set<Voice> = runCatching { engine.voices }.getOrNull().orEmpty()
        val installed = voices.filter {
            it.locale.language == locale.language &&
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
        }
        val best = installed.minByOrNull {
            (if (it.isNetworkConnectionRequired) 2 else 0) + (if (it.locale.country == locale.country) 0 else 1)
        }
        if (best != null && runCatching { engine.setVoice(best) }.getOrNull() == TextToSpeech.SUCCESS) {
            return Support.READY
        }
        return when (runCatching { engine.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)) {
            TextToSpeech.LANG_AVAILABLE,
            TextToSpeech.LANG_COUNTRY_AVAILABLE,
            TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE,
            -> Support.READY
            TextToSpeech.LANG_MISSING_DATA -> Support.MISSING_DATA
            else -> Support.NONE
        }
    }

    private fun speak(engine: TextToSpeech, parts: List<String>, rate: Float, id: Int): Boolean {
        val chunks = parts.flatMap { it.chunked(TextToSpeech.getMaxSpeechInputLength() - 1) }.filter { it.isNotBlank() }
        if (chunks.isEmpty()) return false
        engine.setSpeechRate(rate)
        _state.value = State.Playing(Source.TTS)
        chunks.forEachIndexed { i, text ->
            val utteranceId = if (i == chunks.lastIndex) "$id$LAST_SUFFIX" else "$id-$i"
            val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            if (engine.speak(text, mode, null, utteranceId) != TextToSpeech.SUCCESS) {
                engine.stop()
                return false
            }
            if (i != chunks.lastIndex) engine.playSilentUtterance(PAUSE_MS, TextToSpeech.QUEUE_ADD, null)
        }
        return true
    }

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) {
            if (utteranceId == "${session.get()}$LAST_SUFFIX") {
                pendingFallback = null
                _state.value = State.Idle
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = onError(utteranceId, TextToSpeech.ERROR)

        override fun onError(utteranceId: String?, errorCode: Int) {
            val id = session.get()
            if (utteranceId?.substringBefore('-')?.removeSuffix(LAST_SUFFIX) != id.toString()) return
            Log.w(TAG, "Speech failed (error $errorCode); falling back to the recorded clip if any")
            val fallback = pendingFallback
            pendingFallback = null
            // Callbacks arrive on a binder thread; MediaPlayer and TextToSpeech are driven from main.
            android.os.Handler(context.mainLooper).post {
                if (id != session.get()) return@post
                tts?.stop()
                if (fallback == null || !playClip(fallback.first, fallback.second, id)) _state.value = State.Idle
            }
        }
    }

    // endregion

    /** Plays the bundled clip at asset path [clip]; false if it is missing or cannot play. */
    private fun playClip(clip: String, rate: Float, id: Int): Boolean {
        val player = MediaPlayer()
        try {
            context.assets.openFd(clip).use { player.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            player.prepare()
        } catch (e: Exception) {
            if (e !is java.io.FileNotFoundException) Log.w(TAG, "Cannot play $clip", e)
            player.release()
            return false
        }
        if (id != session.get()) {
            player.release()
            return false
        }
        mediaPlayer = player
        player.setOnCompletionListener {
            if (id == session.get()) stop()
        }
        _state.value = State.Playing(Source.CLIP)
        if (rate != 1f) runCatching { player.playbackParams = player.playbackParams.setSpeed(rate) }
        if (!player.isPlaying) player.start()
        return true
    }

    private fun isInstalled(packageName: String): Boolean = try {
        context.packageManager.getPackageInfo(packageName, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    private val AppLanguage.locale: Locale
        get() = when (this) {
            AppLanguage.URDU -> Locale.forLanguageTag("ur-PK")
            AppLanguage.ENGLISH -> Locale.US
        }

    private companion object {
        const val TAG = "VoicePlayer"
        const val GOOGLE_TTS = "com.google.android.tts"
        const val LAST_SUFFIX = "-last"
        const val PAUSE_MS = 350L
    }
}
