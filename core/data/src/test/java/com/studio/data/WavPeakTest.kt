package com.studio.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WavPeakTest {
    @get:Rule val temp = TemporaryFolder()

    private fun writeWav(
        name: String,
        sampleRate: Int,
        channels: Int,
        bits: Int,
        float: Boolean,
        samples: FloatArray,
    ): File {
        val bytesPerSample = bits / 8
        val dataBytes = samples.size * bytesPerSample
        val out = ByteArrayOutputStream()
        fun fourcc(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
        fun u16(v: Int) { out.write(v and 0xFF); out.write((v shr 8) and 0xFF) }
        fun u32(v: Int) {
            out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF); out.write((v shr 24) and 0xFF)
        }
        fourcc("RIFF"); u32(36 + dataBytes); fourcc("WAVE")
        fourcc("fmt "); u32(16); u16(if (float) 3 else 1); u16(channels)
        u32(sampleRate); u32(sampleRate * channels * bytesPerSample)
        u16(channels * bytesPerSample); u16(bits)
        fourcc("data"); u32(dataBytes)
        for (s in samples) {
            when {
                float -> u32(java.lang.Float.floatToIntBits(s))
                bits == 16 -> {
                    val v = (s * 32767f).roundToInt().coerceIn(-32768, 32767)
                    out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
                }
                bits == 24 -> {
                    val v = (s * 8388607f).roundToInt().coerceIn(-8388608, 8388607)
                    out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
                    out.write((v shr 16) and 0xFF)
                }
                else -> error("unsupported bits")
            }
        }
        val file = File(temp.root, name)
        file.writeBytes(out.toByteArray())
        return file
    }

    @Test fun stereo16PeakCoversBothChannelsAndRegion() {
        val samples = FloatArray(8000 * 2)
        samples[0] = 0.25f
        samples[4000 * 2 + 1] = -0.75f
        val file = writeWav("stereo16.wav", 8000, 2, 16, false, samples)
        assertEquals(0.25f, WavFiles.peakLinear(file, 0L, 100L)!!, 0.001f)
        assertEquals(0.75f, WavFiles.peakLinear(file)!!, 0.001f)
        assertEquals(0.75f, WavFiles.peakLinear(file, 200L, 1000L)!!, 0.001f)
    }

    @Test fun pcm24AndFloatPeaksDecode() {
        val pcm24 = FloatArray(8000)
        pcm24[0] = 0.5f
        pcm24[4000] = -0.75f
        val file24 = writeWav("mono24.wav", 8000, 1, 24, false, pcm24)
        assertNotNull(WavFiles.readInfo(file24))
        assertEquals(0.75f, WavFiles.peakLinear(file24)!!, 0.001f)

        val fl = FloatArray(8000)
        fl[10] = 0.9f
        fl[20] = -0.6f
        val fileFloat = writeWav("monofloat.wav", 8000, 1, 32, true, fl)
        assertEquals(0.9f, WavFiles.peakLinear(fileFloat)!!, 0.001f)
        assertEquals(0.9f, WavFiles.peakLinear(fileFloat, 0L, 5L)!!, 0.001f)
    }

    @Test fun readPeaksNowSupports24BitAndFloat() {
        val pcm24 = FloatArray(8000)
        pcm24[0] = 0.5f
        pcm24[4000] = -0.75f
        val file24 = writeWav("peaks24.wav", 8000, 1, 24, false, pcm24)
        val peaks = WavFiles.readPeaks(file24, 2)
        assertNotNull(peaks)
        assertEquals(0.5f, peaks!![0], 0.01f)
        assertEquals(0.75f, peaks[1], 0.01f)
    }

    @Test fun reverseWavReversesWholeStereoFrames() {
        val frames = floatArrayOf(
            0.1f, -0.2f,
            0.3f, -0.4f,
            0.5f, -0.6f,
            0.7f, -0.8f,
        )
        val input = writeWav("in.wav", 8000, 2, 16, false, frames)
        val output = File(temp.root, "out.wav")
        assertTrue(WavFiles.reverseWav(input, output))
        val info = WavFiles.readInfo(output)!!
        assertEquals(4L, info.frames)
        assertEquals(2, info.channels)
        assertEquals(input.length(), output.length())
        val raw = ByteArray(4 * 4)
        RandomAccessFile(output, "r").use { raf ->
            raf.seek(info.dataOffset)
            raf.readFully(raw)
        }
        val shorts = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val out = FloatArray(8) { shorts.get(it).toFloat() / 32768f }
        // Frames reverse as whole units so left/right channels stay in place.
        val expected = floatArrayOf(0.7f, -0.8f, 0.5f, -0.6f, 0.3f, -0.4f, 0.1f, -0.2f)
        for (i in out.indices) {
            assertEquals(expected[i], out[i], 0.001f)
        }
        assertTrue(!WavFiles.reverseWav(File(temp.root, "missing.wav"), File(temp.root, "x.wav")))
    }

    @Test fun silencePeakIsZeroAndMissingFileIsNull() {
        val silent = writeWav("silent.wav", 8000, 1, 16, false, FloatArray(800))
        assertEquals(0f, WavFiles.peakLinear(silent)!!, 0f)
        assertNull(WavFiles.peakLinear(File(temp.root, "missing.wav")))
    }
}
