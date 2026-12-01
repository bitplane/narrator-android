package net.bitplane.android.narrator

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Speeds speech up by [factor] without raising its pitch, for rates past the narrator's 400 words
 * a minute: WSOLA. Frames are taken from the input at [factor] times the output's pace, each from
 * wherever near its place best continues the frame before, and overlap-added, so pitch periods
 * line up rather than being cut. Takes and gives 16-bit little-endian mono PCM. Call [finish]
 * after the last of the audio, to send what is still held.
 */
class TimeStretch(private val factor: Double, private val out: AudioOut) : AudioOut {
    init {
        require(factor >= 1.0) { "speeds up only: $factor" }
    }

    private var held = ShortArray(FRAME * 8)

    /** Input samples held, from absolute sample [start]. */
    private var count = 0
    private var start = 0L

    /** Absolute input samples received. */
    private val received get() = start + count

    /** Output frames made, and where in the input the last one came from. */
    private var frames = 0L
    private var last = 0L

    /** The second half of the last frame, still to be added to the next. */
    private val tail = DoubleArray(HOP)
    private val bytes = ByteArray(HOP * 2)

    override fun audio(pcm: ByteArray, length: Int): Boolean {
        val samples = length / 2
        make(count + samples)
        for (i in 0 until samples) {
            held[count + i] = ((pcm[i * 2].toInt() and 0xff) or (pcm[i * 2 + 1].toInt() shl 8)).toShort()
        }
        count += samples
        return run(final = false)
    }

    override fun cancelled() = out.cancelled()

    /** Sends the rest: frames up to the end of the input, then the last frame's tail. */
    fun finish(): Boolean {
        if (!run(final = true)) return false
        return emit(tail)
    }

    private fun run(final: Boolean): Boolean {
        val end = received
        while (true) {
            val place = (frames * HOP * factor).roundToLong()
            if (final) {
                if (place >= end) return true
            } else if (place + SEEK + FRAME > end) {
                return true
            }
            val from = if (frames == 0L) 0L else best(place)
            if (!add(from)) return false
            last = from
            ++frames
            drop(minOf(from + HOP, (frames * HOP * factor).roundToLong() - SEEK))
        }
    }

    /** Where near [place] a frame best continues the last one: the input that followed it. */
    private fun best(place: Long): Long {
        val follow = last + HOP
        var best = place.coerceAtLeast(start)
        var score = Double.NEGATIVE_INFINITY
        val low = (place - SEEK).coerceAtLeast(start)
        for (at in low..place + SEEK) {
            var dot = 0.0
            var energy = 0.0
            for (j in 0 until HOP) {
                val x = sample(at + j)
                dot += x * sample(follow + j)
                energy += x * x
            }
            val s = if (energy > 0) dot / sqrt(energy) else 0.0
            if (s > score) {
                score = s
                best = at
            }
        }
        return best
    }

    /** Overlap-adds the frame from [from]; sends its first half with the last frame's tail. */
    private fun add(from: Long): Boolean {
        val first = DoubleArray(HOP)
        for (j in 0 until HOP) {
            first[j] = tail[j] + sample(from + j) * WINDOW[j]
            tail[j] = sample(from + HOP + j) * WINDOW[HOP + j]
        }
        return emit(first)
    }

    private fun emit(samples: DoubleArray): Boolean {
        for (j in 0 until HOP) {
            val v = samples[j].roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            bytes[j * 2] = v.toByte()
            bytes[j * 2 + 1] = (v shr 8).toByte()
        }
        return out.audio(bytes, bytes.size)
    }

    /** Input at absolute [at]; silence past what has arrived. */
    private fun sample(at: Long): Double {
        val i = at - start
        return if (i in 0 until count) held[i.toInt()].toDouble() else 0.0
    }

    /** Forgets input before absolute [before], which no later frame can reach. */
    private fun drop(before: Long) {
        val n = (before - start).coerceIn(0, count.toLong()).toInt()
        if (n == 0) return
        held.copyInto(held, 0, n, count)
        count -= n
        start += n
    }

    private fun make(size: Int) {
        if (size > held.size) held = held.copyOf(maxOf(size, held.size * 2))
    }

    private companion object {
        /** 23 ms at the narrator's 22030 Hz: a few pitch periods, short of a phoneme. */
        const val FRAME = 512
        const val HOP = FRAME / 2

        /**
         * How far either side of its place a frame may come from: a span longer than the longest
         * pitch period, 339 samples at the narrator's lowest 65 Hz, so one always lines up.
         */
        const val SEEK = 176

        /** Periodic Hann, which sums to one at half overlap. */
        val WINDOW = DoubleArray(FRAME) { 0.5 - 0.5 * cos(2 * PI * it / FRAME) }
    }
}
