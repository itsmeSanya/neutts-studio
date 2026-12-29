
package com.neutts.studio

class Speaker {

    companion object {
        init {
            System.loadLibrary("speaker")
        }
    }

    external fun nativeOpen(
        folder: String,
        voiceFile: String,
        transcript: String,
        language: String,
        threadCount: Int
    ): Boolean

    external fun nativeSpeak(text: ByteArray): FloatArray?

    external fun nativeCancel()

    external fun nativeCreateVoice(
        folder: String,
        encoderFile: String,
        samples: FloatArray,
        sampleRate: Int,
        transcript: String,
        language: String,
        outputFile: String,
        threadCount: Int
    ): Boolean

    external fun nativeLastError(): String

    external fun nativeClose()

    fun open(
        folder: String,
        voiceFile: String,
        transcript: String,
        language: String = "en",
        threadCount: Int = 4
    ): Boolean {
        return nativeOpen(
            folder,
            voiceFile,
            transcript,
            language,
            threadCount
        )
    }

    fun speak(text: String): FloatArray? {
        if (text.isBlank()) return null

        return nativeSpeak(
            text.toByteArray(Charsets.UTF_8)
        )
    }

    fun createVoice(
        folder: String,
        samples: FloatArray,
        sampleRate: Int,
        transcript: String,
        outputFile: String,
        language: String = "en",
        threadCount: Int = 4
    ): Boolean {
        if (samples.isEmpty()) return false
        if (transcript.isBlank()) return false
        if (sampleRate !in 8000..192000) return false
        if (outputFile.isBlank()) return false

        return nativeCreateVoice(
            folder,
            "neutts-voice-encoder-q8_0.gguf",
            samples,
            sampleRate,
            transcript.trim(),
            language,
            outputFile,
            threadCount
        )
    }

    fun cancel() {
        nativeCancel()
    }

    fun lastError(): String {
        return nativeLastError()
    }

    fun close() {
        nativeClose()
    }
}
