package net.bitplane.android.narrator.speech

/**
 * synth_internal.h's SCProsody. The C's `uint8_t arr[8][0x80]` is one flat array here: its row
 * pointers are offset by arrAt and indexed past the row's end, which in C reads on into the next.
 */
class Prosody {
    val arr = U8Array(8 * ROW)
    var atPhoneme = 0
    var atStress = 0
    var atFlag = 0
    var arrAt = 0
    var pass = 0
    var stresses = 0
    var syllables = 0
    var first = 0
    var boundaries = 0
    var last = 0
    var total = 0

    fun clear() {
        arr.fill(0)
        atPhoneme = 0; atStress = 0; atFlag = 0; arrAt = 0; pass = 0; stresses = 0
        syllables = 0; first = 0; boundaries = 0; last = 0; total = 0
    }

    /** Where row [k] starts for the current phrase: `q->arr[k] + q->arr_at`. */
    fun row(k: Int): Int = k * ROW + arrAt

    companion object {
        const val ROW = 0x80
    }
}

/** Port of speechcore's synth_prosody.c: phrase scanning and the pitch contour targets. */
internal object ProsodyBuilder {
    private const val PA_DESCR = 4
    private const val SY_PRIMARY = 0x20
    private const val SY_LAST = 0x40
    private const val SY_PAUSE = 0x80
    private const val ARRAY_SIZE = Phonemes.ARRAY_SIZE

    private fun attrs(attrs: IntArray, p: Int): Int = if (p == 0xff) 0 else attrs[p]

    private fun scanPhrase(s: Phonemes, attrs: IntArray, q: Prosody): Int {
        val arr = q.arr
        val a4 = q.row(PA_DESCR)
        var p = q.atPhoneme
        var st = q.atStress
        var f = q.atFlag
        var n = 0
        var first = -1
        q.stresses = 0
        while (true) {
            var extra = 0
            if (p >= ARRAY_SIZE || st >= ARRAY_SIZE || f >= ARRAY_SIZE) return -1
            val phoneme = s.phonemes[p++]
            var mark = s.stress[st++]
            ++f
            if (phoneme == 0xff) {
                if (n == 0) return 0
                arr[a4 + n - 1] = arr[a4 + n - 1] or SY_LAST
                if (q.stresses == 0) first = n
                q.first = u16(first)
                q.syllables = n
                return n
            }
            val a = attrs(attrs, phoneme)
            if (a and (1 shl 26) != 0) {
                if (n == 0) return -1
                q.boundaries = u16(q.boundaries + 1)
                arr[a4 + n - 1] = arr[a4 + n - 1] or SY_PAUSE
                if (a and (1 shl 19) != 0) {
                    arr[a4 + n - 1] = arr[a4 + n - 1] or SY_LAST
                    if (q.stresses == 0) first = n
                    q.first = u16(first)
                    q.syllables = n
                    return n
                }
                continue
            }
            if (mark and 0x80 == 0) continue
            var level = mark
            if (mark and 0x20 != 0) {
                level = mark and 15
                while (level == 0) {
                    if (p >= ARRAY_SIZE || st >= ARRAY_SIZE || f >= ARRAY_SIZE) return -1
                    ++f
                    ++p
                    mark = s.stress[st++]
                    level = mark and 15
                }
                level = ((level * 0xc7) and 0xffff) shr 7
                if (s.stress[st - 1] and 0x40 != 0) level += 2
                if (s8(level) > 4) {
                    q.stresses = u16(q.stresses + 1)
                    q.last = n
                    extra = SY_PRIMARY
                    if (first < 0) first = n
                }
            }
            if (q.arrAt + n >= 0x80) return -1
            arr[a4 + n++] = (level and 15) or extra
            q.total = u16(q.total + 1)
            if (q.total == 0x80) return -1
        }
    }

