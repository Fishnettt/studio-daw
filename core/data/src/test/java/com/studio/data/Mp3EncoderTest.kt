package com.studio.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class Mp3EncoderTest {
    private fun writeWav(file: File, seconds: Double, freq: Double = 997.0): File {
        val frames = (48_000 * seconds).toInt()
        val data = ByteBuffer.allocate(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            val v = (Math.sin(2.0 * Math.PI * freq * i / 48_000.0) * 8000).toInt().toShort()
            data.putShort(v)
            data.putShort(v)
        }
        val pcm = data.array()
        val out = java.io.ByteArrayOutputStream()
        fun le32(v: Int) {
            out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF); out.write((v shr 24) and 0xFF)
        }
        fun le16(v: Int) {
            out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
        }
        out.write("RIFF".toByteArray(Charsets.US_ASCII)); le32(36 + pcm.size)
        out.write("WAVE".toByteArray(Charsets.US_ASCII))
        out.write("fmt ".toByteArray(Charsets.US_ASCII)); le32(16); le16(1); le16(2)
        le32(48_000); le32(48_000 * 4); le16(4); le16(16)
        out.write("data".toByteArray(Charsets.US_ASCII)); le32(pcm.size)
        out.write(pcm)
        file.writeBytes(out.toByteArray())
        return file
    }

    @Test fun encodesStereoWavToMp3Frames() {
        val dir = File(System.getProperty("java.io.tmpdir"), "studio_mp3_test_" + System.nanoTime())
        dir.mkdirs()
        try {
            val wav = writeWav(File(dir, "in.wav"), 0.6)
            val mp3 = File(dir, "out.mp3")
            assertTrue(Mp3Encoder.encodeWavToMp3(wav, mp3, 192))
            val bytes = mp3.readBytes()
            assertTrue("mp3 has content: " + bytes.size, bytes.size > 2000)
            // First bytes must be an MPEG audio frame sync (11 set bits).
            assertTrue((bytes[0].toInt() and 0xFF) == 0xFF)
            assertTrue((bytes[1].toInt() and 0xE0) == 0xE0)
            // At 192 kbps + 6.5k overhead, 0.6 s is roughly 14-18 KB.
            val kbpsBySize = bytes.size * 8.0 / 0.6 / 1000.0
            assertTrue("bitrate near 192 kbps, was $kbpsBySize", kbpsBySize in 130.0..240.0)
            // Count MPEG1 Layer III frame headers (0xFF 0xFB / 0xFA etc).
            var frames = 0
            var i = 0
            while (i + 3 < bytes.size) {
                if ((bytes[i].toInt() and 0xFF) == 0xFF &&
                    (bytes[i + 1].toInt() and 0xE0) == 0xE0 &&
                    (bytes[i + 1].toInt() and 0x06) == 0x02
                ) {
                    frames++
                }
                i++
            }
            assertTrue("expected multiple mp3 frames, found $frames", frames >= 10)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun rejectsNonWavAndMissingFiles() {
        val dir = File(System.getProperty("java.io.tmpdir"), "studio_mp3_bad_" + System.nanoTime())
        dir.mkdirs()
        try {
            val junk = File(dir, "junk.wav").apply { writeText("not a wav") }
            val out = File(dir, "out.mp3")
            assertFalse(Mp3Encoder.encodeWavToMp3(junk, out))
            assertFalse(out.exists())
            assertFalse(Mp3Encoder.encodeWavToMp3(File(dir, "missing.wav"), out))
            assertFalse(out.exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
