package net.bitplane.android.narrator.speech

import net.bitplane.android.narrator.speech.Golden.show
import net.bitplane.android.narrator.speech.Golden.text
import org.junit.Assert.assertEquals
import org.junit.Test

class TranslatorTest {
    private val translator = Translator(Golden.translator)

    private fun check(name: String) {
        val rows = Golden.rows(name)
        val failures = rows.mapNotNull { (size, input, result, expected) ->
            val output = ByteArray(size.text().toInt()) { 0x55 }
            val got = translator.translate(input, output)
            val phonemes = output.copyOf(output.indexOf(0).takeIf { it >= 0 } ?: output.size)
            if (got == result.text().toLong() && phonemes.contentEquals(expected)) {
                null
            } else {
                "[${size.text()}] ${show(input)}: want ${result.text()} ${show(expected)}, got $got ${show(phonemes)}"
            }
        }
        assertEquals("${failures.size} of ${rows.size} differ:\n" + failures.take(20).joinToString("\n"),
            0, failures.size)
    }

    @Test
    fun `matches the C on the corpus`() = check("translate.tsv")

    @Test
    fun `matches the C when the output buffer is too small`() = check("translate-small.tsv")
}
