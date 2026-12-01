package net.bitplane.android.narrator.speech

/**
 * Port of speechcore's synth_render.c: frames to 8-bit samples, two per step, in blocks of
 * [SC.PCM_BLOCK_SIZE]. The 68k's data registers d0 to d4 keep their names; each is a 32-bit
 * value whose halves are used separately, so they're Ints with the C's unsigned shifts.
 *
 * As in the C (and narrator.device), a partly filled last block is never sent.
 */
internal class Render(
    private val frames: U8Array,
    private val length: Int,
    private val voice: VoiceTables,
    private val params: NarratorParams,
    private val sink: Sink,
) {
    private val out = ByteArray(SC.PCM_BLOCK_SIZE)
    private var used = 0
    private var fp = 0
    private var d0 = 0
    private var d1 = 0
    private var d2 = 0
    private var d3 = 0
    private var d4 = 0
    private var f1inc = 0
    private var f2f3inc = 0
    private var cur = 0
    private var voicing = 0
    private var noiseAmp = 0
    /** Offset of the current fricative table in voice.fricatives, or -1 for none. */
    private var noise = -1
    private var noiseIndex = 0
    private var noiseStep = 1
    private var waveAt = 0
    private var waveCount = 0
    private val waveSpan = if (params.sex != 0) 9 else 11
    private var mixed = false
    private var periodCount = 0
    private var audioPeriod = 0
    private var done = false

    private companion object {
        const val AMP_MASK = 0x3ff
        fun word(v: Int): Int = v and 0xffff
        fun high(v: Int): Int = v ushr 16
        fun swap(v: Int): Int = (word(v) shl 16) or high(v)
        fun decWord(v: Int): Int = (v and 0xffff0000.toInt()) or word(word(v) - 1)
    }

    private fun pulse() {
        d1 = 0
        d2 = 0
        waveAt = 0
        waveCount = waveSpan
        d0 = (d0 and 0xffff0000.toInt()) or frames[cur + 7]
        d3 = frames[cur + 3] shl 5
        d4 = ((frames[cur + 5] shl 5) shl 16) or (frames[cur + 4] shl 5)
    }

    private fun decode(): Boolean {
        if (fp + 8 > length) return false
        cur = fp
        if (frames[cur] and 0x80 != 0) return false
        f1inc = frames[cur]
        f2f3inc = (frames[cur + 1] shl 16) or (frames[cur + 2] shl 1)
        voicing = frames[cur + 6]
        noise = -1
        if (voicing != 0) {
            val table = (voicing shr 4) and 7
            if (voicing and 0x80 != 0) mixed = true else d3 = 0
            noiseAmp = (voicing and 15) shl 5
            if (table < voice.fricativeCount) noise = table * voice.fricativeLength
        }
        if (voicing in 1 until 0x80) {
            var base = 0
            while (base <= 8) {
                if (fp + base + 5 < length) {
                    frames[fp + base + 3] = 0
                    frames[fp + base + 4] = 0
                    frames[fp + base + 5] = 0
                }
                base += 8
            }
        }
        fp += 8
        return true
    }

    private fun nextFrame(): Boolean {
        if (!decode()) return false
        d0 = (d0 and 0xffff0000.toInt()) or periodCount
        d0 = swap(d0)
        d0 = decWord(d0)
        if (s16(word(d0)) < 0) pulse()
        d0 = swap(d0)
        return true
    }

    /** EMIT_VALUES: SC.OK, or why the sink stopped us. */
    private fun emit(a: Int, b: Int): Int {
        out[used++] = a.toByte()
        out[used++] = b.toByte()
        if (used == SC.PCM_BLOCK_SIZE) {
            used = 0
            if (sink.cancelled()) return SC.ERR_CANCELLED
            if (!sink.pcm(out, SC.PCM_BLOCK_SIZE, audioPeriod, params.volume)) return SC.ERR_OUTPUT
        }
        return SC.OK
    }

    private fun noiseByte(): Int = if (noise < 0) 0 else voice.fricatives[noise + noiseIndex]

    private fun stepNoise() {
        noiseIndex = u16(noiseIndex + noiseStep)
        if (noiseIndex == 0 || noiseIndex == 0x1df) noiseStep = -noiseStep
    }

    /** harmonic_loop, until the frame runs out: SC.OK, or why the sink stopped us. */
    private fun harmonic(): Int {
        val wave = voice.wave
        val amp = voice.amp
        while (true) {
            val first: Int
            val second: Int
            if (voicing == 0) {
                var v = wave[waveAt + ((word(d1) shr 4) and 0x3f)] or d3
                var acc = amp[v and AMP_MASK]
                v = wave[waveAt + ((d2 ushr 4) and 0xfff)] or word(d4)
                acc = u8(acc + amp[v and AMP_MASK])
                v = wave[waveAt + (high(d2 ushr 4) and 0xfff)] or high(d4)
                acc = u8(acc + amp[v and AMP_MASK])
                first = acc
                second = acc
            } else {
                val b = noiseByte()
                d4 = 0
                val w = wave[waveAt + ((word(d1) shr 4) and 0x3f)] and 0x1f
                val voiced = amp[(w or d3) and AMP_MASK]
                first = u8(voiced + amp[(((b and 15) shl 1) or noiseAmp) and AMP_MASK])
                second = u8(amp[(((b and 0xf0) shr 3) or noiseAmp) and AMP_MASK] + voiced)
                stepNoise()
            }
            val rc = emit(first, second)
            if (rc != SC.OK) return rc
            if (voicing == 0) {
                d1 = word(d1 + f1inc) and 0x3ff
                d2 = swap(swap(d2) + f2f3inc) and 0x03ff03ff
                if (--waveCount == 0) {
                    waveAt += 0x40
                    waveCount = waveSpan
                }
            } else {
                d1 = word(d1 + f1inc) and 0x3ff
                d2 = 0
            }
            d0 = decWord(d0)
            if (s16(word(d0)) < 0) {
                if (!nextFrame()) done = true
                return SC.OK
            }
            d0 = swap(d0)
            d0 = decWord(d0)
            if (s16(word(d0)) < 0) {
                // LOCAL_PULSE: as pulse(), but leaves the frame's other state alone.
                d1 = 0
                d2 = 0
                waveAt = 0
                waveCount = waveSpan
                d0 = (d0 and 0xffff0000.toInt()) or frames[cur + 7]
                d3 = frames[cur + 3] shl 5
                d4 = ((frames[cur + 5] shl 5) shl 16) or (frames[cur + 4] shl 5)
            }
            d0 = swap(d0)
        }
    }

    /** noise_loop, until the frame runs out. */
    private fun noise(): Int {
        val amp = voice.amp
        while (true) {
            val b = noiseByte()
            d4 = 0
            // The nibble offsets occupy bits below noise_amp, so addition is the same index as
            // narrator's OR without needing a trailing mask.
            val rc = emit(amp[noiseAmp + ((b and 15) shl 1)], amp[noiseAmp + ((b and 0xf0) shr 3)])
            if (rc != SC.OK) return rc
            stepNoise()
            d0 = decWord(d0)
            if (s16(word(d0)) < 0) {
                if (!nextFrame()) done = true
                return SC.OK
            }
        }
    }

    fun run(): Int {
        var n = params.sampleFrequency * 0x4b
        n = u16(n / params.rate)
        periodCount = u16((n / 0x3c) shr 1)
        audioPeriod = u16(0x369c78 / params.sampleFrequency)
        d0 = periodCount shl 16
        if (!decode()) return SC.OK
        pulse()
        d0 = swap(d0)
        while (!done) {
            val rc = if (voicing == 0) {
                mixed = false
                harmonic()
            } else if (!mixed) {
                noise()
            } else {
                harmonic()
            }
            if (rc != SC.OK) return rc
        }
        return SC.OK
    }
}
