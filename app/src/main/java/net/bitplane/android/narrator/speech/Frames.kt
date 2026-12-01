package net.bitplane.android.narrator.speech

/**
 * Port of speechcore's synth_frames.c and synth_interpolate.c: phonemes to 8-byte frames
 * (F1 F2 F3 A1 A2 A3 voicing period), then the smoothing passes.
 *
 * Frames and the mouth stream share one buffer, as in the C, which puts the mouths straight
 * after the frames' terminator.
 */
internal object Frames {
    private const val FRAME = 8
    private const val DUR = 0x3f
    private const val END = 0xff
    private const val HOLE = 0xfe
    private const val ARRAY_SIZE = Phonemes.ARRAY_SIZE

    private fun attrs(attrs: IntArray, p: Int): Int = if (p == 0xff) 0 else attrs[p]

    private fun compact(s: Phonemes, attrs: IntArray): Boolean {
        var w = 0
        for (r in 0 until ARRAY_SIZE) {
            val p = s.phonemes[r]
            if (p == 0xff) {
                s.phonemes[w] = 0xff
                s.stress[w] = 0xff
                s.flags[w] = 0xff
                return true
            }
            if (attrs(attrs, p) and (1 shl 20) != 0) continue
            if (w >= ARRAY_SIZE - 1) return false
            s.phonemes[w] = p
            s.stress[w] = s.stress[r]
            s.flags[w++] = s.flags[r]
        }
        return false
    }

    private fun continuation(s: Phonemes, v: VoiceTables): Boolean {
        var i = 0
        while (i < ARRAY_SIZE) {
            val p = s.phonemes[i]
            if (p == 0xff) return true
            if (p == 0x17) {
                if (i == 0) return false
                var sum = (s.flags[i] and DUR) + (s.flags[i - 1] and DUR)
                sum = (sum - (sum shr 2)) shr 1
                s.flags[i] = (s.flags[i] and 0xc0) or sum
                s.flags[i - 1] = (s.flags[i - 1] and 0xc0) or sum
                ++i
                continue
            }
            val a = attrs(v.attrs, p)
            if (a and (1 shl 7) != 0) {
                if (i + 1 >= ARRAY_SIZE) return false
                val half = (s.flags[i] and DUR) shr 1
                s.flags[i + 1] = s.flags[i + 1] or half
                s.flags[i] = (s.flags[i] and 0xc0) or u8(half + 1)
                i += 2
                continue
            }
            if (a and (1 shl 21) == 0) {
                ++i
                continue
            }
            if (i == 0) return false
            s.stress[i] = s.stress[i - 1] and 0x7f
            s.flags[i] = if (s.stress[i] and 0x10 != 0) v.stressed[p] else v.unstressed[p]
            ++i
            if (a and (1 shl 13) != 0) {
                if (i >= ARRAY_SIZE) return false
                val next = attrs(v.attrs, s.phonemes[i])
                val code = when {
                    next and (1 shl 3) != 0 -> 3
                    next and (1 shl 6) != 0 -> 6
                    next and (1 shl 5) != 0 -> 5
                    else -> 4
                }
                s.stress[i - 1] = (s.stress[i - 1] and 0xf0) or code
            }
        }
        return false
    }

    /** Frame count and the buffer size for them (and the mouths), or null if the sentence won't fit. */
    class Storage(val bytes: Int, val total: Int)

    fun storageSize(s: Phonemes, v: VoiceTables, mouths: Boolean): Storage? {
        if (!compact(s, v.attrs) || !continuation(s, v)) return null
        var total = 0
        var i = 0
        while (i < ARRAY_SIZE && s.phonemes[i] != Phonemes.TERMINATOR) {
            total += s.flags[i] and DUR
            ++i
        }
        if (i == ARRAY_SIZE) return null
        // The original mouth smoother reads six clear bytes beyond the logical stream. The C
        // reserves them explicitly instead of relying on allocator dirt.
        return Storage((total + 1) * 8 + (if (mouths) total + 6 else 0), total)
    }

    private fun blend(s: Phonemes, v: VoiceTables, f: U8Array) {
        var at = 0
        var i = 0
        while (true) {
            at += (s.flags[i] and DUR) * FRAME
            val next = s.phonemes[i + 1]
            if (next == 0xff) return
            val nextAttrs = attrs(v.attrs, next)
            if (nextAttrs and (1 shl 21) != 0 && nextAttrs and 0x2c00 != 0 || at < FRAME) {
                ++i
                continue
            }
            val here = s.phonemes[i]
            val mine = v.rank[here]
            val theirs = v.rank[next]
            val w = v.weight[if (theirs >= mine) next else here]
            for (k in 0 until 6) {
                val from = f[at + k]
                val to = f[at - FRAME + k]
                val base = if (theirs >= mine) to else from
                val other = if (theirs >= mine) from else to
                if (k < 3 && (base == 0 || other == 0)) continue
                val d = s16(other - base)
                f[at + k] = ((d * w) shr 5) + base
            }
            ++i
        }
    }

