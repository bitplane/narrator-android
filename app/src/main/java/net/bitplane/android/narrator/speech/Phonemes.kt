package net.bitplane.android.narrator.speech

/** synth_internal.h's SCPhonemes: one sentence's phonemes, stress marks and flags/durations. */
class Phonemes {
    val phonemes = U8Array(ARRAY_SIZE)
    val stress = U8Array(ARRAY_SIZE)
    val flags = U8Array(ARRAY_SIZE)
    var count = 0
    var consumed = 0

    fun clear() {
        phonemes.fill(0)
        stress.fill(0)
        flags.fill(0)
        count = 0
        consumed = 0
    }

    companion object {
        const val MAX_PHONEMES = 0x200
        const val ARRAY_SIZE = MAX_PHONEMES + 2
        const val TERMINATOR = 0xff
    }
}

/** Port of speechcore's synth_front.c: parsing, onsets, rewrite rules, stress, durations. */
internal object Front {
    private const val ATTR_STRESSABLE = 1 shl 0
    private const val ATTR_CONSONANT = 1 shl 1
    private const val ATTR_VOICELESS_STOP = 1 shl 11
    private const val ATTR_TERMINAL = 1 shl 25
    private const val ATTR_PAUSE = 1 shl 26
    private const val ATTR_ILLEGAL = 1 shl 27
    private const val TERMINATOR = Phonemes.TERMINATOR
    private const val ARRAY_SIZE = Phonemes.ARRAY_SIZE
    private const val MAX_PHONEMES = Phonemes.MAX_PHONEMES

    fun attrOf(attrs: IntArray, p: Int): Int = if (p == TERMINATOR) 0 else attrs[p]

    private fun findWord(voice: VoiceTables, word: Int): Int {
        for (i in 0 until voice.count) if (voice.names[i] == word) return i
        return -1
    }

    /** Result and error offset of [parse]. */
    class Parsed(val result: Int, val errorOffset: Int)

    fun parse(s: Phonemes, voice: VoiceTables, input: ByteArray, from: Int, length: Int): Parsed {
        var at = 0
        var n = 4
        var dash = true

        fun byte(i: Int): Int = input[from + i].toInt() and 0xff
        fun bad(offset: Int) = Parsed(SC.ERR_BAD_PHONEME, offset)

        s.clear()
        s.phonemes[2] = 0x15
        if (length == 0) return Parsed(SC.OK, 0)

        while (true) {
            val c0 = if (at < length) byte(at) else 0
            val c1 = if (at + 1 < length) byte(at + 1) else 0

            if (c0 == 0 || c0 == '#'.code) break
            var word = (c0 shl 8) or c1
            var taken = 2
            var idx = findWord(voice, word)
            if (idx < 0) {
                word = word and 0xff00
                taken = 1
                idx = findWord(voice, word)
                if (idx < 0) return bad(at + 1)
            }
            if (word in 0x3000..0x3900) {
                at += taken
                if (word != 0x3000) {
                    if (attrOf(voice.attrs, s.phonemes[n - 1]) and ATTR_STRESSABLE == 0) {
                        at -= taken
                        return bad(at + 1)
                    }
                    s.stress[n - 1] = 0x30 or ((word shr 8) and 15)
                }
                if (at >= length) break
                s.stress[n] = 0
                s.flags[n] = 0
                continue
            }

            at += taken
            val a = attrOf(voice.attrs, idx)
            // These zero-duration internal allophones make the original 68k writer run 65,536
            // frames past its allocation. The C keeps the device's safe failure instead.
            if (idx == 23 || idx == 24 || idx == 45) return bad(at - taken + 1)
            if (a and ATTR_ILLEGAL != 0) return bad(at + 1)
            if (a and ATTR_PAUSE != 0) {
                if (attrOf(voice.attrs, s.phonemes[n - 1]) and ATTR_PAUSE != 0) {
                    if (n <= 4 || idx == 0) {
                        if (at >= length) break
                        s.stress[n] = 0
                        s.flags[n] = 0
                        continue
                    }
                    --n
                }
            } else if (idx == 5) {
                s.flags[n] = s.flags[n] or 0x20
                continue
            } else if (idx == 6) {
                s.flags[n - 1] = s.flags[n - 1] or 0x10
                continue
            }

            s.phonemes[n++] = idx
            if (idx == 1 || idx == 2) break
            if (n >= MAX_PHONEMES) return bad(at + 1)
            if (at >= length) break
            s.stress[n] = 0
            s.flags[n] = 0
        }

        if (s.phonemes[n - 1] == 0) {
            --n
        } else if (attrOf(voice.attrs, s.phonemes[n - 1]) and ATTR_TERMINAL != 0) {
            dash = false
        }
        if (dash && n > 3) {
            s.phonemes[n] = 4
            s.stress[n] = 0
            s.flags[n] = 0
            ++n
        }
        s.phonemes[n] = TERMINATOR
        s.stress[n] = TERMINATOR
        s.flags[n] = TERMINATOR
        s.count = ++n
        s.consumed = at
        if (n <= 4) s.count = 0
        return Parsed(SC.OK, 0)
    }

