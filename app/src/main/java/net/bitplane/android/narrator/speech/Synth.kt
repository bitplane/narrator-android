package net.bitplane.android.narrator.speech

/** narrator_rb's own parameters, as SCNarratorParams carries them. */
data class NarratorParams(
    /** Words per minute, 40 to 400. */
    val rate: Int = 150,
    /** Baseline pitch in Hz, 65 to 320. */
    val pitch: Int = 110,
    /** 0 natural, 1 robotic (flat pitch), 2 as 0 in this engine. */
    val mode: Int = 0,
    /** 0 male, 1 female. */
    val sex: Int = 0,
    /** 0 to 64; passed through to the sink. */
    val volume: Int = 64,
    /** 5000 to 28000 Hz. */
    val sampleFrequency: Int = 22200,
    /** Whether to produce the mouth-shape stream. */
    val mouths: Boolean = false,
)

/** Where synthesis goes. Return false from [pcm] or [mouth] to stop with [SC.ERR_OUTPUT]. */
interface Sink {
    /**
     * A block of 8-bit signed samples. [period] is the Paula period they were made for: the
     * sample rate is 3546895 / period (PAL).
     */
    fun pcm(samples: ByteArray, count: Int, period: Int, volume: Int): Boolean

    /** One sentence's mouth shapes, one byte per frame, before its audio. */
    fun mouth(shapes: ByteArray, from: Int, count: Int): Boolean = true

    /** Checked before each sentence and each block. */
    fun cancelled(): Boolean = false
}

/** [result] is an [SC] code; [errorOffset] is where in the input a bad phoneme was. */
data class SynthResult(val result: Int, val errorOffset: Int)

/** Port of speechcore's synth.c: validates, then synthesises sentence by sentence. */
class Synth(private val voice: VoiceTables) {
    private val state = Phonemes()
    private val prosody = Prosody()

    init {
        require(validVoice(voice)) { "voice tables are inconsistent" }
    }

    fun synth(phonemes: ByteArray, params: NarratorParams, sink: Sink): SynthResult {
        if (params.rate !in 40..400 || params.pitch !in 65..320 || params.sampleFrequency !in 5000..28000 ||
            params.volume !in 0..64 || params.mode !in 0..2 || params.sex !in 0..1
        ) {
            return SynthResult(SC.ERR_BAD_PARAM, 0)
        }
        var at = 0
        while (at < phonemes.size) {
            if (sink.cancelled()) return SynthResult(SC.ERR_CANCELLED, 0)
            val sentence = sentence(phonemes, at, params, sink)
            if (sentence.result != SC.OK) {
                val offset = if (sentence.errorOffset == 0) at else at + sentence.errorOffset
                return SynthResult(sentence.result, offset)
            }
            if (state.consumed == 0) break
            at += state.consumed
        }
        return SynthResult(SC.OK, 0)
    }

    /** SynthSentence. On success, state.consumed is how much of the input it used. */
    private fun sentence(input: ByteArray, from: Int, params: NarratorParams, sink: Sink): SynthResult {
        val s = state
        val parsed = Front.parse(s, voice, input, from, input.size - from)
        if (parsed.result != SC.OK) return SynthResult(parsed.result, parsed.errorOffset)
        if (s.count == 0) return OK

        Front.markOnsets(s, voice.attrs)
        var rc = Front.rewrite(s, voice.allophoneRules, voice.ruleTests, voice.attrs)
        if (rc != SC.OK) return SynthResult(rc, 0)
        rc = Front.spreadStress(s, voice.attrs)
        if (rc != SC.OK) return SynthResult(rc, 0)
        rc = ProsodyBuilder.build(s, voice.attrs, prosody, params.mode)
        if (rc != SC.OK) return SynthResult(rc, 0)
        Front.assignDurations(s, voice)
        rc = Front.rewrite(s, voice.frameRules, voice.ruleTests, voice.attrs)
        if (rc != SC.OK) return SynthResult(rc, 0)
        val storage = Frames.storageSize(s, voice, params.mouths) ?: return SynthResult(SC.ERR_NO_MEMORY, 0)
        var i = 0
        while (i < s.count && s.flags[i] != Phonemes.TERMINATOR) {
            if (s.phonemes[i] != 0 && s.flags[i] and 0x3f == 0) return SynthResult(SC.ERR_BAD_PHONEME, s.consumed)
            ++i
        }
        val total = storage.total
        val frames = U8Array(storage.bytes)
        val mouths = if (params.mouths) (total + 1) * 8 else -1
        if (!Frames.build(s, voice, params.sex != 0, frames, mouths, total)) {
            return SynthResult(SC.ERR_BAD_PHONEME, 0)
        }
        Contour.apply(s, voice.attrs, prosody, frames, total * 8, params.pitch, params.mode)
        Frames.finish(s, voice, frames, mouths, total)
        if (mouths >= 0 && !sink.mouth(frames.bytes, mouths, total)) return SynthResult(SC.ERR_OUTPUT, 0)
        return SynthResult(Render(frames, (total + 1) * 8, voice, params, sink).run(), 0)
    }

    private companion object {
        val OK = SynthResult(SC.OK, 0)

        fun validRules(rules: List<RewriteRule>, phonemes: Int, tests: Int): Boolean = rules.all { r ->
            intArrayOf(r.match, r.left, r.right, r.replace, r.insertBefore, r.insertAfter)
                .all { it == 0xff || it < phonemes } && r.testFirst + r.testCount <= tests
        }

        fun validVoice(v: VoiceTables): Boolean {
            val n = v.count
            val tables = listOf(
                v.names, v.attrs, v.f1, v.f2, v.f3, v.altF1, v.altF2, v.altF3, v.a1, v.a2, v.a3,
                v.voicing, v.rank, v.weight, v.transitionIn, v.transitionOut, v.mouth, v.stressed, v.unstressed,
            )
            if (n == 0 || n > 255 || tables.any { it.size < n } || v.gain.size != 32 ||
                v.allophoneRules.isEmpty() || v.frameRules.isEmpty() || v.wave.size != 4096 || v.amp.size != 1024 ||
                v.fricativeCount != 8 || v.fricativeLength != 480 || v.fricatives.size != 8 * 480 ||
                !validRules(v.allophoneRules, n, v.ruleTests.size) || !validRules(v.frameRules, n, v.ruleTests.size)
            ) {
                return false
            }
            return (0 until n).all {
                v.a1[it] <= 31 && v.a2[it] <= 29 && v.a3[it] <= 29 && v.stressed[it] <= 0x3f &&
                    v.unstressed[it] <= 0x3f && v.transitionIn[it] <= 0x3f && v.transitionOut[it] <= 0x3f
            }
        }
    }
}
