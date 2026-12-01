package net.bitplane.android.narrator.text

import org.junit.Assert.assertEquals
import org.junit.Test

class ExpanderTest {
    /** What the translator will be given: expanded, then cleaned. */
    private fun said(text: String) = TextCleaner.clean(Expander.expand(text))

    private fun check(vararg cases: Pair<String, String>) {
        val wrong = cases.filter { (text, want) -> said(text) != want }
            .map { (text, want) -> "$text\n   want: $want\n    got: ${said(text)}" }
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }

    @Test
    fun numbers() = check(
        "I have 42 apples" to "I have forty two apples",
        "1,000,000 people" to "one million people",
        "pi is 3.14" to "pi is three point one four",
        "about .5 of it" to "about point five of it",
        "it fell -5 degrees" to "it fell minus five degrees",
        "call 0800 now" to "call oh eight oh oh now",
        "in 1985 and 2024" to "in nineteen eighty five and twenty twenty four",
        "1, 2, 3" to "one, two, three",
        "version 1.2.3" to "version one point two point three",
        "a 12345678901234567890 digit" to "a one two three four five six seven eight nine oh one two three four five six seven eight nine oh digit",
    )

    @Test
    fun money() = check(
        "$5" to "five dollars",
        "$1" to "one dollar",
        "$1.50" to "one dollar and fifty cents",
        "$0.99" to "ninety nine cents",
        "£20" to "twenty pounds",
        "£0.01" to "one penny",
        "20p" to "twenty pence",
        "€3.20" to "three euros and twenty cents",
        "¥500" to "five hundred yen",
        "$2.5m" to "two point five million dollars",
        "£5k" to "five thousand pounds",
        "$1,250" to "one thousand two hundred fifty dollars",
    )

    @Test
    fun times() = check(
        "at 3:45" to "at three forty five",
        "at 3:05pm" to "at three oh five pee em",
        "at 3pm" to "at three pee em",
        "at 10 a.m. sharp" to "at ten ay em sharp",
        "at 9:00" to "at nine o'clock",
        "at 15:00" to "at fifteen hundred",
        "at 12:30:15" to "at twelve thirty and fifteen seconds",
    )

    @Test
    fun dates() = check(
        "on 2024-03-15" to "on March fifteenth, twenty twenty four",
        "from 1939-1945" to "from nineteen thirty nine to nineteen forty five",
        "the 1990-95 season" to "the nineteen ninety to nineteen ninety five season",
        "the 21st century" to "the twenty first century",
        "1st, 2nd, 3rd and 4th" to "first, second, third and fourth",
    )

    @Test
    fun `units and percentages`() = check(
        "5km away" to "five kilometers away",
        "1 km away" to "one kilometer away",
        "2.5 GB free" to "two point five gigabytes free",
        "it's 20°C" to "it's twenty degrees Celsius",
        "turn 90°" to "turn ninety degrees",
        "60 mph" to "sixty miles per hour",
        "50% off" to "fifty percent off",
        "zoom 2x" to "zoom two times",
        "10k steps" to "ten thousand steps",
        "1½ cups" to "one and a half cups",
        "½ a cup" to "one half a cup",
    )

    @Test
    fun `phone numbers and ranges`() = check(
        "call 555-1234" to "call five five five, one two three four",
        "call +44 20 7946 0958" to "call plus, four four, two oh, seven nine four six, oh nine five eight",
        "call (555) 123-4567" to "call five five five, one two three, four five six seven",
        "pages 10-20" to "pages ten to twenty",
        "pages 10–20" to "pages ten to twenty",
        "1990 2000 2010" to "nineteen ninety two thousand twenty ten",
        "call 0800 123 4567" to "call oh eight oh oh, one two three, four five six seven",
    )

    @Test
    fun symbols() = check(
        "salt & pepper" to "salt and pepper",
        "2 + 2 = 4" to "two plus two equals four",
        "C++" to "see plus plus",
        "#1 hit" to "number one hit",
        "#hashtag" to "hashtag",
        "and/or" to "and slash or",
        "© 1985" to "copyright nineteen eighty five",
    )

    @Test
    fun addresses() = check(
        "mail gaz@example.com today" to "mail gaz at example dot com today",
        "see https://www.example.com/about-us." to "see example dot com slash about dash us.",
        "visit bitplane.net" to "visit bitplane dot net",
    )

    @Test
    fun `abbreviations don't end sentences`() = check(
        "Mr. Smith and Dr. Jones" to "Mister Smith and Doctor Jones",
        "fruit, e.g. apples" to "fruit, for example apples",
        "apples, pears, etc. are fruit" to "apples, pears, et cetera are fruit",
        "and so on etc." to "and so on et cetera.",
        "No. 5" to "number five",
    )

    @Test
    fun acronyms() = check(
        "the BBC and the FBI" to "the bee bee see and the eff bee eye",
        "made in the USA" to "made in the you ess ay",
        "NASA launched" to "NASA launched",
        "an HTML page" to "an aitch tee em el page",
        "my CDs" to "my see deez",
        "it's OK" to "it's okay",
        "256 KB of RAM" to "two hundred fifty six kilobytes of RAM",
        "Plan B" to "Plan bee",
        "I am THE best" to "I am THE best",
        "Is it? As if." to "Is it? As if.",
        "U.S.A. today" to "you ess ay today",
        "an MP3 file" to "an em pee three file",
        "A4 paper" to "ay four paper",
        "a 4K screen" to "a four kay screen",
        "THIS IS ALL CAPS TEXT FROM THE BBC" to "THIS IS ALL CAPS TEXT FROM THE bee bee see",
    )

    @Test
    fun `leaves plain text alone`() = check(
        "The quick brown fox jumps over the lazy dog." to "The quick brown fox jumps over the lazy dog.",
        "Hello, world! How are you?" to "Hello, world! How are you?",
    )
}
