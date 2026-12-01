package net.bitplane.android.narrator.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChunkerTest {
    @Test
    fun `splits at sentence ends`() =
        assertEquals(listOf("One.", "Two?", "Three!"), Chunker.chunks("One. Two? Three!"))

    @Test
    fun `splits long sentences at clauses then spaces`() {
        val sentence = (1..60).joinToString(" ") { "word$it" } + ", " + (1..60).joinToString(" ") { "more$it" }
        val chunks = Chunker.chunks(sentence, max = 100)
        assertTrue(chunks.all { it.length <= 100 })
        assertEquals(sentence.replace(",", "").split(' '), chunks.joinToString(" ").replace(",", "").split(' '))
    }

    @Test
    fun `breaks words the translator would refuse`() {
        for (text in listOf("x".repeat(250), "a ${"x".repeat(150)} b")) {
            val words = Chunker.chunks(text, max = 200).flatMap { it.split(' ') }
            assertTrue(words.all { it.length <= Chunker.MAX_WORD })
            assertEquals(text.replace(" ", ""), words.joinToString(""))
        }
    }

    @Test
    fun `halves at the middle space`() {
        assertEquals("one two" to "three four", Chunker.halve("one two three four"))
        assertEquals(null, Chunker.halve("one"))
    }
}