    fun markOnsets(s: Phonemes, attrs: IntArray) {
        for (i in 0 until ARRAY_SIZE) {
            val st = s.stress[i]
            if (st == 0) continue
            if (st == TERMINATOR) return
            if (i < 3) continue
            val one = attrOf(attrs, s.phonemes[i - 1])
            if (one and ATTR_CONSONANT == 0) continue
            s.stress[i - 1] = s.stress[i - 1] or 0x10
            if (one and 0x28000 != 0) {
                val two = attrOf(attrs, s.phonemes[i - 2])
                if (two and ATTR_VOICELESS_STOP != 0) {
                    s.stress[i - 2] = s.stress[i - 2] or 0x10
                    if (s.phonemes[i - 3] == 0x30) s.stress[i - 3] = s.stress[i - 3] or 0x10
                } else if (two and 0x5400 != 0) {
                    s.stress[i - 2] = s.stress[i - 2] or 0x10
                }
            } else if (one and 0x10c00 != 0 && s.phonemes[i - 2] == 0x30) {
                s.stress[i - 2] = s.stress[i - 2] or 0x10
            }
        }
    }

    /** TestGroup's `*at`, which runs on across the three groups of one rule. */
    private class Cursor(var at: Int)

    private fun testGroup(
        r: RewriteRule, t: Cursor, phoneme: Int, stress: Int, tests: IntArray, attrs: IntArray,
    ): Boolean {
        while (t.at < r.testCount) {
            val test = tests[r.testFirst + t.at++]
            var subject = if (test and 0x40 != 0) attrOf(attrs, phoneme) else stress
            if (test and 0x20 != 0) subject = subject.inv()
            if ((subject ushr (test and 0x1f)) and 1 != 0) return false
            if (test and 0x80 != 0) return true
        }
        return true
    }

    private fun ruleMatches(s: Phonemes, r: RewriteRule, i: Int, tests: IntArray, attrs: IntArray): Boolean {
        var li = i - 1
        var ri = i + 1
        val t = Cursor(0)
        if (r.match != 0xff && r.match != s.phonemes[i]) return false
        if (r.left != 0xff && r.left != s.phonemes[li]) return false
        if (r.right != 0xff && (s.phonemes[ri] == 0xff || r.right != s.phonemes[ri])) return false
        if (!testGroup(r, t, s.phonemes[i], s.stress[i], tests, attrs)) return false
        if (s.phonemes[li] == 0 && r.flags and 8 != 0) {
            // NOTE: at i == 1 the C's uint16_t index wraps to 0xffff and reads 64K past the
            // arrays. No rule in the free voice can get here; a voice whose rule could is
            // refused the match rather than given garbage.
            if (li == 0) return false
            --li
        }
        if (!testGroup(r, t, s.phonemes[li], s.stress[li], tests, attrs)) return false
        if (s.phonemes[ri] == 0 && r.flags and 4 != 0) ++ri
        val rp = if (s.phonemes[ri] == 0xff) 0 else s.phonemes[ri]
        return testGroup(r, t, rp, s.stress[ri], tests, attrs)
    }