    private fun markOne(f: U8Array, bytes: Int, at: Int, keep: Boolean): Boolean {
        if (at > bytes || bytes - at < 6) return false
        f[at] = 0
        f[at + 1] = 0
        f[at + 2] = 0
        if (!keep) {
            f[at + 3] = 0xfe
            f[at + 4] = 0xfe
            f[at + 5] = 0xfe
        }
        return true
    }

    private fun markTransitions(s: Phonemes, v: VoiceTables, f: U8Array, bytes: Int): Boolean {
        var at = (s.flags[0] and DUR) * FRAME
        var i = 1
        while (true) {
            val here = s.phonemes[i]
            if (here == 0xff) return true
            val prev = s.phonemes[i - 1]
            val next = s.phonemes[i + 1]
            val duration = s.flags[i] and DUR
            val a = attrs(v.attrs, here)
            if (a and ((1 shl 10) or (1 shl 11)) != 0) {
                at += duration * FRAME
                ++i
                continue
            }
            val mine = v.rank[here]
            var head = if (v.rank[prev] > mine) v.transitionIn[prev] else v.transitionOut[here]
            var tail = if (next == 0xff) 0 else if (v.rank[next] >= mine) v.transitionIn[next] else v.transitionOut[here]
            var middle = 0
            var shrink = 2
            var keepHead = false
            var keepTail = false
            if (a and (1 shl 2) != 0) {
                val pa = attrs(v.attrs, prev)
                var check = false
                if (pa and ((1 shl 10) or (1 shl 11)) != 0) {
                    keepHead = true
                    check = true
                } else if (pa and (1 shl 12) != 0 && pa and (1 shl 9) == 0) {
                    check = true
                }
                if (check && a and ((1 shl 15) or (1 shl 17)) != 0) head = 2
                if (attrs(v.attrs, next) and ((1 shl 10) or (1 shl 11)) != 0) keepTail = true
            }
            val span = u16(duration - 1)
            head = u8(head - 1)
            if (head > 0x7f) head = 0
            while (true) {
                if (s8(head + tail) < s8(span)) {
                    middle = u8(span - head - tail)
                    break
                }
                head = u8(head - 1)
                if (head > 0x7f) {
                    head = u8(span); tail = 0; middle = 0
                    break
                }
                tail = u8(tail - 1)
                if (tail > 0x7f) {
                    head = u8(span); tail = 0; middle = 0
                    break
                }
                shrink = u8(shrink - 1)
                if (shrink == 0) {
                    head = u8(span); tail = 0; middle = 0
                    break
                }
            }
            at += FRAME
            for (k in 0 until head) {
                if (!markOne(f, bytes, at, keepHead)) return false
                at += FRAME
            }
            at += middle * FRAME
            for (k in 0 until tail) {
                if (!markOne(f, bytes, at, keepTail)) return false
                at += FRAME
            }
            ++i
        }
    }

    /** Fills [f] with [total] frames and a terminator; [mouths] is an offset into [f], or -1. */
    fun build(s: Phonemes, v: VoiceTables, alternate: Boolean, f: U8Array, mouths: Int, total: Int): Boolean {
        var at = 0
        var mouthAt = mouths
        val f1 = if (alternate) v.altF1 else v.f1
        val f2 = if (alternate) v.altF2 else v.f2
        val f3 = if (alternate) v.altF3 else v.f3
        var i = 0
        while (true) {
            val p = s.phonemes[i]
            if (p == 0xff) {
                f.fill(0xff, at, at + FRAME)
                break
            }
            val duration = s.flags[i] and DUR
            val a = attrs(v.attrs, p)
            val st = s.stress[i]
            var a1 = v.a1[p]
            var a2 = v.a2[p]
            var a3 = v.a3[p]
            if (st and 0x10 != 0) {
                if (a1 != 0) a1 = if (a1 + 2 > 0x1f) 0x1f else a1 + 2
                if (a2 != 0) a2 = u8(a2 + 2)
                if (a3 != 0) a3 = u8(a3 + 2)
            }
            var voicing = v.voicing[p]
            if (a and (1 shl 21) != 0 && a and (1 shl 13) != 0) voicing = u8(voicing or ((st and 7) shl 4))
            val src = if (i != 0 && (p == 1 || p == 2)) s.phonemes[i - 1] else p
            if (voicing != 0 && st and 0x10 == 0) voicing = (voicing and 0xf0) or ((voicing and 15) shr 1)
            for (k in 0 until duration) {
                if (mouths >= 0) f[mouthAt++] = v.mouth[p]
                f[at] = f1[src]
                f[at + 1] = f2[src]
                f[at + 2] = f3[src]
                f[at + 3] = a1
                f[at + 4] = a2
                f[at + 5] = a3
                f[at + 6] = voicing
                at += FRAME
            }
            ++i
        }
        at = 0
        while (f[at] != 0xff) {
            f[at + 7] = 0
            at += FRAME
        }
        f[7] = 0xa0
        blend(s, v, f)
        return markTransitions(s, v, f, total * FRAME)
    }

