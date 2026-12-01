package net.bitplane.android.narrator

import net.bitplane.android.narrator.speech.Golden
import net.bitplane.android.narrator.speech.NarratorParams
import net.bitplane.android.narrator.speech.SC
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakerTest {
    private val speaker = Speaker(Golden.resource)

    private class Collect : AudioOut {
        var bytes = 0
        override fun audio(pcm: ByteArray, length: Int): Boolean = true.also { bytes += length }
    }

    @Test
    fun `plays at Paula's rate for the default frequency`() = assertEquals(22030, Speaker.sampleRate(22200))

    @Test
    fun `speaks a sentence`() {
        val out = Collect()
        assertEquals(SC.OK, speaker.speak("Hello, world.", NarratorParams(), true, out))
        assertTrue(out.bytes > 22030)
    }

    /** One run-on sentence far past the narrator's 512 phonemes, with long numbers in it. */
    @Test
    fun `speaks text much longer than one narrator sentence`() {
        val text = (1..400).joinToString(" ") { "word number $it and 1234567890123" }
        val out = Collect()
        assertEquals(SC.OK, speaker.speak(text, NarratorParams(), true, out))
        assertTrue(out.bytes > 22030 * 2 * 60)
    }

    @Test
    fun `keeps every piece within one synth call`() {
        val pieces = speaker.phonemize((1..200).joinToString(" ") { "antidisestablishmentarianism" })
        assertTrue(pieces.size > 1)
        assertTrue(pieces.all { it.size <= 480 })
    }

    @Test
    fun `survives hostile input`() {
        for (text in listOf("", " ", "#", "##", "]]]", "...", "?!?!", "\u0000\u0001", "😀".repeat(500),
            "a".repeat(5000), "1".repeat(5000), ". ".repeat(2000), "Q".repeat(300))) {
            assertEquals(SC.OK, speaker.speak(text, NarratorParams(), true, Collect()))
        }
    }

    @Test
    fun `reads numbers and symbols as words unless told not to`() {
        val text = "It was £20, or 50% off."
        assertEquals(listOf("It was twenty pounds, or fifty percent off."), speaker.chunks(text, readAsWords = true))
        val literal = speaker.chunks(text, readAsWords = false).joinToString(" ")
        assertTrue(literal, "20" in literal && "twenty" !in literal)
    }

    @Test
    fun `survives hostile input read literally`() {
        for (text in listOf("", "#", "£€¥", "😀".repeat(500), "1".repeat(5000), "\u0000")) {
            assertEquals(SC.OK, speaker.speak(text, NarratorParams(), false, Collect()))
        }
    }

    @Test
    fun `says number words with the free table's own pronunciations`() {
        val phonemes = String(speaker.translate("in nineteen ninety, eh?")!!, Charsets.US_ASCII)
        assertEquals("IN NAY4NTIYN NAY4NTIY, EH4?", phonemes.split(' ').filter { it.isNotEmpty() }.joinToString(" "))
    }

    @Test
    fun `stops when asked`() {
        var blocks = 0
        val out = object : AudioOut {
            override fun audio(pcm: ByteArray, length: Int) = true.also { blocks++ }
            override fun cancelled() = blocks >= 3
        }
        assertEquals(SC.ERR_CANCELLED, speaker.speak("One. Two. Three. Four. Five. Six.", NarratorParams(), true, out))
        assertEquals(3, blocks)
    }
}
