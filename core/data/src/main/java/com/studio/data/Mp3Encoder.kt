package com.studio.data

import de.sciss.jump3r.mp3.BitStream
import de.sciss.jump3r.mp3.Encoder
import de.sciss.jump3r.mp3.GainAnalysis
import de.sciss.jump3r.mp3.GetAudio
import de.sciss.jump3r.mp3.ID3Tag
import de.sciss.jump3r.mp3.Lame
import de.sciss.jump3r.mp3.LameGlobalFlags
import de.sciss.jump3r.mp3.MPEGMode
import de.sciss.jump3r.mp3.Parse
import de.sciss.jump3r.mp3.Presets
import de.sciss.jump3r.mp3.Quantize
import de.sciss.jump3r.mp3.QuantizePVT
import de.sciss.jump3r.mp3.Reservoir
import de.sciss.jump3r.mp3.Takehiro
import de.sciss.jump3r.mp3.Util
import de.sciss.jump3r.mp3.VBRTag
import de.sciss.jump3r.mp3.VbrMode
import de.sciss.jump3r.mp3.Version
import de.sciss.jump3r.mpg.Common
import de.sciss.jump3r.mpg.Interface
import de.sciss.jump3r.mpg.MPGLib
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Pure-Java MP3 encoder (jump3r, a LAME port) for the engine's 48 kHz stereo
 * PCM16 WAV exports. Returns false when the WAV is not a supported 48 kHz
 * stereo 16-bit file or encoding fails.
 */
object Mp3Encoder {
    private const val SAMPLE_RATE = 48_000
    private const val CHUNK_FRAMES = 4096