    // synth_interpolate.c

    private fun interpolateLine(f: U8Array, at: Int, col: Int, count: Int) {
        val from = f[at + col]
        val to = f[at + count * FRAME + col]
        val step = ((to - from) * 32) / count
        var acc = s16(from shl 5)
        for (k in 1 until count) {
            acc = s16(acc + step)
            f[at + k * FRAME + col] = acc shr 5
        }
    }

    private fun fillZero(f: U8Array, col: Int) {
        var at = 0
        while (true) {
            var span = 1
            while (f[at + span * FRAME + col] == 0) ++span
            if (f[at + span * FRAME + col] == END) return
            if (span == 1) {
                at += FRAME
            } else {
                interpolateLine(f, at, col, span)
                at += span * FRAME
            }
        }
    }

    private fun fillMarked(f: U8Array, col: Int) {
        var at = 0
        while (true) {
            var span = 1
            while (true) {
                val v = f[at + span * FRAME + col]
                if (v == END) return
                if (v != HOLE) break
                ++span
            }
            if (span == 1) {
                at += FRAME
            } else {
                interpolateLine(f, at, col, span)
                at += span * FRAME
            }
        }
    }

    private fun smooth7Plain(f: U8Array, col: Int) {
        var at = 0
        while (true) {
            var sum = 0
            for (k in 6 downTo 0) {
                val v = f[at + k * FRAME + col]
                if (v == END) return
                sum = u16(sum + v)
            }
            sum = u16(sum + f[at + 3 * FRAME + col])
            f[at + 3 * FRAME + col] = sum shr 3
            at += FRAME
        }
    }

    private fun smooth7Weighted(f: U8Array, col: Int) {
        var at = 0
        while (true) {
            var sum = 0
            for (k in 6 downTo 0) {
                val v = f[at + k * FRAME + col]
                if (v == END) return
                sum = u16(sum + (v shl 1))
            }
            sum = u16(sum - f[at + col] - f[at + 6 * FRAME + col])
            sum = u16(sum + (f[at + 3 * FRAME + col] shl 2))
            f[at + 3 * FRAME + col] = sum shr 4
            at += FRAME
        }
    }

    private fun intrinsic(s: Phonemes, v: VoiceTables, f: U8Array) {
        var at = 0
        var i = 0
        while (true) {
            val p = s.phonemes[i]
            val n = s.flags[i] and 0x3f
            if (p == END) return
            val count = if (n == 0) 0x10000 else n
            if (p == 0x42 || p == 0x45) {
                repeat(count) {
                    f[at + 7] = f[at + 7] + 10
                    at += FRAME
                }
            } else if (p == 0x2f) {
                repeat(count) {
                    f[at + 7] = 0xe6
                    at += FRAME
                }
            } else {
                val a = attrs(v.attrs, p)
                if (a and ((1 shl 11) or (1 shl 16) or (1 shl 12)) != 0) {
                    repeat(count) {
                        f[at + 7] = f[at + 7] - 6
                        at += FRAME
                    }
                } else if (a and 0x28001 != 0) {
                    repeat(count) {
                        f[at + 7] = f[at + 7] + u8(s8(f[at] - 0x2b) shr 2)
                        at += FRAME
                    }
                } else {
                    at += n * FRAME
                }
            }
            ++i
        }
    }

