package net.bitplane.android.narrator

import net.bitplane.android.narrator.speech.NarratorParams
import net.bitplane.android.narrator.speech.Resource
import net.bitplane.android.narrator.speech.SC
import net.bitplane.android.narrator.speech.Sink
import net.bitplane.android.narrator.speech.Synth
import net.bitplane.android.narrator.speech.Translator
import net.bitplane.android.narrator.text.Chunker
import net.bitplane.android.narrator.text.Expander
import net.bitplane.android.narrator.text.Lexicon
import net.bitplane.android.narrator.text.TextCleaner
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/** Where [Speaker] sends audio: 16-bit little-endian mono PCM at [Speaker.sampleRate]. */
interface AudioOut {
    /** Return false to stop. */
    fun audio(pcm: ByteArray, length: Int): Boolean

    fun cancelled(): Boolean = false
}

/**
 * Text to audio: what speech.device does on AROS, plus the clean-up an Android engine needs
 * because apps send it anything. Not thread-safe; give each thread its own.
 */
class Speaker(resource: Resource) {
    private val translator = Translator(requireNotNull(resource.translator) { "resource has no translator" })
    private val synth = Synth(requireNotNull(resource.voice) { "resource has no voice" })

    companion object {
        /** Paula's clock on a PAL Amiga, which narrator-ts takes as the reference. */
        const val PAL_CLOCK = 3546895.0

        /** The narrator picks its Paula period from the sample frequency asked for; this is what that plays at. */
        fun sampleRate(sampleFrequency: Int): Int = (PAL_CLOCK / (0x369c78 / sampleFrequency)).roundToInt()

        /** The phoneme bytes one synth call is given: well under the parser's 512 phonemes. */
        private const val MAX_PHONEMES = 480

        private val word = Regex("[A-Za-z']+")
    }

    /** Speaks [text]; the result is an [SC] code: OK, or ERR_CANCELLED or ERR_OUTPUT if [out] stopped it. */
    fun speak(text: CharSequence, params: NarratorParams, out: AudioOut): Int {
        val pcm16 = ByteArray(SC.PCM_BLOCK_SIZE * 2)
        val sink = object : Sink {
            override fun pcm(samples: ByteArray, count: Int, period: Int, volume: Int): Boolean {
                for (i in 0 until count) {
                    pcm16[i * 2] = 0
                    pcm16[i * 2 + 1] = samples[i]
                }
                return out.audio(pcm16, count * 2)
            }

            override fun cancelled() = out.cancelled()
        }
        for (chunk in Chunker.chunks(TextCleaner.clean(Expander.expand(text)))) {
            for (phonemes in phonemize(chunk)) {
                if (out.cancelled()) return SC.ERR_CANCELLED
                val result = synth.synth(phonemes, params, sink).result
                // Anything else is a phrase the engine couldn't say: skip it rather than stop.
                if (result == SC.ERR_CANCELLED || result == SC.ERR_OUTPUT) return result
            }
        }
        return SC.OK
    }

    /** The phonemes for [text], split further where they'd be too long for one synth call. */
    fun phonemize(text: String): List<ByteArray> {
        val phonemes = translate(text)
        if (phonemes != null && phonemes.size <= MAX_PHONEMES) return listOf(phonemes)
        val (first, second) = Chunker.halve(text) ?: return emptyList()
        return phonemize(first) + phonemize(second)
    }

    /**
     * [text] through the translator, with [Lexicon] words spliced in as phonemes. The translator
     * works a word at a time, so cutting its input at word boundaries changes nothing else.
     */
    fun translate(text: String): ByteArray? {
        val out = ByteArrayOutputStream()
        var at = 0
        fun rules(until: Int): Boolean {
            if (until <= at) return true
            val phonemes = translator.translate(text.substring(at, until).toByteArray(Charsets.US_ASCII)) ?: return false
            out.write(phonemes)
            return true
        }
        for (m in word.findAll(text)) {
            val phonemes = Lexicon.phonemes(m.value) ?: continue
            if (!rules(m.range.first)) return null
            out.write(" $phonemes ".toByteArray(Charsets.US_ASCII))
            at = m.range.last + 1
        }
        if (!rules(text.length)) return null
        return out.toByteArray()
    }
}
