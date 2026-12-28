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
        return nativeSpeak(text.toByteArray(Charsets.UTF_8))
    }

    fun lastError(): String {
        return nativeLastError()
    }

    fun close() {
        nativeClose()
    }
}
