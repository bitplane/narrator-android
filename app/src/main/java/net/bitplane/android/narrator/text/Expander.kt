package net.bitplane.android.narrator.text

import net.bitplane.android.narrator.text.Numbers.cardinal
import net.bitplane.android.narrator.text.Numbers.decimal
import net.bitplane.android.narrator.text.Numbers.digits
import net.bitplane.android.narrator.text.Numbers.ordinal
import net.bitplane.android.narrator.text.Numbers.year
import java.text.Normalizer

/**
 * Writes out what the translator can't read: numbers, money, times, dates, units, symbols,
 * acronyms and the abbreviations whose full stops would otherwise end a sentence. It runs on the
 * raw text, before [TextCleaner] folds it to ASCII, so currency signs and fractions are still there.
 *
 * Each rule is a regex replacement; the order matters, most specific first.
 */
object Expander {
    private val marks = Regex("\\p{Mn}+")

    private val letterNames = mapOf(
        'A' to "ay", 'B' to "bee", 'C' to "see", 'D' to "dee", 'E' to "ee", 'F' to "eff", 'G' to "jee",
        'H' to "aitch", 'I' to "eye", 'J' to "jay", 'K' to "kay", 'L' to "el", 'M' to "em", 'N' to "en",
        'O' to "oh", 'P' to "pee", 'Q' to "cue", 'R' to "ar", 'S' to "ess", 'T' to "tee", 'U' to "you",
        'V' to "vee", 'W' to "double you", 'X' to "ex", 'Y' to "why", 'Z' to "zee",
    )

    fun spell(letters: String): String = letters.filter(Char::isLetter).map { letterNames.getValue(it.uppercaseChar()) }
        .joinToString(" ")

    private class Rule(val pattern: Regex, val replace: (MatchResult) -> String)

    private fun rule(pattern: String, replace: (MatchResult) -> String) = Rule(Regex(pattern), replace)

    private fun MatchResult.group(n: Int): String = groupValues[n]

    private fun MatchResult.has(n: Int): Boolean = groups[n] != null

    /** " one " with spaces, so neighbouring words stay apart. */
    private fun words(s: String) = " $s "

    private fun plain(number: String) = number.replace(",", "")

    // Money: symbol, then major unit (singular, plural) and minor unit (singular, plural).
    private class Currency(val major: Pair<String, String>, val minor: Pair<String, String>?)

    private val currencies = mapOf(
        "$" to Currency("dollar" to "dollars", "cent" to "cents"),
        "£" to Currency("pound" to "pounds", "penny" to "pence"),
        "€" to Currency("euro" to "euros", "cent" to "cents"),
        "¥" to Currency("yen" to "yen", null),
    )
    private val scaleWords = mapOf(
        "k" to "thousand", "K" to "thousand", "m" to "million", "M" to "million", "bn" to "billion",
        "thousand" to "thousand", "million" to "million", "billion" to "billion", "trillion" to "trillion",
    )

    private fun money(currency: Currency, whole: String, fraction: String?, scale: String?): String {
        val (one, many) = currency.major
        if (scale != null) {
            val amount = if (fraction != null) decimal(whole, fraction) else cardinal(whole.toLong())
            return words("$amount ${scaleWords.getValue(scale)} $many")
        }
        val major = whole.toLong()
        val minor = fraction?.let { if (currency.minor == null) null else (it + "0").take(2).toInt() }
        if (fraction != null && currency.minor == null) return words("${decimal(whole, fraction)} $many")
        val parts = mutableListOf<String>()
        if (major != 0L || minor == null || minor == 0) parts += "${cardinal(major)} ${if (major == 1L) one else many}"
        if (minor != null && minor != 0) {
            val (cent, cents) = currency.minor!!
            parts += "${cardinal(minor.toLong())} ${if (minor == 1) cent else cents}"
        }
        return words(parts.joinToString(" and "))
    }