    fun encodeWavToMp3(wav: File, out: File, bitrateKbps: Int = 192): Boolean {
        val source = openPcm16Stereo48(wav) ?: return false
        val (input, dataBytes) = source
        val lame = Lame()
        val ga = GainAnalysis()
        val bs = BitStream()
        val presets = Presets()
        val qupvt = QuantizePVT()
        val quantize = Quantize()
        val vbr = VBRTag()
        val version = Version()
        val id3 = ID3Tag()
        val reservoir = Reservoir()
        val takehiro = Takehiro()
        val parse = Parse()
        val mpg = MPGLib()
        val intf = Interface()
        val common = Common()
        val gainAudio = GetAudio()
        // Keep the analyser/calculator wired exactly like the reference wrapper.
        @Suppress("UNUSED_VARIABLE") val brHist = de.sciss.jump3r.mp3.BRHist()
        @Suppress("UNUSED_VARIABLE") val util = Util()
        lame.setModules(ga, bs, presets, qupvt, quantize, vbr, version, id3, mpg)
        bs.setModules(ga, mpg, version, vbr)
        id3.setModules(bs, version)
        presets.setModules(lame)
        quantize.setModules(bs, reservoir, qupvt, takehiro)
        qupvt.setModules(takehiro, reservoir, lame.enc.psy)
        reservoir.setModules(bs)
        takehiro.setModules(qupvt)
        vbr.setModules(lame, bs, version)
        gainAudio.setModules(parse, mpg)
        parse.setModules(version, id3, presets)
        mpg.setModules(intf, common)
        intf.setModules(vbr, common)

        val gfp = lame.lame_init() ?: run {
            closeQuietly(input)
            return false
        }
        gfp.num_channels = 2
        gfp.in_samplerate = SAMPLE_RATE
        gfp.out_samplerate = SAMPLE_RATE
        gfp.mode = MPEGMode.JOINT_STEREO
        gfp.VBR = VbrMode.vbr_off
        gfp.brate = bitrateKbps.coerceIn(96, 320)
        gfp.quality = 5
        id3.id3tag_init(gfp)
        gfp.write_id3tag_automatic = false
        gfp.findReplayGain = false

        val stream = try { FileOutputStream(out) } catch (_: Exception) {
            closeQuietly(input)
            return false
        }
        var ok = false
        try {
            val rc = lame.lame_init_params(gfp)
            if (rc < 0) return false
            val byteBuf = ByteArray(CHUNK_FRAMES * 4)
            val left = IntArray(CHUNK_FRAMES)
            val right = IntArray(CHUNK_FRAMES)
            val mp3Buf = ByteArray(CHUNK_FRAMES * 2 + 16_384)
            var remaining = dataBytes
            var carry = 0
            while (remaining > 0) {
                val want = minOf(byteBuf.size - carry, remaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                val read = input.read(byteBuf, carry, want)
                if (read <= 0) break
                remaining -= read
                val available = carry + read
                val frames = available / 4
                if (frames == 0) {
                    carry = available
                    continue
                }
                var idx = 0
                for (f in 0 until frames) {
                    val hiL = byteBuf[idx + 1].toInt()
                    val loL = byteBuf[idx].toInt() and 0xFF
                    left[f] = ((hiL shl 8) or loL) shl 16
                    val hiR = byteBuf[idx + 3].toInt()
                    val loR = byteBuf[idx + 2].toInt() and 0xFF
                    right[f] = ((hiR shl 8) or loR) shl 16
                    idx += 4
                }
                val written = lame.lame_encode_buffer_int(gfp, left, right, frames, mp3Buf, 0, mp3Buf.size)
                if (written < 0) return false
                if (written > 0) stream.write(mp3Buf, 0, written)
                val tail = available - frames * 4
                if (tail > 0) System.arraycopy(byteBuf, frames * 4, byteBuf, 0, tail)
                carry = tail
            }
            val flushed = lame.lame_encode_flush(gfp, mp3Buf, 0, mp3Buf.size)
            if (flushed < 0) return false
            if (flushed > 0) stream.write(mp3Buf, 0, flushed)
            stream.flush()
            ok = true
            return true
        } catch (_: Exception) {
            return false
        } finally {
            try { lame.lame_close(gfp) } catch (_: Exception) {}
            try { stream.close() } catch (_: Exception) {}
            closeQuietly(input)
            if (!ok) out.delete()
        }
    }

    private fun closeQuietly(input: FileInputStream) {
        try { input.close() } catch (_: Exception) {}
    }

    private fun openPcm16Stereo48(file: File): Pair<FileInputStream, Long>? {
        val input = try { FileInputStream(file) } catch (_: Exception) { return null }
        try {
            val header = ByteArray(12)
            if (readUpTo(input, header, 12) != 12 ||
                String(header, 0, 4, Charsets.US_ASCII) != "RIFF" ||
                String(header, 8, 4, Charsets.US_ASCII) != "WAVE"
            ) {
                closeQuietly(input)
                return null
            }
            var fmtOk = false
            val chunk = ByteArray(8)
            while (true) {
                if (readUpTo(input, chunk, 8) != 8) {
                    closeQuietly(input)
                    return null
                }
                val id = String(chunk, 0, 4, Charsets.US_ASCII)
                val size = (chunk[4].toLong() and 0xFF) or
                    ((chunk[5].toLong() and 0xFF) shl 8) or
                    ((chunk[6].toLong() and 0xFF) shl 16) or
                    ((chunk[7].toLong() and 0xFF) shl 24)
                if (id == "fmt ") {
                    if (size < 16) {
                        closeQuietly(input)
                        return null
                    }
                    val fmt = ByteArray(16)
                    if (readUpTo(input, fmt, 16) != 16) {
                        closeQuietly(input)
                        return null
                    }
                    val tag = (fmt[0].toInt() and 0xFF) or ((fmt[1].toInt() and 0xFF) shl 8)
                    val channels = (fmt[2].toInt() and 0xFF) or ((fmt[3].toInt() and 0xFF) shl 8)
                    val rate = (fmt[4].toInt() and 0xFF) or ((fmt[5].toInt() and 0xFF) shl 8) or
                        ((fmt[6].toInt() and 0xFF) shl 16) or ((fmt[7].toInt() and 0xFF) shl 24)
                    val bits = (fmt[14].toInt() and 0xFF) or ((fmt[15].toInt() and 0xFF) shl 8)
                    fmtOk = tag == 1 && channels == 2 && rate == SAMPLE_RATE && bits == 16
                    var skip = size - 16 + (size and 1L)
                    while (skip > 0) {
                        val skipped = input.skip(skip)
                        if (skipped <= 0) {
                            closeQuietly(input)
                            return null
                        }
                        skip -= skipped
                    }
                } else if (id == "data") {
                    if (!fmtOk || size <= 0L) {
                        closeQuietly(input)
                        return null
                    }
                    return input to size - (size % 4L)
                } else {
                    var skip = size + (size and 1L)
                    while (skip > 0) {
                        val skipped = input.skip(skip)
                        if (skipped <= 0) {
                            closeQuietly(input)
                            return null
                        }
                        skip -= skipped
                    }
                }
            }
        } catch (_: Exception) {
            closeQuietly(input)
            return null
        }
    }

    private fun readUpTo(input: FileInputStream, buffer: ByteArray, length: Int): Int {
        var total = 0
        while (total < length) {
            val read = input.read(buffer, total, length - total)
            if (read <= 0) break
            total += read
        }
        return total
    }
}
