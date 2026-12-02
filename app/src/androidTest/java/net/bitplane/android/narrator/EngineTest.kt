package net.bitplane.android.narrator

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Drives the engine through Android's own TextToSpeech client, bound by package name so the
 * device's default engine is left alone. The WAVs it writes are kept for listening to:
 * `adb pull /sdcard/Android/data/net.bitplane.android.narrator/files/`.
 */
@RunWith(AndroidJUnit4::class)
class EngineTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var tts: TextToSpeech
    private val done = HashMap<String, CountDownLatch>()

    @Before
    fun bind() {
        val ready = CountDownLatch(1)
        var status = TextToSpeech.ERROR
        tts = TextToSpeech(context, { status = it; ready.countDown() }, context.packageName)
        assertTrue(ready.await(20, TimeUnit.SECONDS))
        assertEquals(TextToSpeech.SUCCESS, status)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) = Unit
            override fun onDone(id: String) = done.getValue(id).countDown()
            @Deprecated("Deprecated in Java")
            override fun onError(id: String) = Unit
        })
    }

    @After
    fun unbind() = tts.shutdown()

    /** Synthesises [text] to a WAV and returns its sample rate, channels, bits and data length. */
    private fun wav(name: String, text: String): IntArray {
        val file = File(context.getExternalFilesDir(null), "$name.wav").apply { delete() }
        done[name] = CountDownLatch(1)
        assertEquals(TextToSpeech.SUCCESS, tts.synthesizeToFile(text, Bundle(), file, name))
        assertTrue("$name never finished", done.getValue(name).await(60, TimeUnit.SECONDS))
        val header = ByteBuffer.wrap(file.readBytes(), 0, 44).order(ByteOrder.LITTLE_ENDIAN)
        return intArrayOf(header.getInt(24), header.getShort(22).toInt(), header.getShort(34).toInt(), header.getInt(40))
    }

    @Test
    fun offersItsVoices() {
        val names = tts.voices.map { it.name }.toSet()
        assertEquals(NarratorVoice.entries.map { it.id }.toSet() + NarratorVoice.SETTINGS, names)
        tts.language = java.util.Locale.US
        assertEquals(NarratorVoice.SETTINGS, tts.voice.name)
        assertEquals(TextToSpeech.LANG_COUNTRY_AVAILABLE, tts.isLanguageAvailable(java.util.Locale.US))
        assertEquals(TextToSpeech.LANG_AVAILABLE, tts.isLanguageAvailable(java.util.Locale.UK))
        assertEquals(TextToSpeech.LANG_NOT_SUPPORTED, tts.isLanguageAvailable(java.util.Locale.FRANCE))
    }

    @Test
    fun speaksInEachVoice() {
        for (voice in NarratorVoice.entries) {
            tts.voice = tts.voices.first { it.name == voice.id }
            val (rate, channels, bits, data) = wav(voice.id, "Hello. I am the Amiga narrator, speaking for Android.")
            assertEquals(22030, rate)
            assertEquals(1, channels)
            assertEquals(16, bits)
            // About three seconds of speech.
            assertTrue("${voice.id}: $data bytes", data > 22030 * 2 * 2)
        }
    }

    @Test
    fun followsRateAndPitch() {
        tts.voice = tts.voices.first { it.name == NarratorVoice.MALE.id }
        val text = "The quick brown fox jumps over the lazy dog."
        tts.setSpeechRate(1f)
        val normal = wav("rate-normal", text)[3]
        tts.setSpeechRate(2f)
        val fast = wav("rate-fast", text)[3]
        tts.setSpeechRate(1f)
        tts.setPitch(1.5f)
        wav("pitch-high", text)
        tts.setPitch(1f)
        assertTrue("fast $fast vs normal $normal", fast < normal * 0.7)
    }

    /** Past 2.67x the narrator is at its fastest, and the audio is sped up the rest of the way. */
    @Test
    fun goesFasterThanTheNarrator() {
        tts.voice = tts.voices.first { it.name == NarratorVoice.MALE.id }
        val text = "The quick brown fox jumps over the lazy dog. Then it sat down, and had a long think."
        tts.setSpeechRate(2.5f)
        val fast = wav("rate-2.5", text)[3]
        tts.setSpeechRate(5f)
        val faster = wav("rate-5", text)[3]
        tts.setSpeechRate(1f)
        val ratio = fast.toDouble() / faster
        assertTrue("2.5x $fast vs 5x $faster: $ratio", ratio > 1.9 && ratio < 2.1)
    }

    @Test
    fun readsAParagraph() {
        tts.voice = tts.voices.first { it.name == NarratorVoice.FEMALE.id }
        val text = """
            The Amiga’s narrator first spoke in 1985. It turned text into phonemes with a set of
            letter-to-sound rules, then phonemes into sound with a formant synthesiser small enough
            to fit beside everything else in a quarter of a megabyte — and it’s still intelligible,
            mostly. This one’s voice was rebuilt from published phonetics: café, naïve, and all.
        """.trimIndent()
        assertTrue(wav("paragraph", text)[3] > 22030 * 2 * 10)
    }

    @Test
    fun readsNumbersAndSymbols() {
        tts.voice = tts.voices.first { it.name == NarratorVoice.MALE.id }
        val text = """
            Call 0800 123 4567 before 3:45pm on 2024-03-15. Tickets cost $12.50, or £9.99 for the
            1st 100 people; that's 50% off. It's 21°C and 5km to the BBC, says Dr. Smith & co. at
            narrator@example.com. The Amiga 1000 shipped in 1985 with 256 KB of RAM.
        """.trimIndent()
        assertTrue(wav("numbers", text)[3] > 22030 * 2 * 10)
    }
}
