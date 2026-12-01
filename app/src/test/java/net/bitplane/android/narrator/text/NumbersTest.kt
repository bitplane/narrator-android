package net.bitplane.android.narrator.text

import org.junit.Assert.assertEquals
import org.junit.Test

class NumbersTest {
    @Test
    fun cardinals() {
        val cases = mapOf(
            0L to "zero", 7L to "seven", 13L to "thirteen", 20L to "twenty", 42L to "forty two",
            100L to "one hundred", 101L to "one hundred one", 999L to "nine hundred ninety nine",
            1000L to "one thousand", 1_000_001L to "one million one",
            1_234_567L to "one million two hundred thirty four thousand five hundred sixty seven",
            -5L to "minus five", Numbers.MAX to Numbers.cardinal(Numbers.MAX),
        )
        for ((n, words) in cases) assertEquals(words, Numbers.cardinal(n))
    }

    @Test
    fun ordinals() {
        val cases = mapOf(
            1L to "first", 2L to "second", 3L to "third", 4L to "fourth", 5L to "fifth", 8L to "eighth",
            9L to "ninth", 12L to "twelfth", 20L to "twentieth", 21L to "twenty first", 100L to "one hundredth",
            1_000_000L to "one millionth",
        )
        for ((n, words) in cases) assertEquals(words, Numbers.ordinal(n))
    }

    @Test
    fun years() {
        val cases = mapOf(
            1985 to "nineteen eighty five", 1900 to "nineteen hundred", 1905 to "nineteen oh five",
            2000 to "two thousand", 2005 to "two thousand five", 2024 to "twenty twenty four", 1100 to "eleven hundred",
        )
        for ((n, words) in cases) assertEquals(words, Numbers.year(n))
    }

    @Test
    fun `digits and decimals`() {
        assertEquals("oh eight oh oh", Numbers.digits("0800"))
        assertEquals("three point one four", Numbers.decimal("3", "14"))
        assertEquals("point five", Numbers.decimal("", "5"))
    }
}
