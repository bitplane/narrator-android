package net.bitplane.android.narrator.text

/**
 * Narrator phonemes for words the free NRL rules say wrongly and the expander says often:
 * "ninety" comes out NIH4NEHTIY and "oh" AA4. Respelling can't fix most of these, because the
 * translator stresses every word, so "nine tee" would be two stressed syllables.
 *
 * Keys are lower case. Each entry is checked by LexiconTest to be accepted by the narrator.
 */
object Lexicon {
    private val words = mapOf(
        // Number words.
        "zero" to "ZIY4ROW",
        "oh" to "OW4",
        "seven" to "SEH4VAXN",
        "eleven" to "IHLEH4VAXN",
        "seventeen" to "SEH4VAXNTIYN",
        "nineteen" to "NAY4NTIYN",
        "seventy" to "SEH4VAXNTIY",
        "ninety" to "NAY4NTIY",
        "hundred" to "/HAH4NDRIHD",
        "thousand" to "THAW4ZAXND",
        "million" to "MIH4LYAXN",
        "billion" to "BIH4LYAXN",
        "trillion" to "TRIH4LYAXN",
        "quadrillion" to "KWAADRIH4LYAXN",
        "seventh" to "SEH4VAXNTH",
        "eleventh" to "IHLEH4VAXNTH",
        "seventeenth" to "SEH4VAXNTIYNTH",
        "nineteenth" to "NAY4NTIYNTH",
        "ninth" to "NAY4NTH",
        "twentieth" to "TWEH4NTIYIHTH",
        "thirtieth" to "THER4TIYIHTH",
        "fortieth" to "FAO4RTIYIHTH",
        "fiftieth" to "FIH4FTIYIHTH",
        "sixtieth" to "SIH4KSTIYIHTH",
        "seventieth" to "SEH4VAXNTIYIHTH",
        "eightieth" to "EY4TIYIHTH",
        "ninetieth" to "NAY4NTIYIHTH",
        "hundredth" to "/HAH4NDRIHDTH",
        "thousandth" to "THAW4ZAXNDTH",
        "millionth" to "MIH4LYAXNTH",
        "billionth" to "BIH4LYAXNTH",
        // Symbols and units.
        "minus" to "MAY4NAXS",
        "equals" to "IY4KWAXLZ",
        "degrees" to "DIHGRIY4Z",
        "dollars" to "DAA4LERZ",
        "euro" to "YUH4ROW",
        "euros" to "YUH4ROWZ",
        "copyright" to "KAA4PIYRAYT",
        "trademark" to "TREY4DMAARK",
        "registered" to "REH4JIHSTERD",
        "fahrenheit" to "FAE4RAXN/HAYT",
        "meter" to "MIY4TER",
        "meters" to "MIY4TERZ",
        "liter" to "LIY4TER",
        "liters" to "LIY4TERZ",
        "kilometer" to "KIH4LOWMIYTER",
        "kilometers" to "KIH4LOWMIYTERZ",
        "centimeter" to "SEH4NTIHMIYTER",
        "centimeters" to "SEH4NTIHMIYTERZ",
        "millimeter" to "MIH4LIHMIYTER",
        "millimeters" to "MIH4LIHMIYTERZ",
        "milliliter" to "MIH4LIHLIYTER",
        "milliliters" to "MIH4LIHLIYTERZ",
        "kilobyte" to "KIH4LOWBAYT",
        "kilobytes" to "KIH4LOWBAYTS",
        "megabyte" to "MEH4GAXBAYT",
        "megabytes" to "MEH4GAXBAYTS",
        "gigabyte" to "GIH4GAXBAYT",
        "gigabytes" to "GIH4GAXBAYTS",
        "terabyte" to "TEH4RAXBAYT",
        "terabytes" to "TEH4RAXBAYTS",
        "kilohertz" to "KIH4LOW/HERTS",
        "megahertz" to "MEH4GAX/HERTS",
        "gigahertz" to "GIH4GAX/HERTS",
        // Letter names the expander spells acronyms with, where the rules miss.
        "aitch" to "EY4CH",
        "eff" to "EH4F",
        "zee" to "ZIY4",
    )

    val entries: Map<String, String> get() = words

    fun phonemes(word: String): String? = words[word.lowercase()]
}
