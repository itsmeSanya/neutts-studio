package com.neutts.studio

import android.content.Context

/** Central registry for installed TTS engine adapters and their model manifests. */
object EngineRegistry {
    private val manifests: Map<String, TtsModelManifest> = mapOf(
        NeuTtsEngineRegistry.manifest.id to NeuTtsEngineRegistry.manifest,
        TinyVocaHindiRegistry.manifest.id to TinyVocaHindiRegistry.manifest,
        SupertonicRegistry.manifest.id to SupertonicRegistry.manifest,
        AndroidSystemTtsRegistry.manifest.id to AndroidSystemTtsRegistry.manifest
    )

    fun availableManifests(): List<TtsModelManifest> = manifests.values.toList()
    fun manifest(engineId: String): TtsModelManifest? = manifests[engineId]

    fun create(engineId: String, context: Context? = null): TtsEngine = when (engineId) {
        "neutts" -> NeuTtsEngineAdapter()
        "tiny-voca-hindi" -> TinyVocaHindiEngineAdapter()
        "supertonic-3" -> SupertonicEngineAdapter()
        AndroidSystemTtsRegistry.ENGINE_ID -> AndroidSystemTtsEngineAdapter(requireNotNull(context) { "Android context is required for the system TTS engine." })
        else -> throw IllegalArgumentException("Unsupported TTS engine: $engineId")
    }
}
