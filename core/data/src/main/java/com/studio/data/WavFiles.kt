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
     * waveform across all supported formats (PCM 16/24/32 and float).
     * Samples at most 24 points per bucket, so it stays fast for long clips.
     */
    fun readPeaks(file: File, buckets: Int): FloatArray? {
        if (buckets <= 0 || !file.isFile) return null
        val info = readInfo(file) ?: return null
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

    /**
     * Writes [input] to [output] with its audio frames in reverse order,
     * keeping the WAV format, length and any non-data chunks intact. Works in
     * 8192-frame chunks so long clips do not need a full in-memory copy.
     */
    fun reverseWav(input: File, output: File): Boolean {
        val info = readInfo(input) ?: return false
        val frameBytes = info.channels * (info.bitsPerSample / 8)
        if (info.frames <= 0L || frameBytes <= 0) return false
        return try {
            input.copyTo(output, overwrite = true)
            RandomAccessFile(input, "r").use { src ->
                RandomAccessFile(output, "rw").use { dst ->
                    val chunkFrames = 8192
                    val buf = ByteArray(chunkFrames * frameBytes)
                    var written = 0L
                    var remaining = info.frames
                    while (remaining > 0L) {
                        val count = min(chunkFrames.toLong(), remaining).toInt()
                        remaining -= count
                        src.seek(info.dataOffset + remaining * frameBytes)
                        src.readFully(buf, 0, count * frameBytes)
                        var lo = 0
                        var hi = count - 1
                        while (lo < hi) {
                            val a = lo * frameBytes
                            val b = hi * frameBytes
                            for (i in 0 until frameBytes) {
                                val t = buf[a + i]
                                buf[a + i] = buf[b + i]
                                buf[b + i] = t
                            }
                            lo++
                            hi--
                        }
                        dst.seek(info.dataOffset + written * frameBytes)
                        dst.write(buf, 0, count * frameBytes)
                        written += count
                    }
                }
            }
            true
        } catch (e: Exception) {
            output.delete()
            false
        }
    }

    /**
     * Exact peak amplitude (linear, 1.0 = full scale) of the source region
     * between [startMs] and [endMs], scanning every sample. Supports the same
     * PCM 16/24/32-bit and float formats as playback. Returns null on errors.
     */
    fun peakLinear(file: File, startMs: Long = 0L, endMs: Long = Long.MAX_VALUE): Float? {
        val info = readInfo(file) ?: return null
        val rate = info.sampleRate.toLong()
        val startFrame = ((startMs.coerceAtLeast(0L) * rate) / 1000.0).toLong()
            .coerceIn(0L, info.frames - 1L)
        val requestedEnd = if (endMs == Long.MAX_VALUE || endMs <= startMs) {
            info.frames
        } else {
            ((endMs.coerceAtLeast(0L) * rate) / 1000.0).toLong()
        }
        val endFrame = requestedEnd.coerceIn(startFrame + 1L, info.frames)
        val frameBytes = info.channels * (info.bitsPerSample / 8)
        val bytesPerSample = info.bitsPerSample / 8
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val chunkFrames = 8192
                val buf = ByteArray(chunkFrames * frameBytes)
                var frame = startFrame
                var peak = 0f
                while (frame < endFrame) {
                    val count = min(chunkFrames.toLong(), endFrame - frame).toInt()
                    raf.seek(info.dataOffset + frame * frameBytes)
                    raf.readFully(buf, 0, count * frameBytes)
                    for (i in 0 until count) {
                        val base = i * frameBytes
                        for (ch in 0 until info.channels) {
                            val v = abs(sampleAt(buf, base + ch * bytesPerSample, info))
                            if (v.isFinite() && v > peak) peak = v
                        }
                    }
                    frame += count
                }
                peak
            }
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
        return when (info.bitsPerSample) {
            16 -> ((frame[offset].toInt() and 0xFF) or
                ((frame[offset + 1].toInt() and 0xFF) shl 8)).toShort() / 32768f
            24 -> {
                val raw = (frame[offset].toInt() and 0xFF) or
                    ((frame[offset + 1].toInt() and 0xFF) shl 8) or
                    (frame[offset + 2].toInt() shl 16)
                val signed = if ((raw and 0x800000) != 0) raw or -0x1000000 else raw
                signed / 8388608f
            }
            32 -> {
                val raw = (frame[offset].toInt() and 0xFF) or
                    ((frame[offset + 1].toInt() and 0xFF) shl 8) or
                    ((frame[offset + 2].toInt() and 0xFF) shl 16) or
                    (frame[offset + 3].toInt() shl 24)
                (raw / 2147483648.0).toFloat()
            }
            else -> 0f
        }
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
