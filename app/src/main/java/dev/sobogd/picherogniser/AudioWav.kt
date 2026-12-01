package dev.sobogd.picherogniser

import java.io.ByteArrayOutputStream

fun encodeWav(pcm: ByteArray, sampleRate: Int): ByteArray {
    val out = ByteArrayOutputStream()
    fun be(s: String) = out.write(s.toByteArray())
    fun u16(v: Int) {
        out.write(v and 0xFF)
        out.write((v shr 8) and 0xFF)
    }
    fun u32(v: Int) {
        for (s in 0..3) out.write((v shr (8 * s)) and 0xFF)
    }
    be("RIFF"); u32(36 + pcm.size); be("WAVE")
    be("fmt "); u32(16); u16(1); u16(1); u32(sampleRate); u32(sampleRate * 2); u16(2); u16(16)
    be("data"); u32(pcm.size)
    out.write(pcm)
    return out.toByteArray()
}
