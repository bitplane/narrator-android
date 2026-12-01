package net.bitplane.android.narrator.speech

import net.bitplane.android.narrator.speech.Golden.show
import net.bitplane.android.narrator.speech.Golden.text
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.zip.CRC32

class SynthTest {
    /** What tools/oracle's CapturePcm and CaptureMouth record. */
    private class Capture : Sink {
        val pcm = CRC32()
        val mouth = CRC32()
        var samples = 0
        var mouths = 0
        var period = 0

        override fun pcm(samples: ByteArray, count: Int, period: Int, volume: Int): Boolean {
            pcm.update(samples, 0, count)
            this.samples += count
            this.period = period
            return true
        }

        override fun mouth(shapes: ByteArray, from: Int, count: Int): Boolean {
            mouth.update(shapes, from, count)
            mouths += count
            return true
        }
    }

    private fun hex(crc: CRC32) = crc.value.toString(16).padStart(8, '0')

    private fun params(field: String): NarratorParams {
        val (rate, pitch, mode, sex, freq, mouths) = field.split(' ').map(String::toInt)
        return NarratorParams(rate = rate, pitch = pitch, mode = mode, sex = sex, sampleFrequency = freq, mouths = mouths != 0)
    }

    private operator fun <T> List<T>.component6(): T = this[5]

    private fun check(name: String, withParams: Boolean) {
        val synth = Synth(Golden.voice)
        val rows = Golden.rows(name)
        val failures = rows.mapNotNull { row ->
            val fields = if (withParams) row.drop(1) else row
            val params = if (withParams) params(row[0].text()) else params("150 110 0 0 22200 0")
            val phonemes = fields[0]
            val want = fields.drop(1).joinToString(" ") { it.text() }
            val capture = Capture()
            val got = try {
                val r = synth.synth(phonemes, params, capture)
                listOf(r.result, r.errorOffset, capture.samples, capture.period, hex(capture.pcm), capture.mouths,
                    hex(capture.mouth)).joinToString(" ")
            } catch (e: RuntimeException) {
                e.toString()
            }
            if (got == want) null else "${if (withParams) row[0].text() + " " else ""}${show(phonemes)}: want $want, got $got"
        }
        assertEquals("${failures.size} of ${rows.size} differ:\n" + failures.take(20).joinToString("\n"), 0, failures.size)
    }

    @Test
    fun `matches the C on the corpus`() = check("synth.tsv", withParams = false)

    @Test
    fun `matches the C across parameters`() = check("synth-params.tsv", withParams = true)

    @Test
    fun `rejects out of range parameters`() {
        val synth = Synth(Golden.voice)
        val sink = Capture()
        for (bad in listOf(NarratorParams(rate = 39), NarratorParams(pitch = 321), NarratorParams(mode = 3),
            NarratorParams(sex = 2), NarratorParams(volume = 65), NarratorParams(sampleFrequency = 4999))) {
            assertEquals(SC.ERR_BAD_PARAM, synth.synth("AH".toByteArray(), bad, sink).result)
        }
    }

    @Test
    fun `stops when cancelled`() {
        var blocks = 0
        val sink = object : Sink {
            override fun pcm(samples: ByteArray, count: Int, period: Int, volume: Int) = true.also { blocks++ }
            override fun cancelled() = blocks >= 2
        }
        val r = Synth(Golden.voice).synth("/HEH4LOW WER4LD. HAW AA4R YUW?".toByteArray(), NarratorParams(), sink)
        assertEquals(SC.ERR_CANCELLED, r.result)
        assertEquals(2, blocks)
    }
}
