package com.neutts.studio

import java.io.File

/** Engine-neutral interleaved float PCM audio. Samples are normalized to -1.0..1.0. */
data class AudioBuffer(
    val samples: FloatArray,
    val sampleRate: Int,
    val channels: Int = 1
) {
    init {
        require(samples.isNotEmpty()) { "Audio buffer must contain samples." }
        require(sampleRate in 8000..192000) { "Unsupported audio sample rate." }
        require(channels in 1..8) { "Unsupported channel count." }
        require(samples.size % channels == 0) { "Audio sample count must align with channel count." }
    }

    val frameCount: Int get() = samples.size / channels
    val durationSeconds: Double get() = frameCount.toDouble() / sampleRate.toDouble()
}

enum class VoiceSelectionMode {
    MODEL_DEFAULT,
    PRESET_ID,
    REFERENCE_AUDIO,
    EMBEDDING_FILE
}

/** Optional asset reference for engines that need a voice sample, embedding or transcript. */
data class EngineVoiceReference(
    val assetFileName: String,
    val transcript: String? = null,
    val language: String? = null
)

data class EngineSessionRequest(
    val modelDirectory: File,
    val voiceId: String,
    val voiceReference: EngineVoiceReference? = null,
    val language: String,
    val threadCount: Int
)

data class SpeechRequest(
    val text: String,
    val language: String,
    val voiceId: String,
    val speakingStyle: String? = null,
    val speed: Float? = null
)

data class VoiceCreationRequest(
    val modelDirectory: File,
    val samples: FloatArray,
    val sampleRate: Int,
    val transcript: String,
    val outputFileName: String,
    val language: String,
    val threadCount: Int
)

data class EngineCapabilities(
    val languages: Set<String>,
    val supportsMultipleVoices: Boolean,
    val supportsVoiceCloning: Boolean,
    val supportsSpeakingStyles: Boolean,
    val supportsSpeedControl: Boolean,
    val supportsStreaming: Boolean,
    val supportsCancellation: Boolean,
    val supportsCpuThreadControl: Boolean
)

interface TtsEngine {
    val engineId: String
    val capabilities: EngineCapabilities

    fun open(request: EngineSessionRequest): Boolean
    fun synthesize(request: SpeechRequest): AudioBuffer?
    fun cancel()
    fun lastError(): String
    fun close()
}

/** Optional capability; engines without voice creation do not implement this interface. */
interface VoiceCreationCapableEngine {
    fun createVoice(request: VoiceCreationRequest): Boolean
    fun lastError(): String
    fun close()
}

data class ModelAssetRequirement(
    val fileName: String,
    val role: String,
    val requiredForSynthesis: Boolean,
    val requiredForVoiceCreation: Boolean,
    val expectedSizeBytes: Long? = null,
    val sha256: String? = null,
    val downloadUrl: String? = null
)

data class TtsModelManifest(
    val id: String,
    val displayName: String,
    val runtimeId: String,
    val modelVersion: String,
    val licenseId: String,
    val languages: Set<String>,
    val voiceSelectionModes: Set<VoiceSelectionMode>,
    val assets: List<ModelAssetRequirement>,
    val supportedAbis: Set<String>,
    val minimumAndroidApi: Int,
    val sampleRate: Int?,
    val supportsVoiceCloning: Boolean,
    val supportsSpeakingStyles: Boolean,
    val supportsSpeedControl: Boolean,
    val supportsStreaming: Boolean,
    val supportsCancellation: Boolean,
    val supportsCpu: Boolean,
    val notes: String
)
