package com.studio.daw

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

private const val AAC_SAMPLE_RATE = 48_000
private const val AAC_CHANNELS = 2
private const val AAC_BYTES_PER_FRAME = 4

/**
 * Encodes a 48 kHz stereo PCM16 WAV produced by the engine into an AAC-LC
 * .m4a file with the platform encoder. Returns false when the device has no
 * AAC encoder or encoding fails.
 */
internal fun transcodeWavToM4a(wav: File, out: File): Boolean {
    val source = openWavData(wav) ?: return false
    val input = source.first
    var remaining = source.second
    var codec: MediaCodec? = null
    var muxer: MediaMuxer? = null
    var muxerStarted = false
    var trackIndex = -1
    var outputDone = false
    try {
        codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            AAC_SAMPLE_RATE,
            AAC_CHANNELS,
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32_768)
        }
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        val bufferInfo = MediaCodec.BufferInfo()
        val chunk = ByteArray(32_768)
        var eosQueued = false
        var presentationUs = 0L
        var idleRounds = 0
        while (!outputDone) {
            var progressed = false
            if (!eosQueued) {
                val inIndex = codec.dequeueInputBuffer(10_000)
                if (inIndex >= 0) {
                    val inBuf = codec.getInputBuffer(inIndex)
                    if (inBuf != null) {
                        inBuf.clear()
                        var queued = false
                        if (remaining > 0) {
                            val capacity = minOf(inBuf.capacity(), chunk.size)
                            val room = capacity - (capacity % AAC_BYTES_PER_FRAME)
                            if (room >= AAC_BYTES_PER_FRAME) {
                                val want = minOf(room.toLong(), remaining).toInt()
                                val read = readUpTo(input, chunk, want)
                                val aligned = read - (read % AAC_BYTES_PER_FRAME)
                                if (aligned > 0) {
                                    inBuf.put(chunk, 0, aligned)
                                    remaining -= aligned
                                    codec.queueInputBuffer(inIndex, 0, aligned, presentationUs, 0)
                                    presentationUs += (aligned / AAC_BYTES_PER_FRAME).toLong() *
                                        1_000_000L / AAC_SAMPLE_RATE
                                    queued = true
                                    progressed = true
                                }
                            }
                        }
                        if (!queued) {
                            codec.queueInputBuffer(
                                inIndex,
                                0,
                                0,
                                presentationUs,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            eosQueued = true
                            progressed = true
                        }
                    }
                }
            }
            val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000)
            when {
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (muxerStarted) return false
                    trackIndex = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxerStarted = true
                    progressed = true
                }
                outIndex >= 0 -> {
                    val outBuf = codec.getOutputBuffer(outIndex)
                    if (outBuf != null) {
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                            bufferInfo.size = 0
                        }
                        if (bufferInfo.size > 0 && muxerStarted && trackIndex >= 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                        }
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    progressed = true
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        outputDone = true
                    }
                }
            }
            if (!progressed) {
                idleRounds++
                if (idleRounds > 1500) return false
            } else {
                idleRounds = 0
            }
        }
        return muxerStarted && trackIndex >= 0 && outputDone
    } catch (e: Exception) {
        return false
    } finally {
        try {
            codec?.stop()
        } catch (_: Exception) {
        }
        try {
            codec?.release()
        } catch (_: Exception) {
        }
        try {
            if (muxerStarted) muxer?.stop()
        } catch (_: Exception) {
        }
        try {
            muxer?.release()
        } catch (_: Exception) {
        }
        try {
            input.close()
        } catch (_: Exception) {
        }
    }
}

// Walks the RIFF chunks of the engine's 16-bit stereo WAV and leaves the
// stream positioned at the first PCM byte of the data chunk.
private fun openWavData(file: File): Pair<InputStream, Long>? {
    val input = try {
        FileInputStream(file)
    } catch (e: Exception) {
        return null
    }
    try {
        val header = ByteArray(12)
        if (readUpTo(input, header, 12) != 12) {
            input.close()
            return null
        }
        if (String(header, 0, 4, Charsets.US_ASCII) != "RIFF" ||
            String(header, 8, 4, Charsets.US_ASCII) != "WAVE"
        ) {
            input.close()
            return null
        }
        val chunk = ByteArray(8)
        while (true) {
            if (readUpTo(input, chunk, 8) != 8) {
                input.close()
                return null
            }
            val id = String(chunk, 0, 4, Charsets.US_ASCII)
            val size = (chunk[4].toLong() and 0xFF) or
                ((chunk[5].toLong() and 0xFF) shl 8) or
                ((chunk[6].toLong() and 0xFF) shl 16) or
                ((chunk[7].toLong() and 0xFF) shl 24)
            if (id == "data") return input to size
            var skip = size + (size and 1L)
            while (skip > 0) {
                val skipped = input.skip(skip)
                if (skipped <= 0) {
                    input.close()
                    return null
                }
                skip -= skipped
            }
        }
    } catch (e: Exception) {
        try {
            input.close()
        } catch (_: Exception) {
        }
        return null
    }
}

private fun readUpTo(input: InputStream, buffer: ByteArray, length: Int): Int {
    var total = 0
    while (total < length) {
        val read = input.read(buffer, total, length - total)
        if (read <= 0) break
        total += read
    }
    return total
}