    /** Inserts [p] after index [i] and returns its index, or -1 if the sentence is full. */
    private fun insertAfter(s: Phonemes, i: Int, p: Int): Int {
        if (s.count >= MAX_PHONEMES) return -1
        var k = s.count
        while (k > i + 1) {
            s.phonemes[k] = s.phonemes[k - 1]
            s.stress[k] = s.stress[k - 1]
            s.flags[k] = s.flags[k - 1]
            --k
        }
        ++s.count
        val at = i + 1
        s.phonemes[at] = p
        s.stress[at] = 0
        s.flags[at] = 0
        return at
    }

    fun rewrite(s: Phonemes, rules: List<RewriteRule>, tests: IntArray, attrs: IntArray): Int {
        var i = 1
        while (i <= MAX_PHONEMES) {
            if (s.phonemes[i] == TERMINATOR) return SC.OK
            for (rule in rules) {
                if (!ruleMatches(s, rule, i, tests, attrs)) continue
                if (rule.replace != 0xff) s.phonemes[i] = rule.replace
                if (rule.insertBefore != 0xff) {
                    i = insertAfter(s, i - 1, rule.insertBefore)
                    if (i < 0) return SC.ERR_BAD_PHONEME
                    ++i
                }
                if (rule.insertAfter != 0xff) {
                    i = insertAfter(s, i, rule.insertAfter)
                    if (i < 0) return SC.ERR_BAD_PHONEME
                }
                if (rule.flags and 2 == 0) break
            }
            ++i
        }
        return SC.OK
    }

    /** DBRA-style `count + 1` ORs of [bits] from `*at`, which it leaves past the run. */
    private class Span(var at: Int)

    private fun dbraOr(bytes: U8Array, at: Span, count: Int, bits: Int): Boolean {
        if (at.at >= ARRAY_SIZE || count + 1 > ARRAY_SIZE - at.at) return false
        var d = count
        while (true) {
            bytes[at.at] = bytes[at.at] or bits
            at.at++
            d = u16(d - 1)
            if (d == 0xffff) return true
        }
    }

    fun spreadStress(s: Phonemes, attrs: IntArray): Int {
        var at = 1
        val span = Span(2)
        var vowel = 0
        var desc = 0
        var last = 0
        while (true) {
            ++at
            if (at >= ARRAY_SIZE) return SC.ERR_BAD_PHONEME
            val p = s.phonemes[at]
            var boundary = p == 0
            if (!boundary) {
                if (p == TERMINATOR) return SC.OK
                last = attrOf(attrs, p)
                boundary = last and ATTR_TERMINAL != 0
            }
            if (!boundary) {
                if (last and ATTR_STRESSABLE == 0 || p == 0x18 || p == 0x17) continue
                if (vowel == 0) {
                    vowel = at
                    continue
                }
                var n = u16((((at - vowel) - 1) shr 1) + vowel - span.at)
                desc = u8(((s.stress[vowel] and 0x10) shl 1) or 0x40)
                if (span.at >= ARRAY_SIZE) return SC.ERR_BAD_PHONEME
                val first = s.phonemes[span.at]
                if (first == 0x18 || first == 0x17) {
                    s.stress[span.at] = s.stress[span.at] or desc
                    span.at++
                    n = u16(n - 1)
                }
                if (span.at >= ARRAY_SIZE) return SC.ERR_BAD_PHONEME
                s.stress[span.at] = s.stress[span.at] or 0x80
                if (!dbraOr(s.stress, span, n, desc)) return SC.ERR_BAD_PHONEME
                vowel = at
                continue
            }
            if (span.at >= ARRAY_SIZE) return SC.ERR_BAD_PHONEME
            if (s.phonemes[span.at] == 0x18 || s.phonemes[span.at] == 0x17) span.at++
            if (span.at >= ARRAY_SIZE) return SC.ERR_BAD_PHONEME
            s.stress[span.at] = s.stress[span.at] or 0x80
            if (vowel != 0) {
                val n = u16(at - span.at - 1)
                s.flags[vowel] = s.flags[vowel] or 0x80
                desc = u8((desc and 0x20.inv()) or ((s.stress[vowel] and 0x10) shl 1))
                if (!dbraOr(s.stress, span, n, desc)) return SC.ERR_BAD_PHONEME
                if (last and ATTR_TERMINAL != 0) {
                    span.at = vowel
                    if (!dbraOr(s.flags, span, u16(at - vowel - 1), 0x40)) return SC.ERR_BAD_PHONEME
                }
            }
            span.at = u16(at + 1)
            vowel = 0
            desc = 0
        }
    }