    private val units = mapOf(
        "km" to ("kilometer" to "kilometers"), "cm" to ("centimeter" to "centimeters"),
        "mm" to ("millimeter" to "millimeters"), "kg" to ("kilogram" to "kilograms"),
        "mg" to ("milligram" to "milligrams"), "lb" to ("pound" to "pounds"), "lbs" to ("pound" to "pounds"),
        "oz" to ("ounce" to "ounces"), "ml" to ("milliliter" to "milliliters"), "mph" to ("miles per hour" to "miles per hour"),
        "kph" to ("kilometers per hour" to "kilometers per hour"), "km/h" to ("kilometers per hour" to "kilometers per hour"),
        "ft" to ("foot" to "feet"), "kB" to ("kilobyte" to "kilobytes"), "KB" to ("kilobyte" to "kilobytes"),
        "MB" to ("megabyte" to "megabytes"), "GB" to ("gigabyte" to "gigabytes"), "TB" to ("terabyte" to "terabytes"),
        "Hz" to ("hertz" to "hertz"), "kHz" to ("kilohertz" to "kilohertz"), "MHz" to ("megahertz" to "megahertz"),
        "GHz" to ("gigahertz" to "gigahertz"), "ms" to ("millisecond" to "milliseconds"), "hr" to ("hour" to "hours"),
        "hrs" to ("hour" to "hours"), "°C" to ("degree Celsius" to "degrees Celsius"),
        "°F" to ("degree Fahrenheit" to "degrees Fahrenheit"), "℃" to ("degree Celsius" to "degrees Celsius"),
        "℉" to ("degree Fahrenheit" to "degrees Fahrenheit"), "°" to ("degree" to "degrees"), "x" to ("times" to "times"),
    )

    private val months = listOf(
        "January", "February", "March", "April", "May", "June", "July", "August", "September", "October",
        "November", "December",
    )

    private val fractions = mapOf(
        '½' to ("a half" to "one half"), '⅓' to ("a third" to "one third"), '⅔' to ("two thirds" to "two thirds"),
        '¼' to ("a quarter" to "one quarter"), '¾' to ("three quarters" to "three quarters"),
        '⅕' to ("a fifth" to "one fifth"), '⅛' to ("an eighth" to "one eighth"), '⅜' to ("three eighths" to "three eighths"),
        '⅝' to ("five eighths" to "five eighths"), '⅞' to ("seven eighths" to "seven eighths"),
    )

    private val abbreviations = mapOf(
        "Mr" to "Mister", "Mrs" to "Missus", "Ms" to "Miz", "Dr" to "Doctor", "Prof" to "Professor",
        "Jr" to "Junior", "Sr" to "Senior", "Mt" to "Mount", "approx" to "approximately", "vs" to "versus",
    )

    private val symbols = mapOf(
        '&' to "and", '@' to "at", '+' to "plus", '=' to "equals", '%' to "percent", '°' to "degrees",
        '©' to "copyright", '®' to "registered", '™' to "trademark", '×' to "times", '÷' to "divided by",
        '±' to "plus or minus", '§' to "section", '€' to "euros", '£' to "pounds", '$' to "dollars", '¥' to "yen",
        '/' to "slash",
    )

    /** Kept short: the ones people say as words, so they aren't spelled out. */
    private val sayAsWords = setOf("OK", "RAM", "ROM", "LAN", "WAN", "PIN", "SIM", "GIF", "DOS")

    /** Short words in capitals for emphasis, which mustn't be spelled out like an acronym. */
    private val commonWords = setOf(
        "A", "I", "AM", "AN", "AS", "AT", "BE", "BY", "DO", "GO", "HE", "IF", "IN", "IS", "IT", "ME", "MY", "NO",
        "OF", "ON", "OR", "SO", "TO", "UP", "WE", "ALL", "AND", "ANY", "ARE", "BIG", "BUT", "CAN", "DID", "FOR",
        "GET", "GOT", "HAD", "HAS", "HER", "HIM", "HIS", "HOW", "ITS", "LET", "MAY", "NEW", "NOT", "NOW", "OFF",
        "OLD", "ONE", "OUR", "OUT", "OWN", "PUT", "SAY", "SEE", "SHE", "THE", "TOO", "TWO", "USE", "WAS", "WAY",
        "WHO", "WHY", "YES", "YET", "YOU",
    )

    private const val NUMBER = """\d{1,3}(?:,\d{3})+|\d+"""
    private const val TLD = "com|org|net|io|dev|app|info|edu|gov|uk|co|de|fr|eu|us|ca|au|me|tv"

