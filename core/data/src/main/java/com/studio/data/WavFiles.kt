package com.studio.data

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Header facts about a WAV file that the editor can display and schedule. */
data class WavInfo(
    val sampleRate: Int,
    val channels: Int,
    val bitsPerSample: Int,
    val isFloat: Boolean,
    val frames: Long,
    val dataOffset: Long,
) {
    val durationMs: Long
        get() = if (sampleRate > 0) frames * 1000L / sampleRate else 0L
}

/**
 * Minimal WAV introspection for import validation and clip durations. Matches
 * the formats the C++ engine can decode: PCM 16/24/32-bit and 32-bit float,
 * mono or stereo. Anything else is rejected at import instead of producing a
 * silent clip at playback time.
 */
object WavFiles {

    fun readInfo(file: File): WavInfo? {
        if (!file.isFile) return null
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val length = raf.length()
                if (length < 12) return null
                val header = ByteArray(12)
                raf.readFully(header)
                if (ascii(header, 0, 4) != "RIFF" || ascii(header, 8, 4) != "WAVE") return null

                var pos = 12L
                var haveFmt = false
                var formatTag = 0
                var channels = 0
                var rate = 0
                var bits = 0
                var dataOffset = 0L
                var dataBytes = 0L
                var haveData = false
                val chunk = ByteArray(8)
                while (pos + 8 <= length) {
                    raf.seek(pos)
                    if (raf.read(chunk) < 8) break
                    val id = ascii(chunk, 0, 4)
                    val size = u32(chunk, 4)
                    val body = pos + 8
                    if (id == "fmt ") {
                        if (size < 16u || body + size.toLong() > length) return null
                        val fmt = ByteArray(min(size, 40u).toInt())
                        raf.seek(body)
                        raf.readFully(fmt)
                        formatTag = u16(fmt, 0)
                        channels = u16(fmt, 2)
                        rate = u32(fmt, 4).toInt()
                        bits = u16(fmt, 14)
                        if (formatTag == 0xFFFE && fmt.size >= 40 && u16(fmt, 16) >= 22) {
                            formatTag = u16(fmt, 24)
                        }
                        haveFmt = true
                    } else if (id == "data") {
                        dataOffset = body
                        val available = (length - body).coerceAtLeast(0L)
                        dataBytes = if (size == 0u || size == 0xFFFFFFFFu || size.toLong() > available) {
                            available
                        } else {
                            size.toLong()
                        }
                        haveData = true
                        break
                    }
                    pos = body + size.toLong() + (size.toLong() and 1L)
                }
                if (!haveFmt || !haveData) return null
                val pcm = formatTag == 1 && (bits == 16 || bits == 24 || bits == 32)
                val flt = formatTag == 3 && bits == 32
                if ((!pcm && !flt) || (channels != 1 && channels != 2)) return null
                if (rate < 8000 || rate > 384000) return null
                val frameBytes = channels.toLong() * (bits / 8)
                if (frameBytes <= 0L) return null
                val frames = dataBytes / frameBytes
                if (frames <= 0L) return null
                WavInfo(
                    sampleRate = rate,
                    channels = channels,
                    bitsPerSample = bits,
                    isFloat = flt,
                    frames = frames,
                    dataOffset = dataOffset,
                )
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Returns [buckets] normalised peak amplitudes (0..1) for drawing a clip's
     * waveform, or null when the format needs a full decode (24/32-bit PCM).
     * Samples at most 24 points per bucket, so it stays fast for long clips.
     */
    fun readPeaks(file: File, buckets: Int): FloatArray? {
        if (buckets <= 0 || !file.isFile) return null
        val info = readInfo(file) ?: return null
        if (!info.isFloat && info.bitsPerSample != 16) return null
        val frames = info.frames
        if (frames <= 0L) return null
        val frameBytes = info.channels * (info.bitsPerSample / 8)
        val samplesPerBucket = (frames + buckets - 1) / buckets
        val peaks = FloatArray(buckets)
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val scratch = ByteArray(frameBytes)
                for (b in 0 until buckets) {
                    val bucketStart = b * samplesPerBucket
                    if (bucketStart >= frames) break
                    val bucketEnd = min(frames, bucketStart + samplesPerBucket)
                    val stride = max(1L, (bucketEnd - bucketStart) / 24L)
                    var pos = bucketStart
                    var peak = 0f
                    while (pos < bucketEnd) {
                        raf.seek(info.dataOffset + pos * frameBytes)
                        raf.readFully(scratch)
                        peak = max(peak, abs(sampleAt(scratch, 0, info)))
                        if (info.channels == 2) {
                            peak = max(peak, abs(sampleAt(scratch, frameBytes / 2, info)))
                        }
                        pos += stride
                    }
                    peaks[b] = peak.coerceIn(0f, 1f)
                }
            }
            peaks
        } catch (e: Exception) {
            null
        }
    }

    private fun sampleAt(frame: ByteArray, offset: Int, info: WavInfo): Float {
        if (info.isFloat) {
            val bits = u32(frame, offset)
            return java.lang.Float.intBitsToFloat(bits.toInt()).let {
                if (it.isFinite()) it else 0f
            }
        }
        val raw = u16(frame, offset).toShort().toInt()
        return raw / 32768f
    }

    private fun ascii(b: ByteArray, offset: Int, count: Int): String =
        String(b, offset, count, Charsets.US_ASCII)

    private fun u16(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    private fun u32(b: ByteArray, o: Int): UInt =
        ((b[o].toLong() and 0xFF) or
            ((b[o + 1].toLong() and 0xFF) shl 8) or
            ((b[o + 2].toLong() and 0xFF) shl 16) or
            ((b[o + 3].toLong() and 0xFF) shl 24)).toUInt()
}