    private fun scaleBy(scale: Int, factor: Int): Int = u16((scale * factor + 0x10) shr 5)

    private fun storeDuration(s: Phonemes, i: Int, oldFlags: Int, duration: Int) {
        s.flags[i] = (oldFlags and 0xc0) or duration
    }

    fun assignDurations(s: Phonemes, voice: VoiceTables) {
        var i = 2
        val attrs = voice.attrs
        while (i + 2 < ARRAY_SIZE) {
            val st = s.stress[i]
            val fl = s.flags[i]
            val p = s.phonemes[i]
            var scale = 0x20
            if (p == TERMINATOR) return
            val a = attrOf(attrs, p)
            if (a and (1 shl 20) != 0) {
                ++i
                continue
            }
            if (a and ATTR_TERMINAL != 0) {
                storeDuration(s, i++, fl, 0x18)
                continue
            }
            if (fl and 0x40 != 0) scale = scaleBy(scale, 0x2d)
            if (a and 0x18000 != 0 && s.phonemes[i + 1] <= 8) scale = scaleBy(scale, 0x2d)

            if (a and 1 != 0) {
                if (fl and 0x80 == 0) scale = scaleBy(scale, 0x1b)
                if (st and 0x40 != 0) scale = scaleBy(scale, 0x1a)
                if (st and 0x10 == 0) scale = scaleBy(scale, 0x16)
                val rattr = attrOf(attrs, s.phonemes[i + 1])
                if (rattr and ((1 shl 20) or ATTR_TERMINAL) != 0) {
                    if (st and 0x10 != 0) scale = scaleBy(scale, 0x26)
                } else if (rattr and (1 shl 12) != 0) {
                    if (rattr and (1 shl 9) != 0) scale = scaleBy(scale, 0x26)
                } else if (rattr and (1 shl 10) != 0) {
                    scale = scaleBy(scale, 0x26)
                } else if (rattr and (1 shl 16) != 0) {
                    if (s.stress[i + 1] and 0x10 == 0) scale = scaleBy(scale, 0x1b)
                } else if (rattr and (1 shl 11) != 0) {
                    scale = scaleBy(scale, 0x16)
                } else if (st and 0x10 == 0 && a and 0x28000 != 0 && rattr and 1 != 0) {
                    scale = scaleBy(scale, 3)
                }
            } else if (a and ATTR_CONSONANT != 0) {
                if (s.phonemes[i - 1] <= 8) scale = scaleBy(scale, 0x1b)
                if (st and 0x10 == 0 && a and 0x28000 != 0 && attrOf(attrs, s.phonemes[i + 1]) and 1 != 0) {
                    scale = scaleBy(scale, 3)
                }
            }

            val left = attrOf(attrs, if (s.phonemes[i - 1] != 0) s.phonemes[i - 1] else s.phonemes[i - 2])
            val right = attrOf(attrs, if (s.phonemes[i + 1] != 0) s.phonemes[i + 1] else s.phonemes[i + 2])
            if (a and 1 != 0) {
                if (right and 1 != 0) scale = scaleBy(scale, 0x26)
                if (left and 1 != 0) scale = scaleBy(scale, 0x16)
            } else if (left and ATTR_CONSONANT != 0) {
                scale = scaleBy(scale, if (right and ATTR_CONSONANT != 0) 0x10 else 0x16)
            } else if (right and ATTR_CONSONANT != 0) {
                scale = scaleBy(scale, 0x16)
            }

            val hi = voice.stressed[p]
            var lo = voice.unstressed[p]
            if (st and 0x10 == 0 && a and 0x28000 == 0) lo = lo shr 1
            var d = u8(hi - lo)
            d = u8(((d * scale) and 0xffff) shr 5)
            d = u8(d + lo)
            if (a and 1 != 0 && st and 0x10 != 0 &&
                attrOf(attrs, s.phonemes[i - 1]) and ATTR_VOICELESS_STOP != 0
            ) {
                d = u8(d + 3)
            }
            // Signed, as the C compares it: 0x80 and up pass through unclamped.
            if (s8(d) > 0x3f) d = 0x3f
            storeDuration(s, i++, fl, d)
        }
    }
}
