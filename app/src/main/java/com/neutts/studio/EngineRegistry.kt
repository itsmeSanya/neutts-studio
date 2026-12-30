package com.neutts.studio

/** Central registry for installed TTS engine adapters and their model manifests. */
object EngineRegistry {
    private val manifests: Map<String, TtsModelManifest> = mapOf(
        NeuTtsEngineRegistry.manifest.id to NeuTtsEngineRegistry.manifest,
        TinyVocaHindiRegistry.manifest.id to TinyVocaHindiRegistry.manifest
    )

    fun availableManifests(): List<TtsModelManifest> = manifests.values.toList()
    fun manifest(engineId: String): TtsModelManifest? = manifests[engineId]

    fun create(engineId: String): TtsEngine = when (engineId) {
        "neutts" -> NeuTtsEngineAdapter()
        "tiny-voca-hindi" -> TinyVocaHindiEngineAdapter()
        else -> throw IllegalArgumentException("Unsupported TTS engine: $engineId")
    }
}
