package com.neutts.studio

object AndroidSystemTtsRegistry {
    const val ENGINE_ID = "android-system-tts"
    val LANGUAGES: Set<String> = linkedSetOf("en", "hi", "bn", "gu", "kn", "ml", "mr", "or", "pa", "ta", "te")
    val LANGUAGE_OPTIONS = listOf(
        "English • en", "Hindi • hi", "Bengali • bn", "Gujarati • gu", "Kannada • kn",
        "Malayalam • ml", "Marathi • mr", "Odia • or", "Punjabi • pa", "Tamil • ta", "Telugu • te"
    )
    private val names = mapOf(
        "en" to "English", "hi" to "Hindi", "bn" to "Bengali", "gu" to "Gujarati",
        "kn" to "Kannada", "ml" to "Malayalam", "mr" to "Marathi", "or" to "Odia",
        "pa" to "Punjabi", "ta" to "Tamil", "te" to "Telugu"
    )
    fun languageName(code: String): String = names[code] ?: code

    val manifest = TtsModelManifest(
        id = ENGINE_ID,
        displayName = "Android System TTS • installed offline voices",
        runtimeId = "android.speech.tts / device provider",
        modelVersion = "Device-managed voice data",
        licenseId = "Terms of the installed Android TTS provider",
        languages = LANGUAGES,
        voiceSelectionModes = setOf(VoiceSelectionMode.PRESET_ID),
        assets = emptyList(),
        supportedAbis = setOf("arm64-v8a"),
        minimumAndroidApi = 24,
        sampleRate = 24000,
        supportsVoiceCloning = false,
        supportsSpeakingStyles = false,
        supportsSpeedControl = true,
        supportsStreaming = false,
        supportsCancellation = true,
        supportsCpu = true,
        notes = "Uses only voices installed in the Android TTS provider and marked as not requiring a network connection. No model is bundled or downloaded by NeuTTS Studio. Voice availability varies by device and provider."
    )
}
