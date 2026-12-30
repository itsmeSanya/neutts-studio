package com.neutts.studio

import java.io.File

/** Independent ggml runtime adapter for the Hindi-only Tiny Voca 5M model. */
class TinyVocaHindiEngineAdapter : TtsEngine {
    private val speaker = TinyVocaHindiSpeaker()
    private var opened = false
    override val engineId: String = "tiny-voca-hindi"
    override val capabilities = EngineCapabilities(
        languages = setOf("hi"),
        supportsMultipleVoices = false,
        supportsVoiceCloning = false,
        supportsSpeakingStyles = true,
        supportsSpeedControl = false,
        supportsStreaming = false,
        supportsCancellation = true,
        supportsCpuThreadControl = true
    )

    override fun open(request: EngineSessionRequest): Boolean {
        close()
        if (!request.language.equals("hi", ignoreCase = true)) return false
        val model = File(request.modelDirectory, TinyVocaHindiRegistry.MODEL_FILE)
        if (!model.isFile || model.length() <= 0L) return false
        opened = speaker.nativeOpen(model.absolutePath, request.threadCount)
        return opened
    }

    override fun synthesize(request: SpeechRequest): AudioBuffer? {
        if (!opened || request.text.isBlank()) return null
        val style = request.speakingStyle?.takeIf { it in TinyVocaHindiRegistry.STYLES } ?: "neutral"
        val samples = speaker.nativeSynthesize(request.text.toByteArray(Charsets.UTF_8), style) ?: return null
        if (samples.isEmpty()) return null
        return AudioBuffer(samples, TinyVocaHindiRegistry.SAMPLE_RATE, 1)
    }

    override fun cancel() { speaker.nativeCancel() }
    override fun lastError(): String = speaker.nativeLastError()
    override fun close() { opened = false; speaker.nativeClose() }
}

object TinyVocaHindiRegistry {
    const val SAMPLE_RATE = 24000
    const val MODEL_FILE = "tts_hi_5m_q8_0.gguf"
    const val MODEL_REVISION = "e437154f411a62df5fdeb5e828d1003944ebba96"
    val STYLES = listOf("neutral", "conv", "happy", "sad", "anger", "fear", "surprise", "disgust")

    val manifest = TtsModelManifest(
        id = "tiny-voca-hindi",
        displayName = "Tiny Voca Hindi 5M",
        runtimeId = "tiny-voca-ggml",
        modelVersion = MODEL_REVISION,
        licenseId = "CC-BY-4.0 (weights) / Apache-2.0 (engine code)",
        languages = setOf("hi"),
        voiceSelectionModes = setOf(VoiceSelectionMode.MODEL_DEFAULT),
        assets = listOf(ModelAssetRequirement(
            fileName = MODEL_FILE,
            role = "Hindi Q8_0 acoustic model",
            requiredForSynthesis = true,
            requiredForVoiceCreation = false
        )),
        supportedAbis = setOf("arm64-v8a"),
        minimumAndroidApi = 24,
        sampleRate = SAMPLE_RATE,
        supportsVoiceCloning = false,
        supportsSpeakingStyles = true,
        supportsSpeedControl = false,
        supportsStreaming = false,
        supportsCancellation = true,
        supportsCpu = true,
        notes = "Hindi only • one built-in female voice • 8 speaking styles • 5.33M parameters • Q8_0 model about 7.44 MB. Import the GGUF separately; it requires this Tiny Voca ggml runtime, not NeuTTS."
    )
}
