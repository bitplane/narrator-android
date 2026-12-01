package net.bitplane.android.narrator.text

/** Numbers as English words, US style: "one hundred twenty three", no "and". */
object Numbers {
    private val ones = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    )
    private val tens = listOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
    private val scales = listOf("", "thousand", "million", "billion", "trillion", "quadrillion")
    private val ordinals = mapOf(
        "zero" to "zeroth", "one" to "first", "two" to "second", "three" to "third", "five" to "fifth",
        "eight" to "eighth", "nine" to "ninth", "twelve" to "twelfth",
    )

    /** Up to 999 quadrillion; anything bigger is read digit by digit. */
    const val MAX = 999_999_999_999_999_999L

    fun cardinal(n: Long): String {
        if (n < 0) return "minus " + cardinal(-n)
        if (n == 0L) return "zero"
        if (n > MAX) return digits(n.toString())
        val parts = mutableListOf<String>()
        var rest = n
        var scale = 0
        while (rest > 0) {
            val group = (rest % 1000).toInt()
            if (group != 0) parts.add(0, below1000(group) + if (scales[scale].isEmpty()) "" else " " + scales[scale])
            rest /= 1000
            scale++
        }
        return parts.joinToString(" ")
    }

    private fun below1000(n: Int): String {
        val words = mutableListOf<String>()
        if (n >= 100) words += ones[n / 100] + " hundred"
        val r = n % 100
        when {
            r == 0 -> Unit
            r < 20 -> words += ones[r]
            r % 10 == 0 -> words += tens[r / 10]
            else -> words += tens[r / 10] + " " + ones[r % 10]
        }
        return words.joinToString(" ")
    }

    fun ordinal(n: Long): String {
        val words = cardinal(n)
        val last = words.substringAfterLast(' ')
        val head = words.dropLast(last.length)
        return head + (ordinals[last] ?: if (last.endsWith("y")) last.dropLast(1) + "ieth" else last + "th")
    }

    /** "nineteen eighty five", "two thousand five", "twenty twenty four", "nineteen hundred". */
    fun year(n: Int): String = when {
        n in 2000..2009 || n % 1000 == 0 -> cardinal(n.toLong())
        n % 100 == 0 -> cardinal(n / 100L) + " hundred"
        n % 100 < 10 -> cardinal(n / 100L) + " oh " + cardinal(n % 100L)
        else -> cardinal(n / 100L) + " " + cardinal(n % 100L)
    }

    /** Each digit on its own, zero as "oh", as people read phone numbers. */
    fun digits(s: String): String = s.filter(Char::isDigit).map { if (it == '0') "oh" else ones[it - '0'] }.joinToString(" ")

    /** "3.14" as "three point one four"; [whole] may be empty for ".5". */
    fun decimal(whole: String, fraction: String): String {
        val head = if (whole.isEmpty()) "" else cardinal(whole.toLong()) + " "
        return head + "point " + fraction.map { ones[it - '0'] }.joinToString(" ")
    }
}
