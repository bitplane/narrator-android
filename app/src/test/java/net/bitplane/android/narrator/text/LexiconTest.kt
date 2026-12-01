package net.bitplane.android.narrator.text

import net.bitplane.android.narrator.speech.Golden
import net.bitplane.android.narrator.speech.NarratorParams
import net.bitplane.android.narrator.speech.SC
import net.bitplane.android.narrator.speech.Sink
import net.bitplane.android.narrator.speech.Synth
import org.junit.Assert.assertEquals
import org.junit.Test

class LexiconTest {
    @Test
    fun `the narrator accepts every entry`() {
        val synth = Synth(Golden.voice)
        val sink = object : Sink {
            override fun pcm(samples: ByteArray, count: Int, period: Int, volume: Int) = true
        }
        val bad = Lexicon.entries.filter { (_, phonemes) ->
            synth.synth("$phonemes.".toByteArray(), NarratorParams(), sink).result != SC.OK
        }
        assertEquals(emptyMap<String, String>(), bad)
    }

    @Test
    fun `lookup ignores case`() = assertEquals("NAY4NTIY", Lexicon.phonemes("Ninety"))
}