    private fun frication(s: Phonemes, v: VoiceTables, f: U8Array) {
        var at = 0
        var i = 0
        var first = true
        while (true) {
            val p = s.phonemes[i]
            if (p == END) return
            val n = s.flags[i] and 0x3f
            ++i
            if (p == 1 || p == 2) {
                repeat(if (n == 0) 0x10000 else n) {
                    f[at] = f[at - FRAME]
                    f[at + 1] = f[at - FRAME + 1]
                    f[at + 2] = f[at - FRAME + 2]
                    at += FRAME
                }
                first = false
                continue
            }
            val a = attrs(v.attrs, p)
            if (a and (1 shl 9) != 0 || a and 0x3000 == 0 || s8(n) <= 2) {
                at += n * FRAME
                first = false
                continue
            }
            if (!first && attrs(v.attrs, s.phonemes[i - 2]) and (1 shl 2) != 0) {
                for (b in 3..5) {
                    f[at - FRAME + b] = 0
                    f[at - 2 * FRAME + b] = HOLE
                }
            }
            val half = (f[at + 6] and 15) shr 1
            val quarter = u8((half + 1) shr 1)
            f[at + 6] = (f[at + 6] and 0xf0) or quarter
            f[at + FRAME + 6] = (f[at + FRAME + 6] and 0xf0) or half
            at += n * FRAME
            f[at - FRAME + 6] = (f[at - FRAME + 6] and 0xf0) or quarter
            f[at - 2 * FRAME + 6] = (f[at - 2 * FRAME + 6] and 0xf0) or half
            val next = s.phonemes[i]
            if (next != END && attrs(v.attrs, next) and (1 shl 2) != 0) {
                for (b in 3..5) {
                    f[at + b] = 0
                    f[at + FRAME + b] = HOLE
                    f[at + 2 * FRAME + b] = HOLE
                }
            }
            first = false
        }
    }

    private fun nasalise(s: Phonemes, v: VoiceTables, f: U8Array) {
        var at = 0
        val rows = arrayOf(v.f1, v.f2, v.f3, v.a1, v.a2, v.a3)
        var i = 0
        while (true) {
            val p = s.phonemes[i]
            val n = s.flags[i] and 0x3f
            if (p == END) return
            val a = attrs(v.attrs, p)
            if (a and (1 shl 16) != 0) {
                val col = when (p) {
                    0x2a -> 0x60
                    0x2b -> 0x61
                    0x2c -> 0x62
                    else -> 0x63
                }
                repeat(if (n == 0) 0x10000 else n) {
                    for (b in 0 until 6) f[at + b] = rows[b][col]
                    at += FRAME
                }
            } else if (a and 1 != 0 && attrs(v.attrs, s.phonemes[i + 1]) and (1 shl 16) != 0) {
                val half = n shr 1
                if (n < 3) {
                    at += n * FRAME
                    ++i
                    continue
                }
                at += half * FRAME
                f[at] = f[at] + 4
                at += FRAME
                var left = u8(n - half - 2)
                while (true) {
                    f[at] = f[at] + 9
                    f[at + 3] = f[at + 3] - (f[at + 3] shr 2)
                    at += FRAME
                    val was = left
                    left = u8(left - 1)
                    if (was == 0) break
                }
            } else {
                at += n * FRAME
            }
            ++i
        }
    }

    private fun smoothMouths(f: U8Array, m: Int, total: Int) {
        val count = u16(u16(total - 5) + 1)
        for (k in 0 until count) {
            var sum = 0
            for (j in 0 until 3) sum = u8(sum + (f[m + k + j] and 15))
            sum = u8(sum + 2 * (f[m + k + 3] and 15))
            for (j in 4 until 7) sum = u8(sum + (f[m + k + j] and 15))
            f[m + k + 3] = (f[m + k + 3] and 0xf0) or (sum shr 3)
        }
        for (k in 0 until count) {
            var sum = 0
            for (j in 0 until 3) sum = u8(sum + (f[m + k + j] shr 4))
            sum = u8(sum + 2 * (f[m + k + 3] shr 4))
            for (j in 4 until 7) sum = u8(sum + (f[m + k + j] shr 4))
            f[m + k + 3] = (f[m + k + 3] and 15) or ((sum shl 1) and 0xf0)
        }
    }

    /** SCFinishFrames: [mouths] is an offset into [f], or -1. */
    fun finish(s: Phonemes, v: VoiceTables, f: U8Array, mouths: Int, total: Int) {
        for (c in 0 until 3) fillZero(f, c)
        fillZero(f, 7)
        smooth7Plain(f, 1)
        smooth7Weighted(f, 2)
        intrinsic(s, v, f)
        smooth7Plain(f, 7)
        frication(s, v, f)
        for (c in 3 until 6) fillMarked(f, c)
        var at = 0
        while (f[at + 3] != END) {
            if (f[at + 3] != HOLE) {
                f[at + 3] = v.gain[f[at + 3]]
                f[at + 4] = v.gain[f[at + 4]]
                f[at + 5] = v.gain[f[at + 5]]
            }
            at += FRAME
        }
        nasalise(s, v, f)
        if (mouths >= 0) smoothMouths(f, mouths, total)
    }
}