    private fun markBoundaries(s: Phonemes, attrs: IntArray, q: Prosody): Int {
        val arr = q.arr
        val a3 = q.row(3)
        val a4 = q.row(4)
        var p = q.atPhoneme
        var st = q.atStress
        var f = q.atFlag
        var n = 0
        while (true) {
            if (p >= ARRAY_SIZE || st >= ARRAY_SIZE || f >= ARRAY_SIZE) return -1
            val phoneme = s.phonemes[p++]
            val mark = s.stress[st++]
            val flag = s.flags[f++]
            if (phoneme == 0xff) {
                --p
                --st
                --f
                break
            }
            if (phoneme == 4) {
                if (n == 0) return -1
                arr[a3 + n - 1] = arr[a3 + n - 1] or 0x90
            } else if (attrs(attrs, phoneme) and (1 shl 19) != 0) {
                break
            }
            if (mark and 0x80 != 0) {
                if (q.arrAt + n >= 0x80) return -1
                ++n
            }
            if (flag and 0x20 != 0) {
                if (n == 0) return -1
                arr[a3 + n - 1] = 2
                continue
            }
            if (flag and 0x10 != 0) {
                if (n == 0) return -1
                // The low nibble, sign-extended.
                val v = s8((arr[a3 + n - 1] and 15) shl 4) shr 4
                if (v == 0 || v <= -2) arr[a3 + n - 1] = arr[a3 + n - 1] or 0x0e
            }
        }
        q.atPhoneme = p
        q.atStress = st
        q.atFlag = f

        var carry = 0
        for (i in n - 1 downTo 0) {
            var at = i
            val step: Int
            arr[a4 + i] = arr[a4 + i] or carry
            if (arr[a3 + i] == 2) {
                step = 1
                carry = 0
            } else if (arr[a3 + i] == 0x0e) {
                step = -1
                carry = 0x10
                arr[a4 + i] = arr[a4 + i] or carry
            } else {
                continue
            }
            while (true) {
                if (arr[a4 + at] and SY_PRIMARY != 0) {
                    arr[a3 + at] = arr[a3 + i]
                    if (at != i) arr[a3 + i] = 0
                    break
                }
                at += step
                if (at < 0 || at >= n) {
                    arr[a3 + i] = 0
                    break
                }
            }
        }
        return n
    }

    private fun nextPhrase(s: Phonemes, attrs: IntArray, q: Prosody): Int {
        q.pass = u16(q.pass + 1)
        val found = scanPhrase(s, attrs, q)
        if (found <= 0) return found
        val marked = markBoundaries(s, attrs, q)
        if (marked <= 0 || q.arrAt + marked > 0x80) return -1
        val n = marked
        val arr = q.arr
        val a3 = q.row(3)
        val a4 = q.row(4)
        val a5 = q.row(5)
        for (i in n downTo 1) arr[a5 + i - 1] = arr[a5 + i - 1] or 1
        if (q.atPhoneme == 0 || q.atPhoneme > ARRAY_SIZE) return -1
        val ended = s.phonemes[q.atPhoneme - 1]
        var code = 0
        if (ended == 1) code = 4
        if (ended == 2) code = 8
        for (i in n downTo 1) {
            arr[a5 + i - 1] = arr[a5 + i - 1] or code
            if (arr[a4 + i - 1] and SY_PAUSE != 0) break
        }
        if (ended != 1 && ended != 2) {
            arr[a3 + n - 1] = arr[a3 + n - 1] or (if (arr[a5 + n - 1] == 8) 0x30 else 0xb0)
            if (q.stresses != 0) {
                var i = n - 1
                while (i > 0 && arr[a4 + i] and SY_PRIMARY == 0) --i
                arr[a3 + i] = (arr[a3 + i] and 0xf0) or 4
            }
        }
        return 1
    }

    /** `(int16_t)a * (int16_t)b` */
    private fun msw(a: Int, b: Int): Int = s16(a) * s16(b)

    private fun round7(v: Int): Int = s16(s16(s16(v) + (if (v < 0) -0x40 else 0x40)) shr 7)

    private fun phrasePitch(q: Prosody): Int {
        val a1 = q.row(1)
        val spread = u16((q.boundaries + 4) / 3)
        var rise = u16(u16(6 - q.pass) shl 1)
        if (rise and 0x8000 != 0) rise = 0
        var peak = u16(((rise * spread) and 0xffff) + 0x7b - (q.pass shl 3))
        if (s16(peak) <= 0x7d) peak = 0x7d
        if (s16(peak) >= 0xa5) peak = 0xa5
        q.arr[a1 + q.first] = peak
        return peak
    }

