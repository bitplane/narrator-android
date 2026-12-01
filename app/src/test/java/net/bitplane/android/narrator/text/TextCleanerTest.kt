package net.bitplane.android.narrator.text

import org.junit.Assert.assertEquals
import org.junit.Test

class TextCleanerTest {
    @Test
    fun `strips accents rather than dropping the letter`() =
        assertEquals("cafe naive Zurich", TextCleaner.clean("café naïve Zürich"))

    @Test
    fun `maps typography to ASCII`() =
        assertEquals("it's \"quoted\", and so on...", TextCleaner.clean("it’s “quoted” — and so on…"))

    @Test
    fun `ends a sentence at a blank line`() =
        assertEquals("Heading. Body text", TextCleaner.clean("Heading\n\n  Body\ntext"))

    @Test
    fun `keeps hashes away from the translator`() = assertEquals("number 1", TextCleaner.clean("#1"))

    @Test
    fun `turns anything else into a space`() = assertEquals("a b", TextCleaner.clean("a\u0001😀b"))

    @Test
    fun `leaves only printable ASCII`() {
        val all = (0 until 0x3000).map(Int::toChar).joinToString("")
        assert(TextCleaner.clean(all).all { it in ' '..'~' })
    }
}
