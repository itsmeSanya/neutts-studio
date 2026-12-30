package com.neutts.studio

object SupertonicRegistry {
    const val ENGINE_ID = "supertonic-3"
    const val ARCHIVE_FILE = "sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2"
    const val ARCHIVE_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/$ARCHIVE_FILE"
    const val ARCHIVE_SIZE = 128774318L
    const val ARCHIVE_SHA256 = "82fa96f91c4ef8abaae3a14a3f4153facf88bed821d1f7331cec2700f432c427"
    const val SOURCE_VERSION = "sherpa-onnx v2.0.4 / Supertonic 3 int8 2026-05-11"

    val LANGUAGES: Set<String> = setOf("en", "ko", "ja", "ar", "bg", "cs", "da", "de", "el", "es", "et", "fi", "fr", "hi", "hr", "hu", "id", "it", "lt", "lv", "nl", "pl", "pt", "ro", "ru", "sk", "sl", "sv", "tr", "uk", "vi")
    val LANGUAGE_OPTIONS = listOf(
        "English • en",
        "Korean • ko",
        "Japanese • ja",
        "Arabic • ar",
        "Bulgarian • bg",
        "Czech • cs",
        "Danish • da",
        "German • de",
        "Greek • el",
        "Spanish • es",
        "Estonian • et",
        "Finnish • fi",
        "French • fr",
        "Hindi • hi",
        "Croatian • hr",
        "Hungarian • hu",
        "Indonesian • id",
        "Italian • it",
        "Lithuanian • lt",
        "Latvian • lv",
        "Dutch • nl",
        "Polish • pl",
        "Portuguese • pt",
        "Romanian • ro",
        "Russian • ru",
        "Slovak • sk",
        "Slovenian • sl",
        "Swedish • sv",
        "Turkish • tr",
        "Ukrainian • uk",
        "Vietnamese • vi"
    )
    val SPEAKERS = (0..9).map { "Speaker ${it + 1}" }

    private val sourceFiles = listOf(
        "duration_predictor.int8.onnx",
        "text_encoder.int8.onnx",
        "vector_estimator.int8.onnx",
        "vocoder.int8.onnx",
        "tts.json",
        "unicode_indexer.bin",
        "voice.bin"
    )

    fun installedFileName(sourceName: String): String = "sherpa-supertonic3-$sourceName"

    val archiveRequirement = ModelAssetRequirement(
        fileName = ARCHIVE_FILE,
        role = "Official Supertonic 3 int8 model archive",
        requiredForSynthesis = false,
        requiredForVoiceCreation = false,
        expectedSizeBytes = ARCHIVE_SIZE,
        sha256 = ARCHIVE_SHA256,
        downloadUrl = ARCHIVE_URL
    )

    val manifest = TtsModelManifest(
        id = ENGINE_ID,
        displayName = "Supertonic 3 • 31 languages • 10 speakers",
        runtimeId = "sherpa-onnx / ONNX Runtime",
        modelVersion = "Supertonic 3 int8 • 2026-05-11",
        licenseId = "OpenRAIL-M (model) / Apache-2.0 (runtime)",
        languages = LANGUAGES,
        voiceSelectionModes = setOf(VoiceSelectionMode.PRESET_ID),
        assets = sourceFiles.map { name ->
            ModelAssetRequirement(
                fileName = installedFileName(name),
                role = when (name) {
                    "tts.json" -> "Model configuration"
                    "unicode_indexer.bin" -> "Unicode tokenizer index"
                    "voice.bin" -> "Ten preset speaker styles"
                    else -> "ONNX model graph"
                },
                requiredForSynthesis = true,
                requiredForVoiceCreation = false
            )
        },
        supportedAbis = setOf("arm64-v8a"),
        minimumAndroidApi = 24,
        sampleRate = 24000,
        supportsVoiceCloning = false,
        supportsSpeakingStyles = false,
        supportsSpeedControl = true,
        supportsStreaming = false,
        supportsCancellation = true,
        supportsCpu = true,
        notes = "31 languages, including Hindi and English; 10 preset speaker IDs; 24 kHz mono. CPU inference through Sherpa-ONNX. Model weights are downloaded separately (about 129 MB compressed). OpenRAIL-M use restrictions apply."
    )
}
