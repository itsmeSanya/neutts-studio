package com.neutts.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsEngineContractTest {
    @Test
    fun audioBufferCalculatesFramesAndDuration() {
        val audio = AudioBuffer(FloatArray(48_000), sampleRate = 24_000)
        assertEquals(48_000, audio.frameCount)
        assertEquals(2.0, audio.durationSeconds, 0.0001)
    }

    @Test
    fun audioBufferSupportsInterleavedChannels() {
        val audio = AudioBuffer(FloatArray(96_000), sampleRate = 48_000, channels = 2)
        assertEquals(48_000, audio.frameCount)
        assertEquals(1.0, audio.durationSeconds, 0.0001)
    }

    @Test(expected = IllegalArgumentException::class)
    fun audioBufferRejectsEmptySamples() {
        AudioBuffer(FloatArray(0), sampleRate = 24_000)
    }

    @Test(expected = IllegalArgumentException::class)
    fun audioBufferRejectsUnsupportedSampleRate() {
        AudioBuffer(FloatArray(10), sampleRate = 1_000)
    }

    @Test(expected = IllegalArgumentException::class)
    fun audioBufferRejectsInvalidChannelAlignment() {
        AudioBuffer(FloatArray(3), sampleRate = 24_000, channels = 2)
    }

    @Test
    fun registeredEngineManifestsHaveUniqueIdsAndValidRequirements() {
        val manifests = listOf(
            NeuTtsEngineRegistry.manifest,
            TinyVocaHindiRegistry.manifest,
            SupertonicRegistry.manifest,
            AndroidSystemTtsRegistry.manifest
        )
        assertEquals(manifests.size, manifests.map { it.id }.toSet().size)
        manifests.forEach { manifest ->
            assertTrue("Missing engine id", manifest.id.isNotBlank())
            assertTrue("Missing runtime id for ${manifest.id}", manifest.runtimeId.isNotBlank())
            assertTrue("Missing license for ${manifest.id}", manifest.licenseId.isNotBlank())
            assertTrue("Invalid Android API for ${manifest.id}", manifest.minimumAndroidApi >= 24)
            assertFalse("No supported ABI for ${manifest.id}", manifest.supportedAbis.isEmpty())
            assertFalse("No languages for ${manifest.id}", manifest.languages.isEmpty())
            assertEquals(
                "Duplicate asset filenames in ${manifest.id}",
                manifest.assets.size,
                manifest.assets.map { it.fileName }.toSet().size
            )
            manifest.assets.forEach { asset ->
                assertNotNull(asset.role)
                assertTrue(asset.fileName.isNotBlank())
                assertFalse(asset.fileName.contains("/") || asset.fileName.contains("\\"))
                asset.sha256?.let { hash ->
                    assertTrue("Invalid SHA-256 for ${asset.fileName}", hash.matches(Regex("[A-Fa-f0-9]{64}")))
                }
            }
        }
    }

    @Test
    fun offlineSystemTtsManifestDoesNotClaimBundledModelAssets() {
        val manifest = AndroidSystemTtsRegistry.manifest
        assertTrue(manifest.assets.isEmpty())
        assertFalse(manifest.supportsVoiceCloning)
        assertFalse(manifest.supportsStreaming)
        assertTrue(manifest.supportsCancellation)
        assertTrue(manifest.languages.containsAll(setOf("en", "hi", "bn", "ta", "te")))
    }
}