    private fun syllablePitch(q: Prosody, pitch: Int) {
        val arr = q.arr
        val a1 = q.row(1)
        val a4 = q.row(4)
        val a5 = q.row(5)
        val floor = if (arr[a5 + q.syllables - 1] and 12 == 8) 0x73 else 0x6e
        val drop = u16(u8(pitch - floor) / q.stresses)
        var big = drop
        var small = drop
        if (s16(q.stresses) >= 4) {
            val extra = u16(((drop * 0x13) and 0xffff) shr 7)
            big = u16(drop + extra)
            small = u16(drop - (((extra shl 1) and 0xffff) / (q.stresses - 3)))
        }
        var step = u8(big)
        var level = arr[a1 + q.first]
        var i = q.first + 1
        while (true) {
            if (arr[a4 + i] and SY_PRIMARY != 0) {
                if (i == q.last) step = u8(big)
                level = u8(level - step)
                arr[a1 + i] = level
                step = u8(small)
            }
            i = u16(i + 1)
            if (s16(q.syllables) <= s16(i)) break
        }
        // The neighbour pass is observably inert in 33.2: markVoiced makes the low two VOICING
        // bits exactly one for every syllable.
        i = q.last
        while (true) {
            if (arr[a4 + i] and SY_PRIMARY != 0) {
                val weight = s16((arr[a4 + i] and 15) - 8)
                val above = ((((arr[a1 + i] - 0x6e) and 0xffff) * 0x0d) and 0xffff) shr 7
                arr[a1 + i] = arr[a1 + i] + weight * s16(above)
            }
            if (i == 0) break
            --i
        }
    }

    private fun syllableRange(q: Prosody) {
        val arr = q.arr
        val a1 = q.row(1)
        val a3 = q.row(3)
        val a4 = q.row(4)
        val a6 = q.row(6)
        val a7 = q.row(7)
        var i = q.last
        while (true) {
            if (arr[a4 + i] and SY_PRIMARY != 0) {
                val above = s16(arr[a1 + i] - 0x6e)
                val nib = arr[a3 + i] and 15
                val cad = s16(nib or (if (nib and 8 != 0) 0xfff0 else 0))
                var climb = msw(cad, 0x1a) + 0x80
                climb = msw(climb, above) shr 7
                arr[a6 + i] = msw(climb, 0x33) shr 7
                val d = u8(-(msw(msw(cad - 1, above), 0x1a) shr 7))
                arr[a7 + i] = if (d and 0x80 != 0) 0 else d
            }
            if (i == 0) break
            --i
        }
        arr[a6 + q.first] = arr[a1 + q.first] - 0x6e
    }

    private fun linkSyllables(q: Prosody) {
        val arr = q.arr
        val a1 = q.row(1)
        val a3 = q.row(3)
        val a4 = q.row(4)
        val a5 = q.row(5)
        val a6 = q.row(6)
        val a7 = q.row(7)
        var next = q.last
        for (i in q.last - 1 downTo 0) {
            if (arr[a4 + i] and SY_PRIMARY == 0) continue
            val gap = s16(next - i - 2)
            if (gap < 0) {
                arr[a6 + i] = arr[a6 + i] + round7(msw(s8(arr[a6 + i]), -0x33))
                arr[a6 + next] = arr[a6 + next] + round7(msw(s8(arr[a6 + next]), -0x33))
                arr[a1 + i] = arr[a1 + i] + round7(msw(arr[a1 + i] - 0x6e, -0x1a))
                arr[a1 + next] = arr[a1 + next] + round7(msw(arr[a1 + next] - 0x6e, 0x1a))
                val d = u8(arr[a1 + i] - arr[a7 + i] - arr[a1 + next] + arr[a6 + next])
                if (s8(d) < 0) {
                    arr[a6 + next] = arr[a6 + next] - d
                } else {
                    arr[a7 + i] = arr[a7 + i] + d
                }
            } else if (gap > 0) {
                val widen = if (gap == 1) 0x13 else if (gap == 2) 0x20 else 0x26
                arr[a6 + i] = arr[a6 + i] + round7(msw(s8(arr[a6 + i]), widen))
                arr[a6 + next] = arr[a6 + next] + round7(msw(s8(arr[a6 + next]), widen))
                arr[a1 + next] = arr[a1 + next] + round7(msw(arr[a1 + next] - 0x6e, if (gap == 1) -0x13 else -0x20))
                arr[a1 + i] = arr[a1 + i] + round7(msw(arr[a1 + i] - 0x6e, if (gap == 1) 0x0d else 0x13))
                val a3n = arr[a3 + next]
                if (!(arr[a4 + next] and 0x10 != 0 && (a3n and 15 == 0 || a3n and 8 != 0)) && gap >= 2) {
                    arr[a6 + next] = arr[a1 + next] - 0x69
                }
            }
            next = i
        }
        for (i in q.last downTo 0) {
            val d = arr[a4 + i]
            if (d and SY_PRIMARY != 0 && d and SY_PAUSE != 0) {
                val punct = arr[a5 + i] and 12
                if (punct == 8) {
                    var d1 = round7(msw(s8(arr[a7 + i]), 0x66))
                    var d7 = arr[a1 + i]
                    arr[a6 + i] = arr[a6 + i] + d1
                    for (k in i - 1 downTo 0) {
                        d1 = s16((d1 and 0xff00) or arr[a1 + k])
                        if (s16(d7) <= s16(d1)) d7 = s16((d7 and 0xff00) or (d1 and 255))
                    }
                    arr[a7 + i] = arr[a1 + i] - (((u16(d7) * 0x9a) and 0xffff) shr 7)
                } else if (punct == 4) {
                    arr[a7 + i] = arr[a1 + i] - 0x4b
                }
            }
        }
    }

