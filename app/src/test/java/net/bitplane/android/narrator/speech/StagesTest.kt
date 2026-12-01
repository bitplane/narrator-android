package net.bitplane.android.narrator.speech

import net.bitplane.android.narrator.speech.Golden.show
import net.bitplane.android.narrator.speech.Golden.text
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.zip.CRC32

/**
 * Replays tools/oracle's Stages(), the C's SynthSentence with a CRC after every stage, so a
 * difference shows up in the stage that makes it rather than only in the PCM.
 */
class StagesTest {
    private val voice = Golden.voice

    private fun crc(vararg arrays: ByteArray): String {
        val c = CRC32()
        for (a in arrays) c.update(a)
        return c.value.toString(16).padStart(8, '0')
    }

    private fun state(s: Phonemes) = crc(s.phonemes.bytes, s.stress.bytes, s.flags.bytes)

    private fun prosody(q: Prosody): String {
        val counters = intArrayOf(q.atPhoneme, q.atStress, q.atFlag, q.arrAt, q.pass, q.stresses, q.syllables,
            q.first, q.boundaries, q.last, q.total)
        val bytes = ByteArray(counters.size * 2)
        counters.forEachIndexed { i, v ->
            bytes[i * 2] = v.toByte()
            bytes[i * 2 + 1] = (v shr 8).toByte()
        }
        return crc(q.arr.bytes, bytes)
    }

    /** One sentence's trace and how much input it used, 0 to stop. */
    private fun sentence(input: ByteArray, from: Int, params: NarratorParams, out: StringBuilder): Int {
        val s = Phonemes()
        val q = Prosody()
        val parsed = Front.parse(s, voice, input, from, input.size - from)
        out.append("\tparse=${parsed.result},${parsed.errorOffset},${s.consumed},${s.count},${state(s)}")
        if (parsed.result != SC.OK || s.count == 0) return if (parsed.result != SC.OK) 0 else s.consumed
        Front.markOnsets(s, voice.attrs)
        out.append("\tonsets=${state(s)}")
        var rc = Front.rewrite(s, voice.allophoneRules, voice.ruleTests, voice.attrs)
        out.append("\tallophones=$rc,${s.count},${state(s)}")
        if (rc != SC.OK) return 0
        rc = Front.spreadStress(s, voice.attrs)
        out.append("\tstress=$rc,${state(s)}")
        if (rc != SC.OK) return 0
        rc = ProsodyBuilder.build(s, voice.attrs, q, params.mode)
        out.append("\tprosody=$rc,${state(s)},${prosody(q)}")
        if (rc != SC.OK) return 0
        Front.assignDurations(s, voice)
        out.append("\tdurations=${state(s)}")
        rc = Front.rewrite(s, voice.frameRules, voice.ruleTests, voice.attrs)
        out.append("\tframerules=$rc,${s.count},${state(s)}")
        if (rc != SC.OK) return 0
        val storage = Frames.storageSize(s, voice, params.mouths)
        out.append("\tstorage=${storage?.bytes ?: 0},${storage?.total ?: 0},${state(s)}")
        if (storage == null) return 0
        for (i in 0 until s.count) {
            if (s.flags[i] == Phonemes.TERMINATOR) break
            if (s.phonemes[i] != 0 && s.flags[i] and 0x3f == 0) {
                out.append("\tbadphoneme")
                return 0
            }
        }
        val total = storage.total
        val f = U8Array(storage.bytes)
        val mouths = if (params.mouths) (total + 1) * 8 else -1
        val ok = Frames.build(s, voice, params.sex != 0, f, mouths, total)
        out.append("\tframes=${if (ok) 1 else 0},${crc(f.bytes)}")
        if (!ok) return 0
        Contour.apply(s, voice.attrs, q, f, total * 8, params.pitch, params.mode)
        out.append("\tcontour=${state(s)},${crc(f.bytes)}")
        Frames.finish(s, voice, f, mouths, total)
        out.append("\tfinish=${crc(f.bytes)}")
        return s.consumed
    }

    @Test
    fun `every stage matches the C`() {
        val rows = Golden.rows("stages.tsv")
        val failures = rows.mapNotNull { row ->
            val (rate, pitch, mode, sex, freq) = row[0].text().split(' ').map(String::toInt)
            val params = NarratorParams(rate = rate, pitch = pitch, mode = mode, sex = sex, sampleFrequency = freq,
                mouths = row[0].text().endsWith(" 1"))
            val input = row[1]
            val out = StringBuilder()
            try {
                var at = 0
                while (at < input.size) {
                    out.append("\t@$at")
                    val used = sentence(input, at, params, out)
                    if (used == 0) break
                    at += used
                }
            } catch (e: RuntimeException) {
                out.append("\t$e")
            }
            val want = row.drop(2).map { it.text() }
            val got = out.toString().split('\t').drop(1)
            val first = want.indices.firstOrNull { it >= got.size || want[it] != got[it] }
                ?: if (got.size != want.size) want.size else null
            first?.let {
                "${row[0].text()} ${show(input)}: first difference at ${want.getOrNull(it)?.substringBefore('=')}:" +
                    " want ${want.getOrNull(it)}, got ${got.getOrNull(it)}"
            }
        }
        assertEquals("${failures.size} of ${rows.size} differ:\n" + failures.take(25).joinToString("\n"), 0, failures.size)
    }
}
