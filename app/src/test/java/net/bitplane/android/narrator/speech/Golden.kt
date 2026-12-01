package net.bitplane.android.narrator.speech

import java.io.File
import java.util.zip.CRC32

/** Reads app/src/test/resources/golden, which tools/make-golden.sh writes from the C reference. */
object Golden {
    val resource: Resource by lazy { ResourceDecoder.decode(asset("speech.iff")) }
    val translator: TranslatorTables get() = resource.translator!!
    val voice: VoiceTables get() = resource.voice!!

    fun asset(name: String): ByteArray = File("src/main/assets/$name").readBytes()

    /** Each line's tab-separated fields, unescaped to raw bytes. */
    fun rows(name: String): List<List<ByteArray>> {
        val stream = Golden::class.java.getResourceAsStream("/golden/$name") ?: error("no golden/$name")
        return stream.bufferedReader(Charsets.ISO_8859_1).readLines().map { line ->
            line.split('\t').map(::unescape)
        }
    }

    private fun unescape(field: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < field.length) {
            val c = field[i++]
            if (c != '\\') {
                out.write(c.code)
                continue
            }
            when (val e = field[i++]) {
                't' -> out.write('\t'.code)
                'n' -> out.write('\n'.code)
                '\\' -> out.write('\\'.code)
                'x' -> out.write(field.substring(i, i + 2).toInt(16)).also { i += 2 }
                else -> error("bad escape \\$e")
            }
        }
        return out.toByteArray()
    }

    fun crc(bytes: ByteArray, from: Int = 0, to: Int = bytes.size): String =
        CRC32().apply { update(bytes, from, to - from) }.value.toString(16).padStart(8, '0')

    fun ByteArray.text(): String = String(this, Charsets.ISO_8859_1)

    /** Shows a byte string the way the golden files do, for failure messages. */
    fun show(bytes: ByteArray): String = bytes.joinToString("") {
        val c = it.toInt() and 0xff
        if (c in 0x20..0x7e) c.toChar().toString() else "\\x%02x".format(c)
    }
}