    private fun boundaryFall(q: Prosody) {
        val arr = q.arr
        val a3 = q.row(3)
        val a7 = q.row(7)
        for (i in q.syllables - 1 downTo 0) {
            val m = arr[a3 + i] and 0xf0
            if (m != 0) {
                arr[a7 + i] = arr[a7 + i] + round7(msw(s8(arr[a7 + i]), if (m and 0x80 != 0) 0x26 else -0x66))
            }
        }
    }

    private val glideFactors = intArrayOf(0x3a, 0x64, 0x49, 0x4d, 0x56, 0x80)

    private fun glide(arr: U8Array, a0: Int, a1: Int, a2: Int, from: Int, stepFrom: Int, j0: Int, j1: Int): Int {
        var at = from
        var step = stepFrom
        for (j in j0 until j1) {
            arr[a0 + at + 1] = arr[a2 + at]
            step = u16(((step * glideFactors[j]) and 0xffff) shr 7)
            at = u16(at + 1)
            arr[a2 + at] = arr[a0 + at] - step
            arr[a1 + at] = arr[a2 + at] + 5
        }
        return at
    }

    private fun fillContours(q: Prosody) {
        val arr = q.arr
        val a0 = q.row(0)
        val a1 = q.row(1)
        val a2 = q.row(2)
        val a4 = q.row(4)
        val a5 = q.row(5)
        val a6 = q.row(6)
        val a7 = q.row(7)
        var scan = q.first
        var remaining = q.stresses
        for (i in q.last downTo 0) {
            if (arr[a4 + i] and SY_PRIMARY != 0) {
                arr[a0 + i] = arr[a1 + i] - arr[a6 + i]
                arr[a2 + i] = arr[a1 + i] - arr[a7 + i]
            }
        }
        while (true) {
            var at = scan
            var step: Int
            remaining = u16(remaining - 1)
            if (s16(remaining) <= 0) break
            do {
                scan = u16(scan + 1)
            } while (arr[a4 + scan] and SY_PRIMARY == 0)
            val between = s16(scan - at - 1)
            if (between == 0) continue
            step = u8(arr[a2 + at] - arr[a0 + scan])
            if (s8(step) < 0) {
                val half = u8(-step) shr 1
                arr[a0 + scan] = arr[a0 + scan] - half
                arr[a6 + scan] = arr[a6 + scan] + half
                arr[a2 + at] = arr[a2 + at] + half
                arr[a7 + at] = arr[a7 + at] - half
                step = 0
            }
            if (between >= 3) step = u8(arr[a2 + at] - 0x69)
            at = when (between) {
                1 -> glide(arr, a0, a1, a2, at, step, 5, 6)
                2 -> glide(arr, a0, a1, a2, at, step, 3, 5)
                else -> glide(arr, a0, a1, a2, at, step, 0, 3)
            }
            for (i in 0 until between - 3) {
                val held = arr[a2 + at]
                at = u16(at + 1)
                arr[a0 + at] = held
                arr[a2 + at] = held
                arr[a1 + at] = held + ((arr[a4 + at] and 15) shl 1)
            }
        }
        for (i in q.first - 1 downTo 0) {
            arr[a1 + i] = 0x6e + ((arr[a4 + i] and 15) shl 1)
            arr[a0 + i] = 0x6e
            arr[a2 + i] = 0x6e
        }

        val last = u16(q.syllables - 1)
        var at = 0
        if (arr[a4 + last] and SY_PRIMARY != 0) return
        val punct = arr[a5 + last] and 12
        for (i in last - 1 downTo 0) {
            if (arr[a4 + i] and SY_PRIMARY != 0) {
                at = i
                break
            }
        }
        val count = u16(last - at)
        if (count != 0) {
            var step = u16(arr[a2 + at] - 0x6e)
            if (punct == 4) step = u16(step + 35)
            step /= count
            for (i in 0 until count) {
                arr[a0 + at + 1] = arr[a2 + at]
                at = u16(at + 1)
                arr[a2 + at] = arr[a0 + at] - step
                arr[a1 + at] = arr[a2 + at] + 5
            }
        }
        if (punct == 8) {
            var high = 0
            for (i in q.syllables - 1 downTo 0) if (s16(high) <= arr[a1 + i]) high = arr[a1 + i]
            high = u16(((high * 0x9a) and 0xffff) shr 7)
            arr[a2 + last] = high
            arr[a1 + last] = high + 5
            arr[a7 + last] = 0
            if (q.syllables > 1) arr[a0 + last] = arr[a2 + last - 1]
            return
        }
        arr[a2 + at] = if (punct == 4) 0x4b else 0x6e
    }