    private val rules = listOf(
        // Typography that changes what the rules below see.
        rule("[\\u2212\\u2010\\u2011]") { "-" },
        rule("[\\u00a0\\u2000-\\u200a\\u202f]") { " " },
        rule("""#(?=\s*\d)""") { " number " },

        rule("""(\d+)?\s?([½⅓⅔¼¾⅕⅛⅜⅝⅞])""") { m ->
            val (alone, after) = fractions.getValue(m.group(2)[0])
            if (m.has(1)) words("${cardinal(m.group(1).toLong())} and $alone") else words(after)
        },

        // Abbreviations, before their full stops can end a sentence.
        rule("""\b(Mr|Mrs|Ms|Dr|Prof|Jr|Sr|Mt|approx|vs)\.(?=\s|$)""") { abbreviations.getValue(it.group(1)) },
        rule("""\bvs\b""") { "versus" },
        rule("""\b[Ee]\.g\.""") { "for example" },
        rule("""\b[Ii]\.e\.""") { "that is" },
        rule("""\betc\.(?=\s+[a-z,]|,)""") { "et cetera" },
        rule("""\betc\.""") { "et cetera." },
        rule("""\bNo\.\s?(?=\d)""") { "number " },
        rule("""\b(?:[A-Za-z]\.){2,}(?=\s|$|[,;:!?])""") { m -> words(spell(m.value)) },

        // Addresses, before their dots and digits are read as sentence ends and numbers.
        rule("""[\w.+-]+@[\w-]+(?:\.[\w-]+)+""") { m ->
            val (user, host) = m.value.split('@', limit = 2)
            words(user.replace(".", " dot ") + " at " + host.replace(".", " dot "))
        },
        rule("""\b(?:https?://)?(?:www\.)?((?:[A-Za-z0-9-]+\.)+(?:$TLD))\b(/\S*)?""") { m ->
            val path = m.group(2).trimEnd('.', ',', ';', ':', '!', '?', ')')
            val tail = m.group(2).drop(path.length)
            val spoken = m.group(1).replace(".", " dot ") +
                path.replace("/", " slash ").replace(".", " dot ").replace("-", " dash ").replace("_", " underscore ")
            words(spoken) + tail
        },

        // Dates and times.
        rule("""\b(\d{4})-(\d{2})-(\d{2})\b""") { m ->
            val month = m.group(2).toInt()
            val day = m.group(3).toInt()
            if (month !in 1..12 || day !in 1..31) m.value
            else words("${months[month - 1]} ${ordinal(day.toLong())}, ${year(m.group(1).toInt())}")
        },
        rule("""\b(\d{1,2}):(\d{2})(?::(\d{2}))?(?:\s?([AaPp])\.?[Mm]\.?(?![A-Za-z]))?(?!\d)""") { m ->
            val hour = m.group(1).toInt()
            val minute = m.group(2).toInt()
            if (hour > 24 || minute > 59) return@rule m.value
            val ampm = if (m.has(4)) " " + spell(m.group(4) + "M") else ""
            val time = when {
                minute == 0 && ampm.isEmpty() && hour <= 12 -> "${cardinal(hour.toLong())} o'clock"
                minute == 0 && ampm.isEmpty() -> "${cardinal(hour.toLong())} hundred"
                minute == 0 -> cardinal(hour.toLong())
                minute < 10 -> "${cardinal(hour.toLong())} oh ${cardinal(minute.toLong())}"
                else -> "${cardinal(hour.toLong())} ${cardinal(minute.toLong())}"
            }
            val seconds = if (m.has(3)) " and ${cardinal(m.group(3).toLong())} seconds" else ""
            words(time + ampm + seconds)
        },
        rule("""\b(\d{1,2})\s?([AaPp])\.?[Mm]\.?(?![A-Za-z])""") { m ->
            words("${cardinal(m.group(1).toLong())} ${spell(m.group(2) + "M")}")
        },

        // Money.
        rule("""([${'$'}£€¥])\s?($NUMBER)(?:\.(\d+))?(?:\s?(k|K|m|M|bn|thousand|million|billion|trillion)\b)?""") { m ->
            money(currencies.getValue(m.group(1)), plain(m.group(2)), m.groups[3]?.value, m.groups[4]?.value)
        },
        rule("""\b(\d+)p\b""") { m -> words("${cardinal(m.group(1).toLong())} ${if (m.group(1) == "1") "penny" else "pence"}") },

        // Numbers with something attached.
        rule("""(?<=\d)\s?%""") { " percent " },
        rule("""\b($NUMBER)(st|nd|rd|th)\b""") { m -> words(ordinal(plain(m.group(1)).toLong())) },
        rule("""\b($NUMBER)(\.\d+)?\s?(km/h|kHz|MHz|GHz|Hz|kph|mph|lbs|km|cm|mm|kg|mg|lb|oz|ml|ft|kB|KB|MB|GB|TB|ms|hrs|hr|°C|°F|℃|℉|°|x)(?![A-Za-z])""") { m ->
            val (one, many) = units.getValue(m.group(3))
            "${m.group(1)}${m.group(2)} ${if (m.group(1) == "1" && m.group(2).isEmpty()) one else many} "
        },
        rule("""\b(\d+)k\b""") { m -> words("${cardinal(m.group(1).toLong())} thousand") },

        // Runs of numbers: versions, year ranges, phone numbers, then ranges.
        rule("""\b\d+(?:\.\d+){2,}\b""") { m -> words(m.value.split('.').joinToString(" point ") { cardinal(it.toLong()) }) },
        rule("""\b(1[1-9]\d\d|20\d\d)\s?[-–—]\s?(1[1-9]\d\d|20\d\d|\d\d)\b""") { m ->
            val from = m.group(1).toInt()
            val to = if (m.group(2).length == 2) from / 100 * 100 + m.group(2).toInt() else m.group(2).toInt()
            words("${year(from)} to ${year(to)}")
        },
        rule("""(?<![\w.])(\+\s?)?(?:\(\d+\)\s?)?\d+(?:[- ]\d+)+(?![\w.])""") { m ->
            val groups = Regex("""\d+""").findAll(m.value).map { it.value }.toList()
            // Spaces only make a phone number after a +, an area code in brackets or a leading zero:
            // "1990 2000 2010" isn't one, "0800 123 4567" is.
            val phone = m.groups[1] != null || m.value.startsWith("(") ||
                (groups[0].length >= 3 && groups[0].startsWith("0")) ||
                (m.value.contains('-') && (groups.size >= 3 || groups.sumOf { it.length } >= 7))
            when {
                phone -> words((if (m.groups[1] != null) "plus, " else "") + groups.joinToString(", ") { digits(it) })
                m.value.contains('-') && groups.size == 2 -> words("${m.value.substringBefore('-').trim()} to ${groups[1]}")
                else -> m.value
            }
        },
        rule("""(?<=\d)\s?[–—]\s?(?=\d)""") { " to " },
        rule("""(?<![\w.])-(?=\d)""") { "minus " },

        // A letter stuck to a number: "A4", "4K", "3D", "MP3".
        rule("""\b([A-Z])(?=\d)""") { m -> words(spell(m.value)) },
        rule("""(?<=\d)([A-Za-z])\b""") { m -> words(spell(m.value)) },
        rule("""(?<=[A-Za-z])(?=\d)|(?<=\d)(?=[A-Za-z])""") { " " },

        // Plain numbers.
        rule("""(?<![\d.])($NUMBER)(?:\.(\d+))?(?![\d])""") { m ->
            val whole = plain(m.group(1))
            when {
                m.has(2) -> words(decimal(whole, m.group(2)))
                !m.group(1).contains(',') && whole.length > 1 && whole.startsWith("0") -> words(digits(whole))
                whole.length > 18 -> words(digits(whole))
                !m.group(1).contains(',') && whole.length == 4 && whole.toInt() in 1100..2099 -> words(year(whole.toInt()))
                else -> words(cardinal(whole.toLong()))
            }
        },
        rule("""(?<![\w.])\.(\d+)""") { m -> words(decimal("", m.group(1))) },

        // Symbols the translator would drop.
        rule("""[&@+=%°©®™×÷±§€£${'$'}¥/]""") { m -> words(symbols.getValue(m.value[0])) },
    )

