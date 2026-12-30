package com.neutts.studio

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Uses only Android TTS voices explicitly marked as not requiring a network connection. */
class AndroidSystemTtsEngineAdapter(private val context: Context) : TtsEngine {
    override val engineId = AndroidSystemTtsRegistry.ENGINE_ID
    override val capabilities = EngineCapabilities(
        languages = AndroidSystemTtsRegistry.LANGUAGES,
        supportsMultipleVoices = true,
        supportsVoiceCloning = false,
        supportsSpeakingStyles = false,
        supportsSpeedControl = true,
        supportsStreaming = false,
        supportsCancellation = true,
        supportsCpuThreadControl = false
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var tts: TextToSpeech? = null
    @Volatile private var selectedVoice: Voice? = null
    @Volatile private var activeLatch: CountDownLatch? = null
    @Volatile private var cancelled = false
    @Volatile private var error = ""

    override fun open(request: EngineSessionRequest): Boolean {
        close()
        error = ""
        cancelled = false
        val creationLatch = CountDownLatch(1)
        val initLatch = CountDownLatch(1)
        val initStatus = IntArray(1) { TextToSpeech.ERROR }
        val creationError = arrayOfNulls<String>(1)

        mainHandler.post {
            try {
                tts = TextToSpeech(context.applicationContext) { status ->
                    initStatus[0] = status
                    initLatch.countDown()
                }
            } catch (e: Exception) {
                creationError[0] = e.message ?: "Could not create Android's TTS service."
                initLatch.countDown()
            } finally {
                creationLatch.countDown()
            }
        }

        if (!creationLatch.await(10, TimeUnit.SECONDS)) {
            error = "Android TTS service creation timed out."
            return false
        }
        if (!initLatch.await(30, TimeUnit.SECONDS)) {
            error = "Android TTS service initialization timed out."
            close()
            return false
        }
        if (creationError[0] != null || initStatus[0] != TextToSpeech.SUCCESS) {
            error = creationError[0] ?: "Android TTS service could not initialize. Check the system TTS engine."
            close()
            return false
        }

        val engine = tts
        if (engine == null) {
            error = "Android TTS service is unavailable."
            return false
        }
        val language = request.language.trim().lowercase(Locale.ROOT)
        if (language !in AndroidSystemTtsRegistry.LANGUAGES) {
            error = "Unsupported Android system TTS language: $language."
            close()
            return false
        }

        val offline = engine.voices.orEmpty()
            .filter { !it.isNetworkConnectionRequired && it.locale.language.equals(language, true) }
            .sortedWith(
                compareBy<Voice> { if (it.locale.country.equals("IN", true)) 0 else 1 }
                    .thenByDescending { it.quality }
                    .thenBy { it.name }
            )
        if (offline.isEmpty()) {
            error = "No offline ${AndroidSystemTtsRegistry.languageName(language)} voice is installed. Use “Manage / install Android offline voice data”, then retry."
            close()
            return false
        }

        val preferred = if (request.voiceId != "auto") offline.firstOrNull { it.name == request.voiceId } else null
        val chosen = preferred ?: offline.first()
        if (engine.setVoice(chosen) != TextToSpeech.SUCCESS) {
            error = "Android TTS could not select the installed offline voice “${chosen.name}”."
            close()
            return false
        }
        selectedVoice = chosen
        return true
    }

    override fun synthesize(request: SpeechRequest): AudioBuffer? {
        val engine = tts
        if (engine == null || selectedVoice == null) {
            error = "Open Android System TTS and select an installed offline voice first."
            return null
        }
        if (request.text.isBlank()) {
            error = "Enter text before generating speech."
            return null
        }
        error = ""
        if (cancelled) {
            error = "Speech generation cancelled by user."
            return null
        }
        val output = File(context.cacheDir, "android-tts-${UUID.randomUUID()}.wav")
        val latch = CountDownLatch(1)
        activeLatch = latch
        val utteranceId = UUID.randomUUID().toString()
        val callbackError = AtomicReference<String?>(null)

        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) {
                if (id == utteranceId) latch.countDown()
            }
            override fun onError(id: String?) {
                if (id == utteranceId) {
                    callbackError.set("Android TTS failed while synthesizing this section.")
                    latch.countDown()
                }
            }
            override fun onError(id: String?, errorCode: Int) {
                if (id == utteranceId) {
                    callbackError.set("Android TTS failed with error code $errorCode.")
                    latch.countDown()
                }
            }
            override fun onStop(id: String?, interrupted: Boolean) {
                if (id == utteranceId) latch.countDown()
            }
        })

        try {
            val speed = (request.speed ?: 1.0f).coerceIn(0.5f, 2.0f)
            if (engine.setSpeechRate(speed) != TextToSpeech.SUCCESS) {
                error = "Android TTS rejected the selected speaking speed."
                return null
            }
            if (cancelled) {
                error = "Speech generation cancelled by user."
                return null
            }
            val result = engine.synthesizeToFile(request.text, Bundle(), output, utteranceId)
            if (result != TextToSpeech.SUCCESS) {
                error = "Android TTS could not start audio synthesis."
                return null
            }
            if (!latch.await(180, TimeUnit.SECONDS)) {
                error = "Android TTS did not finish this section within three minutes."
                return null
            }
            if (cancelled) {
                error = "Speech generation cancelled by user."
                return null
            }
            if (callbackError.get() != null) {
                error = callbackError.get() ?: "Android TTS synthesis failed."
                return null
            }
            if (!output.isFile || output.length() <= 44L) {
                error = "Android TTS completed without producing a valid audio file."
                return null
            }
            val samples = AudioFileDecoder.decode(context, Uri.fromFile(output))
            if (samples.isEmpty()) {
                error = "Android TTS produced an empty audio section."
                return null
            }
            return AudioBuffer(samples, 24000, 1)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            error = "Android TTS synthesis was interrupted."
            return null
        } catch (e: Exception) {
            error = e.message ?: "Could not decode audio returned by Android TTS."
            return null
        } finally {
            activeLatch = null
            output.delete()
        }
    }

    override fun cancel() {
        cancelled = true
        try { tts?.stop() } catch (_: Exception) {}
        activeLatch?.countDown()
    }

    override fun lastError(): String = error

    override fun close() {
        cancelled = true
        activeLatch?.countDown()
        val current = tts
        tts = null
        selectedVoice = null
        try { current?.stop() } catch (_: Exception) {}
        try { current?.shutdown() } catch (_: Exception) {}
    }
}
