package net.bitplane.android.narrator.text

import java.text.Normalizer

/**
 * Turns whatever Android hands a TTS engine into what the translator reads: printable ASCII.
 * The translator turns anything else into a space, which silently drops letters like the é in
 * "café", so accents are stripped and common typography is mapped first.
 */
object TextCleaner {
    private val marks = Regex("\\p{Mn}+")
    private val paragraph = Regex("\\s*\\n\\s*\\n\\s*")
    private val space = Regex("\\s+")
    private val beforePunctuation = Regex(" ([,.;:!?])")

    private val replacements = mapOf(
        '‘' to "'", '’' to "'", 'ʼ' to "'", '′' to "'",
        '“' to "\"", '”' to "\"", '″' to "\"",
        '–' to ", ", '—' to ", ", '―' to ", ",
        '…' to "...",
        'ß' to "ss", 'æ' to "ae", 'Æ' to "AE", 'œ' to "oe", 'Œ' to "OE", 'ø' to "o", 'Ø' to "O",
        'ł' to "l", 'Ł' to "L", 'đ' to "d", 'Đ' to "D", 'þ' to "th", 'Þ' to "Th", 'ð' to "th",
        // The translator ends input at "##" and reads ']' as a space; the narrator stops at '#'.
        '#' to " number ",
    )

    fun clean(text: CharSequence): String {
        var s = Normalizer.normalize(text, Normalizer.Form.NFKD).replace(marks, "")
        s = paragraph.replace(s, ". ")
        val out = StringBuilder(s.length)
        for (c in s) {
            val mapped = replacements[c]
            when {
                mapped != null -> out.append(mapped)
                c in ' '..'~' -> out.append(c)
                else -> out.append(' ')
            }
        }
        return beforePunctuation.replace(space.replace(out, " "), "$1").trim()
    }
}