    private fun coarticulate(s: Phonemes, attrs: IntArray, q: Prosody): Boolean {
        val arr = q.arr
        val a0 = q.row(0)
        val a1 = q.row(1)
        val a2 = q.row(2)
        val a4 = q.row(4)
        val a6 = q.row(6)
        val a7 = q.row(7)
        var p = q.atPhoneme - 1
        var st = q.atStress - 1
        for (i in q.syllables - 1 downTo 0) {
            var by: Int
            do {
                if (p <= 0 || st <= 0) return false
                --p
                --st
            } while (s.stress[st] and 0x80 == 0)
            if (arr[a4 + i] and SY_PRIMARY == 0) continue
            val onset = attrs(attrs, s.phonemes[p])
            if (onset and 2 != 0) {
                by = 0x1a
                if (onset and (1 shl 9) == 0) {
                    val lift = round7(msw(arr[a1 + i] - 0x6e, 0x1a))
                    arr[a1 + i] = arr[a1 + i] + lift
                    arr[a7 + i] = arr[a7 + i] + lift
                    arr[a6 + i] = arr[a6 + i] + lift
                    by = 0x66
                }
                val d = round7(msw(s8(arr[a6 + i]), by))
                arr[a0 + i] = arr[a0 + i] + d
                arr[a6 + i] = arr[a6 + i] - d
            }
            if (arr[a4 + i] and SY_PAUSE != 0 || (i + 1 < q.syllables && arr[a4 + i + 1] and SY_PRIMARY != 0)) {
                if (i == q.syllables - 1) continue
                by = 0x40
            } else {
                var k = 0
                while (st + k < ARRAY_SIZE && s.stress[st + k] and 15 == 0) ++k
                if (st + k >= ARRAY_SIZE) return false
                ++k
                while (true) {
                    if (p + k >= ARRAY_SIZE) return false
                    val next = s.phonemes[p + k]
                    val a = attrs(attrs, next)
                    if (next == 0x2f || a and 1 != 0) {
                        by = 0x1a
                        break
                    }
                    if (a and (1 shl 9) == 0) {
                        by = 0x56
                        break
                    }
                    ++k
                }
            }
            val d = round7(msw(s8(arr[a7 + i]), by))
            arr[a2 + i] = arr[a2 + i] + d
            arr[a7 + i] = arr[a7 + i] - d
        }
        return true
    }

    private fun pitchBody(s: Phonemes, attrs: IntArray, q: Prosody, mode: Int): Boolean {
        if (mode == 0) {
            if (q.stresses != 0) {
                syllablePitch(q, phrasePitch(q))
                syllableRange(q)
                linkSyllables(q)
            }
            boundaryFall(q)
            fillContours(q)
            if (!coarticulate(s, attrs, q)) return false
        }
        q.arrAt = u16(q.arrAt + q.syllables)
        return true
    }

    fun build(s: Phonemes, attrs: IntArray, q: Prosody, mode: Int): Int {
        q.clear()
        q.atPhoneme = 2
        q.atStress = 2
        q.atFlag = 2
        var rc: Int
        while (true) {
            rc = nextPhrase(s, attrs, q)
            if (rc <= 0) break
            if (!pitchBody(s, attrs, q, mode)) return SC.ERR_BAD_PHONEME
        }
        return if (rc < 0) SC.ERR_BAD_PHONEME else SC.OK
    }
}
