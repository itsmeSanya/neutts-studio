package com.neutts.studio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder

object AudioFileDecoder {

    private class FloatSamples(initialCapacity: Int = 65536) {
        private var values = FloatArray(initialCapacity)
        var size: Int = 0
            private set

        fun add(value: Float) {
            if (size == values.size) {
                val nextSize = (values.size * 2).coerceAtLeast(values.size + 1)
                values = values.copyOf(nextSize)
            }
            values[size++] = value
        }

        fun isEmpty(): Boolean = size == 0

        fun toFloatArray(): FloatArray = values.copyOf(size)
    }

    private const val TARGET_SAMPLE_RATE = 24000
    private const val TIMEOUT_US = 10000L
    private const val MAX_RECORDING_SECONDS = 300

    fun decode(
        context: Context,
        uri: Uri
    ): FloatArray {

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null

        try {
            extractor.setDataSource(context, uri, null)

            var audioTrack = -1
            var inputFormat: MediaFormat? = null

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: ""

                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    inputFormat = format
                    break
                }
            }

            if (audioTrack < 0 || inputFormat == null) {
                throw IllegalArgumentException(
                    "No supported audio track was found."
                )
            }

            val mime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalArgumentException("Unknown audio format.")

            extractor.selectTrack(audioTrack)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            val decoded = FloatSamples()
            val maximumTargetSamples = TARGET_SAMPLE_RATE.toLong() * MAX_RECORDING_SECONDS
            var idleOutputCycles = 0

            var inputFinished = false
            var outputFinished = false

            var outputSampleRate = inputFormat.getInteger(
                MediaFormat.KEY_SAMPLE_RATE
            )

            var outputChannels = inputFormat.getInteger(
                MediaFormat.KEY_CHANNEL_COUNT
            )

            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            val info = MediaCodec.BufferInfo()

            while (!outputFinished) {

                if (!inputFinished) {
                    val inputIndex = codec.dequeueInputBuffer(
                        TIMEOUT_US
                    )

                    if (inputIndex >= 0) {
                        val inputBuffer =
                            codec.getInputBuffer(inputIndex)
                                ?: throw IllegalStateException(
                                    "Could not access decoder input."
                                )

                        val sampleSize = extractor.readSampleData(
                            inputBuffer,
                            0
                        )

                        if (sampleSize < 0) {
                            codec.queueInputBuffer(
                                inputIndex,
                                0,
                                0,
                                0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputFinished = true
                        } else {
                            codec.queueInputBuffer(
                                inputIndex,
                                0,
                                sampleSize,
                                extractor.sampleTime,
                                0
                            )
                            extractor.advance()
                        }
                    }
                }

                val outputIndex = codec.dequeueOutputBuffer(
                    info,
                    TIMEOUT_US
                )

                when {
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        idleOutputCycles = 0
                        val format = codec.outputFormat

                        outputSampleRate = format.getInteger(
                            MediaFormat.KEY_SAMPLE_RATE
                        )

                        outputChannels = format.getInteger(
                            MediaFormat.KEY_CHANNEL_COUNT
                        )

                        pcmEncoding =
                            if (format.containsKey(
                                    MediaFormat.KEY_PCM_ENCODING
                                )
                            ) {
                                format.getInteger(
                                    MediaFormat.KEY_PCM_ENCODING
                                )
                            } else {
                                AudioFormat.ENCODING_PCM_16BIT
                            }
                    }

                    outputIndex >= 0 -> {
                        val outputBuffer =
                            codec.getOutputBuffer(outputIndex)

                        if (outputBuffer != null && info.size > 0) {
                            outputBuffer.position(info.offset)
                            outputBuffer.limit(info.offset + info.size)

                            val buffer = outputBuffer.slice()
                                .order(ByteOrder.LITTLE_ENDIAN)

                            appendMonoSamples(
                                buffer,
                                decoded,
                                outputChannels,
                                pcmEncoding
                            )
                            if (decoded.size.toLong() * TARGET_SAMPLE_RATE / outputSampleRate.toLong() > maximumTargetSamples) {
                                throw IllegalArgumentException(
                                    "The recording is longer than 5 minutes. Trim it and try again to keep voice creation within safe memory limits."
                                )
                            }
                            idleOutputCycles = 0
                        }

                        if (
                            info.flags and
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        ) {
                            outputFinished = true
                        }

                        codec.releaseOutputBuffer(outputIndex, false)
                    }

                    outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (inputFinished) {
                            idleOutputCycles++
                            if (idleOutputCycles > 500) {
                                throw IllegalStateException(
                                    "Audio decoder timed out before finishing the recording."
                                )
                            }
                        } else {
                            idleOutputCycles = 0
                        }
                    }
                }
            }

            if (decoded.isEmpty()) {
                throw IllegalArgumentException(
                    "The selected recording contains no audio."
                )
            }

            if (outputSampleRate <= 0 || outputChannels <= 0) {
                throw IllegalArgumentException(
                    "The recording has invalid audio settings."
                )
            }

            val source = decoded.toFloatArray()

            return resample(
                source,
                outputSampleRate,
                TARGET_SAMPLE_RATE
            )

        } finally {
            try {
                codec?.stop()
            } catch (_: Exception) {
            }

            try {
                codec?.release()
            } catch (_: Exception) {
            }

            extractor.release()
        }
    }

    private fun appendMonoSamples(
        buffer: ByteBuffer,
        output: FloatSamples,
        channels: Int,
        encoding: Int
    ) {
        if (channels <= 0) {
            throw IllegalArgumentException(
                "Invalid audio channel count."
            )
        }

        val bytesPerSample = when (encoding) {
            AudioFormat.ENCODING_PCM_16BIT -> 2
            AudioFormat.ENCODING_PCM_FLOAT -> 4
            else -> throw IllegalArgumentException(
                "This recording uses an unsupported PCM format."
            )
        }

        val frameSize = bytesPerSample * channels

        while (buffer.remaining() >= frameSize) {
            var mixed = 0f

            repeat(channels) {
                val sample = when (encoding) {
                    AudioFormat.ENCODING_PCM_16BIT ->
                        buffer.short.toFloat() / 32768f

                    AudioFormat.ENCODING_PCM_FLOAT ->
                        buffer.float

                    else -> 0f
                }

                mixed += sample.coerceIn(-1f, 1f)
            }

            output.add(
                (mixed / channels).coerceIn(-1f, 1f)
            )
        }
    }

    private fun resample(
        input: FloatArray,
        sourceRate: Int,
        targetRate: Int
    ): FloatArray {

        if (input.isEmpty()) return FloatArray(0)

        if (sourceRate == targetRate) {
            return input
        }

        if (sourceRate <= 0 || targetRate <= 0) {
            throw IllegalArgumentException(
                "Invalid audio sample rate."
            )
        }

        val outputSize = (
            input.size.toDouble() *
                targetRate.toDouble() /
                sourceRate.toDouble()
            ).toInt()

        if (outputSize <= 0) {
            throw IllegalArgumentException(
                "Could not convert the recording."
            )
        }

        val output = FloatArray(outputSize)
        val ratio = sourceRate.toDouble() / targetRate.toDouble()

        for (i in output.indices) {
            val position = i * ratio
            val left = position.toInt().coerceIn(0, input.lastIndex)
            val right = (left + 1).coerceAtMost(input.lastIndex)
            val fraction = (position - left).toFloat()

            output[i] = (
                input[left] * (1f - fraction) +
                    input[right] * fraction
                ).coerceIn(-1f, 1f)
        }

        return output
    }
}
