package com.neutts.studio

/** JNI bridge for the upstream Tiny Voca Hindi 5M ggml engine. */
class TinyVocaHindiSpeaker {
    companion object { init { System.loadLibrary("tinyvoca_hindi") } }
    external fun nativeOpen(modelPath: String, threadCount: Int): Boolean
    external fun nativeSynthesize(textUtf8: ByteArray, style: String): FloatArray?
    external fun nativeCancel()
    external fun nativeLastError(): String
    external fun nativeClose()
}
