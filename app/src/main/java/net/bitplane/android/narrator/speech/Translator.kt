package net.bitplane.android.narrator.speech

/**
 * Port of speechcore's translate.c: translator.library's Translate(), English bytes to phonemes.
 *
 * [translate] keeps the classic contract, output buffer size and all: the result is 0 on success
 * or minus the number of input bytes left untranslated, and the output is NUL-terminated.
 */
class Translator(private val tables: TranslatorTables) {
    private companion object {
        const val C_PUNCT = 1 shl 0
        const val C_DIGIT = 1 shl 1
        const val C_AFFECTS_U = 1 shl 2
        const val C_VOICED = 1 shl 3
        const val C_SIBILANT = 1 shl 4
        const val C_CONSONANT = 1 shl 5
        const val C_VOWEL = 1 shl 6
        const val C_LETTER = 1 shl 7
        const val C_FRONT = 1 shl 8
        const val C_WILDCARD = 1 shl 10

        const val SPACE = 0x20
        const val HASH = 0x23
        const val MAX_WORD = 100
        const val WORD_BUFFER = 108
        const val FILL_WORD_TOO_LONG = 1
    }

    /** Translates [input] into [output], which must be at least one byte. */
    fun translate(input: ByteArray, output: ByteArray): Long {
        if (output.isEmpty()) return -input.size.toLong()
        return State(input, output).run()
    }

    /** Convenience: the phonemes for [input] or null if it wouldn't fit in [maximum] bytes. */
    fun translate(input: ByteArray, maximum: Int = input.size * 8 + 32): ByteArray? {
        val output = ByteArray(maximum)
        if (translate(input, output) != 0L) return null
        return output.copyOf(output.indexOf(0))
    }

    private fun classOf(c: Int): Int = if (c < 128) tables.classes[c] else 0

    private fun normalise(c: Int): Int = when {
        c >= 0x80 || c < 0x20 || c == 0x7f || c == ']'.code -> SPACE
        c >= 'a'.code && c <= 'z'.code -> c - ('a'.code - 'A'.code)
        else -> c
    }

