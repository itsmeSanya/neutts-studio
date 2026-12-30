package com.neutts.studio

import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsCallback
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class SupertonicEngineAdapter : TtsEngine {
    override val engineId: String = SupertonicRegistry.ENGINE_ID
    override val capabilities = EngineCapabilities(
        languages = SupertonicRegistry.LANGUAGES,
        supportsMultipleVoices = true,
        supportsVoiceCloning = false,
        supportsSpeakingStyles = false,
        supportsSpeedControl = true,
        supportsStreaming = false,
        supportsCancellation = true,
        supportsCpuThreadControl = true
    )

    private var tts: OfflineTts? = null
    private val cancellationRequested = AtomicBoolean(false)
    @Volatile private var error = ""

    override fun open(request: EngineSessionRequest): Boolean {
        close()
        cancellationRequested.set(false)
        error = ""
        return try {
            val root = request.modelDirectory
            fun modelFile(sourceName: String): String {
                val file = File(root, SupertonicRegistry.installedFileName(sourceName))
                if (!file.isFile || file.length() <= 0L) {
                    throw IllegalStateException("Supertonic model asset is missing: ${file.name}")
                }
                return file.absolutePath
            }
            val supertonic = OfflineTtsSupertonicModelConfig.builder()
                .setDurationPredictor(modelFile("duration_predictor.int8.onnx"))
                .setTextEncoder(modelFile("text_encoder.int8.onnx"))
                .setVectorEstimator(modelFile("vector_estimator.int8.onnx"))
                .setVocoder(modelFile("vocoder.int8.onnx"))
                .setTtsJson(modelFile("tts.json"))
                .setUnicodeIndexer(modelFile("unicode_indexer.bin"))
                .setVoiceStyle(modelFile("voice.bin"))
                .build()
            val model = OfflineTtsModelConfig.builder()
                .setSupertonic(supertonic)
                .setNumThreads(request.threadCount.coerceIn(1, 8))
                .setProvider("cpu")
                .setDebug(false)
                .build()
            val config = OfflineTtsConfig.builder()
                .setModel(model)
                .setMaxNumSentences(1)
                .build()
            tts = OfflineTts(config)
            true
        } catch (e: Exception) {
            error = e.message ?: "Could not initialize the Supertonic ONNX runtime."
            tts?.release()
            tts = null
            false
        }
    }

    override fun synthesize(request: SpeechRequest): AudioBuffer? {
        val engine = tts ?: run {
            error = "Supertonic engine is not open."
            return null
        }
        if (cancellationRequested.get()) {
            error = "Speech generation cancelled by user."
            return null
        }
        if (request.language !in SupertonicRegistry.LANGUAGES) {
            error = "Unsupported Supertonic language: ${request.language}"
            return null
        }
        return try {
            val speakerId = request.voiceId.removePrefix("speaker-").toIntOrNull() ?: 0
            if (speakerId !in 0..9) throw IllegalArgumentException("Choose one of the ten built-in speakers.")
            val generation = GenerationConfig().apply {
                setSid(speakerId)
                setSpeed((request.speed ?: 1.0f).coerceIn(0.5f, 2.0f))
                setNumSteps(8)
                setExtra(mapOf("lang" to request.language))
            }
            val audio = engine.generateWithConfigAndCallback(
                request.text,
                generation,
                OfflineTtsCallback { _ -> if (cancellationRequested.get()) 0 else 1 }
            )
            if (cancellationRequested.get()) {
                error = "Speech generation cancelled by user."
                null
            } else {
                val samples = audio.samples
                if (samples.isEmpty()) {
                    error = "Supertonic returned no audio."
                    null
                } else {
                    AudioBuffer(samples, audio.sampleRate, 1)
                }
            }
        } catch (e: Exception) {
            error = e.message ?: "Supertonic synthesis failed."
            null
        }
    }

    override fun cancel() {
        cancellationRequested.set(true)
    }

    override fun lastError(): String = error

    override fun close() {
        try {
            tts?.release()
        } catch (_: Exception) {
        }
        tts = null
    }
}
