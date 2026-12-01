package net.bitplane.android.narrator.speech

/** Port of speechcore's synth_contour.c: syllable marks, then pitch periods into the frames. */
internal object Contour {
    private const val FRAME = 8

    private fun attrs(attrs: IntArray, p: Int): Int = if (p == 0xff) 0 else attrs[p]

    private fun markContour(s: Phonemes, attrs: IntArray) {
        var i = 0
        while (i < s.count && s.stress[i] != 0xff) {
            s.stress[i] = s.stress[i] and 0xf0
            ++i
        }
        i = -1
        while (true) {
            ++i
            if (i >= s.count || s.phonemes[i] == 0xff) return
            var a = attrs(attrs, s.phonemes[i])
            var st = s.stress[i]
            markedAgain@ while (st and 0x80 != 0) {
                // NOTE: the C can only get here past the end with a vowel right before the
                // terminator, where it loops forever. The parser always ends a sentence with a
                // dash or a terminal phoneme, so that shouldn't happen; this stops rather than hangs.
                if (i >= s.count) return
                while (a and 1 == 0) {
                    ++i
                    if (i >= s.count || s.phonemes[i] == 0xff) return
                    a = attrs(attrs, s.phonemes[i])
                    st = s.stress[i]
                    if (st and 0x80 != 0 || a and (1 shl 25) != 0) {
                        s.stress[i - 1] = s.stress[i - 1] or 1
                        s.stress[i] = s.stress[i] or 6
                        continue@markedAgain
                    }
                }
                s.stress[i] = s.stress[i] or 1
                if (a and (1 shl 7) != 0 ||
                    (i + 1 < s.count && (s.phonemes[i + 1] == 0x18 || s.phonemes[i + 1] == 0x17))
                ) {
                    if (i + 2 < s.count) s.stress[i + 2] = s.stress[i + 2] or 2
                } else if (i + 1 < s.count) {
                    s.stress[i + 1] = s.stress[i + 1] or 2
                }
                var end = i + 1
                while (true) {
                    ++i
                    if (i >= s.count || s.phonemes[i] == 0xff) {
                        i = s.count
                        break
                    }
                    a = attrs(attrs, s.phonemes[i])
                    st = s.stress[i]
                    if (st and 0x80 != 0 || a and (1 shl 25) != 0) break
                    if (a and (1 shl 9) != 0) end = i + 1
                }
                if (end < s.count) s.stress[end] = s.stress[end] or 4
            }
        }
    }

    private fun periodFor(c: Int, v: Int): Int = if (v == 0) 0xff else u8(c / v)

    private fun putPitch(f: U8Array, bytes: Int, at: Int, value: Int) {
        if (at < bytes) f[at] = value
    }

    private fun assignPitch(s: Phonemes, q: Prosody, f: U8Array, bytes: Int, pitch: Int, mode: Int) {
        val arr = q.arr
        val row = Prosody.ROW
        val c = u16(0x12a188 / pitch)
        var i = 0
        var v = 0
        var at = 0
        if (mode == 1) {
            val flat = periodFor(c, 0x6e)
            at = 7
            while (at < bytes && f[at] != 0xff) {
                f[at] = flat
                at += 8
            }
            return
        }
        while (true) {
            if (i >= s.count || s.flags[i] == 0xff) {
                if (v == 0) {
                    val flat = periodFor(c, 0x6e)
                    at = 7
                    while (at + 8 < bytes) {
                        f[at] = flat
                        at += 8
                    }
                } else if (at > 0) {
                    putPitch(f, bytes, at - 1, periodFor(c, arr[2 * row + v - 1]))
                }
                return
            }
            val duration = s.flags[i] and 0x3f
            if (s.stress[i++] and 1 == 0) {
                at += duration * FRAME
                continue
            }
            val hi = arr[0 * row + v]
            val mid = arr[1 * row + v]
            val lo = arr[2 * row + v]
            val rise = (arr[3 * row + v] and 0x70) shr 1
            ++v
            putPitch(f, bytes, at + 7, periodFor(c, hi))
            var span = duration * FRAME
            while (true) {
                if (i >= s.count || s.flags[i] == 0xff) break
                val d = s.flags[i] and 0x3f
                val fall = s.stress[i] and 2
                ++i
                if (fall != 0) break
                span = u16(span + d * FRAME)
            }
            var off = span
            if (rise != 0) {
                val frames = off shr 3
                off = u16((frames - (frames shr 1)) shl 3)
            }
            if (off == 0) off = FRAME
            putPitch(f, bytes, at + off - 1, periodFor(c, lo))
            var travel = if (hi > mid) hi - mid else mid - hi
            val scaled = u16(travel shl 5)
            travel = u16(travel + (if (mid > lo) mid - lo else lo - mid))
            if (travel != 0) {
                var m = scaled / travel
                m = u16(m * off)
                m = u16((m shr 8) shl 3)
                if (m == 0) m = FRAME
                putPitch(f, bytes, at + m - 1, periodFor(c, mid))
            }
            --i
            at += span
            if (rise == 0) continue
            while (true) {
                if (i >= s.count || s.flags[i] == 0xff) break
                val d = s.flags[i] and 0x3f
                val end = s.stress[i] and 4
                ++i
                if (end != 0) break
                at += d * FRAME
            }
            if (at > 0) putPitch(f, bytes, at - 1, periodFor(c, u8(lo + rise)))
            if (i > 0) --i
        }
    }

    fun apply(s: Phonemes, attrs: IntArray, q: Prosody, frames: U8Array, frameBytes: Int, pitch: Int, mode: Int) {
        markContour(s, attrs)
        assignPitch(s, q, frames, frameBytes, pitch, mode)
    }
}