    private inner class State(private val input: ByteArray, outputBytes: ByteArray) {
        private val output = U8Array(outputBytes)
        private val outputSize = outputBytes.size
        private var inputAt = 0
        private var remaining = input.size.toLong()
        private var outputAt = 0
        private var wordStart = 0
        private var stressPending = false
        private var overflowed = false
        private val word = U8Array(WORD_BUFFER).also { it.fill(SPACE) }
        private var position = 0
        private var written = 0

        private fun emit(c: Int) {
            if (outputAt >= outputSize - 1) {
                overflowed = true
                return
            }
            output[outputAt++] = c
        }

        private fun stressPass() {
            if (!stressPending || outputAt - wordStart < 3) {
                wordStart = outputAt
                return
            }
            for (i in wordStart until outputAt) {
                if (classOf(output[i]) and C_DIGIT != 0) {
                    wordStart = outputAt
                    return
                }
            }
            var i = wordStart
            outer@ while (i + 1 < outputAt) {
                for (vowel in tables.vowels) {
                    if (output[i] == (vowel[0].toInt() and 0xff) && output[i + 1] == (vowel[1].toInt() and 0xff)) {
                        val tail = outputAt - i - 2
                        if (outputAt + 1 >= outputSize) {
                            overflowed = true
                            break@outer
                        }
                        System.arraycopy(output.bytes, i + 2, output.bytes, i + 3, tail)
                        output[i + 2] = '4'.code
                        ++outputAt
                        break@outer
                    }
                }
                ++i
            }
            wordStart = outputAt
        }

        private fun fillWord(): Int {
            var at = 0
            var d0: Int
            var d1 = 0

            if (remaining <= 0) {
                emit(HASH)
                written = 0
                return 0
            }
            word[at] = word[if (written < WORD_BUFFER) written else 0]
            ++at
            word[at++] = SPACE
            written = 0

            while (true) {
                d0 = d1
                d1 = if (inputAt < input.size) input[inputAt++].toInt() and 0xff else 0
                if (d1 == 0) remaining = 1
                d1 = normalise(d1)
                ++written
                if (written > MAX_WORD || at >= WORD_BUFFER - 2) return FILL_WORD_TOO_LONG
                word[at++] = d1

                if (d0 == SPACE) {
                    if (inputAt != 0) --inputAt
                    --written
                    return 0
                }
                --remaining
                if (remaining == 0L) {
                    word[at++] = SPACE
                    word[at++] = SPACE
                    return 0
                }
                if (d1 == HASH && d0 == HASH) {
                    if (written == 2) {
                        emit(HASH)
                        written = 0
                        return 0
                    }
                    if (inputAt != 0) --inputAt
                    word[at - 2] = SPACE
                    --written
                    if (inputAt != 0) --inputAt
                    --written
                    return 0
                }
            }
        }

        /** direction < 0 reads rightwards, > 0 leftwards, as narrator's own scanner does. */
        private fun step(direction: Int): Int {
            if (direction < 0) {
                if (position >= WORD_BUFFER) return SPACE
                return word[position++]
            }
            if (position <= 0) return SPACE
            return word[--position]
        }

        private fun stepClass(direction: Int): Int = classOf(step(direction))

        private fun endsWord(direction: Int): Boolean = stepClass(direction) and C_LETTER == 0

        private fun wildcard(wc: Int, direction: Int): Boolean {
            when (wc) {
                '#'.code -> return stepClass(direction) and C_VOWEL != 0
                '*'.code -> {
                    if (stepClass(direction) and C_CONSONANT == 0) return false
                    // Faithful: '*' does not step back after the consonant run.
                    while (stepClass(direction) and C_CONSONANT != 0) { }
                    return true
                }
                '.'.code -> {
                    val c = stepClass(direction)
                    return c and C_VOICED != 0 && c and C_CONSONANT != 0
                }
                '$'.code -> {
                    if (stepClass(direction) and C_CONSONANT == 0) return false
                    val ch = step(direction)
                    return ch == 'I'.code || ch == 'E'.code
                }
                '%'.code -> {
                    var ch = step(direction)
                    if (ch == 'E'.code) {
                        ch = step(direction)
                        if (classOf(ch) and C_LETTER == 0) return true
                        if (ch == 'S'.code || ch == 'D'.code) return endsWord(direction)
                        if (ch == 'R'.code) return endsWord(direction)
                        if (ch == 'L'.code) return step(direction) == 'Y'.code && endsWord(direction)
                        return false
                    }
                    if (step(direction) != 'N'.code) return false
                    if (step(direction) != 'G'.code) return false
                    return endsWord(direction)
                }
                '&'.code -> return stepClass(direction) and C_SIBILANT != 0
                '@'.code -> return stepClass(direction) and C_AFFECTS_U != 0
                '^'.code -> return stepClass(direction) and C_CONSONANT != 0
                '+'.code -> return stepClass(direction) and C_FRONT != 0
                ':'.code -> {
                    while (stepClass(direction) and C_CONSONANT != 0) { }
                    position += direction
                    return true
                }
                '?'.code -> return stepClass(direction) and C_DIGIT != 0
                '_'.code -> {
                    while (stepClass(direction) and C_DIGIT != 0) { }
                    position += direction
                    return true
                }
                else -> return stepClass(direction) and C_LETTER == 0
            }
        }

        private fun matchContext(pattern: ByteArray, direction: Int): Boolean {
            val length = pattern.size
            for (n in 0 until length) {
                val ch = (if (direction > 0) pattern[length - n - 1] else pattern[n]).toInt() and 0xff
                if (classOf(ch) and C_WILDCARD != 0) {
                    if (!wildcard(ch, direction)) return false
                } else if (step(direction) != ch) {
                    return false
                }
            }
            return true
        }

        private fun bucketFor(c: Int): Int {
            val cl = classOf(c)
            val letter = if (cl and C_LETTER == 0) (if (cl and C_DIGIT != 0) '['.code else '\\'.code) else c
            return letter - 'A'.code
        }

        private fun tryRules(): Boolean {
            if (position < 0 || position >= WORD_BUFFER) return false
            val bucket = bucketFor(word[position])
            if (bucket < 0 || bucket >= 28) return false
            for (r in tables.buckets[bucket]) {
                val save = position
                val match = r.match
                if (match.size > WORD_BUFFER - save) continue
                if ((0 until match.size).any { word[save + it] != (match[it].toInt() and 0xff) }) continue
                position = save
                if (!matchContext(r.left, 1)) {
                    position = save
                    continue
                }
                position = save + match.size
                if (!matchContext(r.right, -1)) {
                    position = save
                    continue
                }
                position = save + match.size
                for (b in r.output) emit(b.toInt() and 0xff)
                if (outputAt != 0 && classOf(output[outputAt - 1]) and C_LETTER != 0) {
                    stressPending = r.term != '`'.code || tables.forceStress
                }
                return true
            }
            return false
        }

        private fun untranslated(): Long {
            val left = input.size - minOf(inputAt, input.size)
            return if (left != 0) -left.toLong() else -1
        }

        fun run(): Long {
            while (true) {
                if (outputAt != 0 && output[outputAt - 1] == HASH) break
                if (position == 0 || word[position - 1] == SPACE) {
                    val error = fillWord()
                    stressPass()
                    if (error != 0) {
                        output[outputAt] = 0
                        return untranslated()
                    }
                    if (written == 0) break
                    position = 2
                }
                if (!tryRules()) ++position
                if (overflowed) {
                    output[outputAt] = 0
                    return untranslated()
                }
            }
            stressPass()
            if (outputAt != 0 && output[outputAt - 1] == HASH) --outputAt
            output[outputAt] = 0
            return 0
        }
    }
}
