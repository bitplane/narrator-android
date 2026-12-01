package net.bitplane.android.narrator.text

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * resources/text/expand.tsv is narrator-ts's fixtures/corpus/expand.tsv (copied at 606910e), the
 * specification both ports are checked against. Change it there, then copy it here.
 */
class ExpanderTest {
    /** What the translator will be given: expanded, then cleaned. */
    private fun said(text: String) = TextCleaner.clean(Expander.expand(text))

    @Test
    fun `matches the shared cases`() {
        val cases = javaClass.getResourceAsStream("/text/expand.tsv")!!.bufferedReader().readLines()
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { it.split('\t').let { (input, want) -> input to want } }
        val wrong = cases.filter { (text, want) -> said(text) != want }
            .map { (text, want) -> "$text\n   want: $want\n    got: ${said(text)}" }
        assertEquals("${wrong.size} of ${cases.size} differ:\n" + wrong.joinToString("\n"), 0, wrong.size)
    }
}
