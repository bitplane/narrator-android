package net.bitplane.android.narrator

import net.bitplane.android.narrator.speech.Golden
import net.bitplane.android.narrator.speech.NarratorParams
import net.bitplane.android.narrator.speech.SC
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class TimeStretchTest {
    private val rate = 22030

    private class Collect : AudioOut {
        val bytes = ByteArrayOutputStream()
        override fun audio(pcm: ByteArray, length: Int): Boolean = true.also { bytes.write(pcm, 0, length) }
        fun samples(): ShortArray {
            val b = bytes.toByteArray()
            return ShortArray(b.size / 2) { ((b[it * 2].toInt() and 0xff) or (b[it * 2 + 1].toInt() shl 8)).toShort() }
        }
    }

    private fun pcm(samples: ShortArray): ByteArray = ByteArray(samples.size * 2).also {
        for ((i, s) in samples.withIndex()) {
            it[i * 2] = s.toByte()
            it[i * 2 + 1] = (s.toInt() shr 8).toByte()
        }
    }

    private fun sine(hz: Double, seconds: Double, amplitude: Double = 8000.0) =
        ShortArray((rate * seconds).toInt()) { (amplitude * sin(2 * PI * hz * it / rate)).roundToInt().toShort() }

    private fun stretch(factor: Double, samples: ShortArray, block: Int = 1024): ShortArray {
        val out = Collect()
        val stretch = TimeStretch(factor, out)
        val bytes = pcm(samples)
        var at = 0
        while (at < bytes.size) {
            val n = minOf(block * 2, bytes.size - at)
            assertTrue(stretch.audio(bytes.copyOfRange(at, at + n), n))
            at += n
        }
        assertTrue(stretch.finish())
        return out.samples()
    }

    /** Frequency from upward zero crossings over the steady middle. */
    private fun frequency(x: ShortArray): Double {
        val from = x.size / 4
        val to = x.size * 3 / 4
        val crossings = (from + 1 until to).count { x[it - 1] < 0 && x[it] >= 0 }
        return crossings * rate.toDouble() / (to - from)
    }

    private fun rms(x: ShortArray): Double {
        val mid = x.copyOfRange(x.size / 4, x.size * 3 / 4)
        return sqrt(mid.sumOf { it.toDouble() * it } / mid.size)
    }

    @Test
    fun `shortens by the factor`() {
        val input = sine(150.0, 4.0)
        for (factor in listOf(1.0, 1.5, 2.25, 3.0)) {
            val out = stretch(factor, input)
            assertEquals("$factor", input.size / factor, out.size.toDouble(), 600.0)
        }
    }

    @Test
    fun `keeps the pitch`() {
        for (hz in listOf(65.0, 110.0, 220.0, 320.0)) {
            val out = stretch(2.25, sine(hz, 3.0))
            assertEquals("$hz Hz", hz, frequency(out), hz * 0.02)
        }
    }

    @Test
    fun `keeps the loudness`() {
        val input = sine(110.0, 3.0)
        assertEquals(rms(input), rms(stretch(2.0, input)), rms(input) * 0.05)
    }

    @Test
    fun `gives the same however the input arrives`() {
        val input = sine(97.0, 2.0)
        val whole = stretch(1.7, input, block = input.size)
        for (block in listOf(1, 7, 256, 512, 4096)) {
            assertArrayEquals("blocks of $block", whole, stretch(1.7, input, block))
        }
    }

    @Test
    fun `stops when its output does`() {
        var calls = 0
        val stretch = TimeStretch(2.0, object : AudioOut {
            override fun audio(pcm: ByteArray, length: Int) = ++calls < 3
        })
        val bytes = pcm(sine(110.0, 2.0))
        assertFalse(stretch.audio(bytes, bytes.size))
        assertEquals(3, calls)
    }

    @Test
    fun `speeds up the narrator`() {
        val speaker = Speaker(Golden.resource)
        val text = "The quick brown fox jumps over the lazy dog. Then it sat down, and had a long think."
        val plain = Collect()
        assertEquals(SC.OK, speaker.speak(text, NarratorParams(rate = 400), true, plain))
        val fast = Collect()
        val stretch = TimeStretch(2.25, fast)
        assertEquals(SC.OK, speaker.speak(text, NarratorParams(rate = 400), true, stretch))
        assertTrue(stretch.finish())
        val ratio = plain.bytes.size().toDouble() / fast.bytes.size()
        assertTrue("ratio $ratio", abs(ratio - 2.25) < 0.05)
    }
}
