package com.neutts.studio

/** Adapter exposing the existing NeuTTS JNI API through the shared engine contract. */
class NeuTtsEngineAdapter : TtsEngine, VoiceCreationCapableEngine {
    private val speaker = Speaker()
    private var opened = false

    override val engineId: String = "neutts"

    override val capabilities = EngineCapabilities(
        languages = setOf("en"),
        supportsMultipleVoices = true,
        supportsVoiceCloning = true,
        supportsSpeakingStyles = false,
        supportsSpeedControl = false,
        supportsStreaming = true,
        supportsCancellation = true,
        supportsCpuThreadControl = true
    )

    override fun open(request: EngineSessionRequest): Boolean {
        close()
        val reference = request.voiceReference
        if (reference == null || reference.assetFileName.isBlank() ||
            reference.transcript.isNullOrBlank()) {
            return false
        }
        opened = speaker.open(
            folder = request.modelDirectory.absolutePath,
            voiceFile = reference.assetFileName,
            transcript = reference.transcript,
            language = reference.language?.takeIf { it.isNotBlank() } ?: request.language,
            threadCount = request.threadCount
        )
        return opened
    }

    override fun synthesize(request: SpeechRequest): AudioBuffer? {
        if (!opened || request.text.isBlank()) return null
        val samples = speaker.speak(request.text) ?: return null
        if (samples.isEmpty()) return null
        return AudioBuffer(
            samples = samples,
            sampleRate = NeuTtsEngineRegistry.SAMPLE_RATE,
            channels = 1
        )
    }

    override fun createVoice(request: VoiceCreationRequest): Boolean {
        return speaker.createVoice(
            folder = request.modelDirectory.absolutePath,
            samples = request.samples,
            sampleRate = request.sampleRate,
            transcript = request.transcript,
            outputFile = request.outputFileName,
            language = request.language,
            threadCount = request.threadCount
        )
    }

    override fun cancel() {
        speaker.cancel()
    }

    override fun lastError(): String = speaker.lastError()

    override fun close() {
        opened = false
        speaker.close()
    }
}

object NeuTtsEngineRegistry {
    const val SAMPLE_RATE = 24000

    val manifest = TtsModelManifest(
        id = "neutts",
        displayName = "NeuTTS",
        runtimeId = "neutts-native",
        modelVersion = "q8_0",
        licenseId = "SEE_UPSTREAM_LICENSE",
        languages = setOf("en"),
        voiceSelectionModes = setOf(VoiceSelectionMode.EMBEDDING_FILE),
        assets = listOf(
            ModelAssetRequirement(
                fileName = "neutts-backbone-q8_0.gguf",
                role = "backbone",
                requiredForSynthesis = true,
                requiredForVoiceCreation = false
            ),
            ModelAssetRequirement(
                fileName = "neutts-decoder-q8_0.gguf",
                role = "decoder",
                requiredForSynthesis = true,
                requiredForVoiceCreation = false
            ),
            ModelAssetRequirement(
                fileName = "neutts-voice-encoder-q8_0.gguf",
                role = "voice-encoder",
                requiredForSynthesis = false,
                requiredForVoiceCreation = true
            )
        ),
        supportedAbis = setOf("arm64-v8a"),
        minimumAndroidApi = 24,
        sampleRate = SAMPLE_RATE,
        supportsVoiceCloning = true,
        supportsSpeakingStyles = false,
        supportsSpeedControl = false,
        supportsStreaming = true,
        supportsCancellation = true,
        supportsCpu = true,
        notes = "Requires the NeuTTS native runtime and bundled neutts-data resources. Current app voice files use .mtv plus a transcript."
    )
}