    /** Acronyms are spelled out, unless the text is in capitals throughout, where they're just words. */
    private val acronym = Regex("""\b([A-Z]{1,5})(s?)\b""")
    private val vowel = Regex("[AEIOU]")

    private fun acronyms(text: String): String {
        val letters = text.filter(Char::isLetter)
        val shouting = letters.length >= 8 && letters.count(Char::isUpperCase) > letters.length * 0.8
        return acronym.replace(text) { m ->
            val letters = m.group(1)
            when {
                letters in sayAsWords -> if (letters == "OK") "okay" else letters
                letters in commonWords && m.group(2).isEmpty() -> m.value
                // "Is", "As": a capital and a lower-case s is a word, not a plural acronym.
                letters.length == 1 && m.group(2).isNotEmpty() -> m.value
                shouting && vowel.containsMatchIn(letters) -> m.value
                letters.length > 3 && vowel.containsMatchIn(letters) -> m.value
                else -> words(spell(letters) + (if (m.group(2).isEmpty()) "" else "z"))
            }
        }
    }

    fun expand(text: CharSequence): String {
        // Accents off first, or a word boundary can fall inside "Zürich" and the Z is spelled out.
        // Canonical decomposition leaves ½ and ℃ for the rules below.
        var s = Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "")
        for (r in rules) s = r.pattern.replace(s, r.replace)
        return acronyms(s)
    }
}
