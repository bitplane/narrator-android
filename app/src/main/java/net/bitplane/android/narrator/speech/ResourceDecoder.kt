package net.bitplane.android.narrator.speech

/** The resource isn't a valid version 1 `FORM NARR`; resource.c's SC_ERR_RESOURCE. */
class ResourceException(message: String) : Exception(message)

/**
 * Port of speechcore's resource.c: decodes the big-endian IFF `FORM NARR` that narrator-ts's
 * `npm run export:aros` writes. It accepts and rejects exactly what the C does.
 *
 * NOTE: the C decodes into a caller-sized arena and fails if that runs out. It's sized at four
 * times the input, which no valid resource can exhaust, so the arena isn't modelled here.
 */
object ResourceDecoder {
    private const val FRICATIVE_COUNT = 8
    private const val FRICATIVE_LENGTH = 480
    private const val VOICE_COUNT = 112

    private fun fail(why: String): Nothing = throw ResourceException(why)

    private class Reader(val bytes: ByteArray, var at: Int, val end: Int) {
        val left: Int get() = end - at

        fun u8(): Int {
            if (at == end) fail("truncated")
            return bytes[at++].toInt() and 0xff
        }

        fun u16(): Int = (u8() shl 8) or u8()

        fun u32(): Int = (u16() shl 16) or u16()

        fun take(count: Int): ByteArray {
            if (left < count) fail("truncated")
            return bytes.copyOfRange(at, at + count).also { at += count }
        }

        fun vector(count: Int): IntArray = IntArray(count) { u8() }

        fun string(): ByteArray = take(u8())
    }

    private class Chunk(val at: Int, val length: Int)

    fun decode(bytes: ByteArray): Resource {
        val length = bytes.size
        if (length < 12 || length > SC.RESOURCE_MAX_SIZE) fail("bad size")
        if (!isId(bytes, 0, "FORM") || !isId(bytes, 8, "NARR")) fail("not a FORM NARR")
        val formLength = be32(bytes, 4)
        if (formLength + 8L != length.toLong()) fail("FORM length")

        val chunks = HashMap<String, Chunk>()
        var version = -1L
        var at = 12
        while (at < length) {
            if (length - at < 8) fail("truncated chunk header")
            val chunkLength = be32(bytes, at + 4)
            if (chunkLength > length - at - 8L) fail("chunk overruns FORM")
            val id = String(bytes, at, 4, Charsets.ISO_8859_1)
            val payload = at + 8
            if (id == "VERS") {
                if (chunkLength != 4L || version >= 0) fail("VERS")
                version = be32(bytes, payload)
            } else if (id in KNOWN) {
                if (chunks.put(id, Chunk(payload, chunkLength.toInt())) != null) fail("duplicate $id")
            }
            val next = at + 8L + chunkLength + (chunkLength and 1)
            if (next > length) fail("padding overruns FORM")
            at = next.toInt()
        }
        if (version != SC.RESOURCE_VERSION.toLong()) fail("version")
        if (chunks["LTRS"] == null && chunks["VNAM"] == null) fail("neither translator nor voice")
        if (chunks["VNAM"] != null && VOICE_CHUNKS.any { chunks[it] == null }) fail("incomplete voice")

        fun text(id: String): String? {
            val c = chunks[id] ?: return null
            if (c.length == 0 || c.length > 255) fail("$id length")
            for (i in c.at until c.at + c.length) if (bytes[i].toInt() == 0) fail("$id has a NUL")
            return String(bytes, c.at, c.length, Charsets.ISO_8859_1)
        }

        val metadata = ResourceMetadata(
            generator = text("FVER"),
            translatorVersion = text("TVER"),
            translatorSource = text("TSRC"),
            translatorLicense = text("TLIC"),
            voiceVersion = text("VVER"),
            voiceSource = text("VSRC"),
            voiceLicense = text("VLIC"),
        )
        fun reader(id: String): Reader = chunks.getValue(id).let { Reader(bytes, it.at, it.at + it.length) }
        val translator = if (chunks["LTRS"] != null) decodeTranslator(reader("LTRS")) else null
        val voice = if (chunks["VNAM"] != null) decodeVoice(::reader) else null
        return Resource(translator, voice, metadata)
    }

    private val VOICE_CHUNKS = listOf(
        "VNAM", "VATR", "VPRM", "VALT", "VDUR", "VGAN", "VRL1", "VRL2", "VWAV", "VAMP", "VFRI",
    )
    private val KNOWN = setOf("FVER", "TVER", "TSRC", "TLIC", "LTRS", "VVER", "VSRC", "VLIC") + VOICE_CHUNKS

    private fun isId(bytes: ByteArray, at: Int, id: String): Boolean =
        (0 until 4).all { bytes[at + it].toInt() == id[it].code }

    private fun be32(bytes: ByteArray, at: Int): Long =
        (0 until 4).fold(0L) { v, i -> (v shl 8) or (bytes[at + i].toLong() and 0xff) }

    private fun decodeTranslator(r: Reader): TranslatorTables {
        if (r.u16() != 128) fail("class count")
        val classes = IntArray(128) { r.u16() }
        val wildcards = r.string()
        val vowelCount = r.u8()
        val vowels = List(vowelCount) { r.string().also { if (cLength(it) != 2) fail("vowel") } }
        if (r.u16() != 28) fail("bucket count")
        countRules(Reader(r.bytes, r.at, r.end))

        var stressEligible = false
        var ruleCount = 0
        // The C addresses rule strings by 16-bit offsets into the arena they're copied to.
        var stringsAt = 0
        val buckets = List(28) { b ->
            val count = r.u16()
            val rules = ArrayList<TransRule>(count)
            for (n in 0 until count) {
                val parts = List(4) {
                    if (stringsAt > 65535) fail("rule strings too long")
                    r.string().also { stringsAt += it.size + 1 }
                }
                val term = r.u8()
                if (cLength(parts[1]) == 0) {
                    // The catch-all that ends the table: the C drops it, and allows it nowhere else.
                    if (b != 27 || n + 1 != count || cLength(parts[0]) != 0 || cLength(parts[2]) != 0 ||
                        !cString(parts[3]).contentEquals(byteArrayOf(' '.code.toByte())) || term != '\\'.code
                    ) {
                        fail("empty match")
                    }
                    continue
                }
                if (term != '`'.code) stressEligible = true
                rules += TransRule(cString(parts[0]), cString(parts[1]), cString(parts[2]), cString(parts[3]), term)
            }
            ruleCount += rules.size
            rules
        }
        // Class bit 5 is "consonant"; a space that counts as one would never end a word.
        if (r.at != r.end || ruleCount == 0 || (classes[' '.code] and (1 shl 5)) != 0) fail("translator")
        return TranslatorTables(
            classes = classes,
            wildcards = cString(wildcards),
            vowels = vowels,
            buckets = buckets,
            forceStress = vowelCount != 0 && !stressEligible,
        )
    }

    /** CountTranslatorRules: the rule section's shape, checked before anything is decoded. */
    private fun countRules(r: Reader) {
        var total = 0
        repeat(28) {
            val count = r.u16()
            if (total > 65535 - count) fail("too many rules")
            total += count
            repeat(count) {
                repeat(4) { r.take(r.u8()) }
                r.u8()
            }
        }
        if (r.at != r.end) fail("trailing translator bytes")
    }

    /** The C copies strings into NUL-terminated storage, so an embedded NUL ends one early. */
    private fun cLength(s: ByteArray): Int = s.indexOf(0).let { if (it < 0) s.size else it }

    private fun cString(s: ByteArray): ByteArray = s.copyOf(cLength(s))

    private class RuleShape(val rules: Int, val tests: Int)

    private fun ruleShape(r: Reader): RuleShape {
        val count = r.u16()
        if (count == 0) fail("no rewrite rules")
        var tests = 0
        repeat(count) {
            repeat(7) { r.u8() }
            val amount = r.u8()
            if (amount > r.left || tests > 65535 - amount) fail("rule tests")
            r.at += amount
            tests += amount
        }
        if (r.at != r.end) fail("trailing rule bytes")
        return RuleShape(count, tests)
    }

    private fun decodeRules(r: Reader, tests: IntArray, testBase: Int): List<RewriteRule> {
        var testAt = testBase
        return List(r.u16()) {
            val rule = RewriteRule(
                match = r.u8(), left = r.u8(), right = r.u8(), flags = r.u8(),
                replace = r.u8(), insertBefore = r.u8(), insertAfter = r.u8(),
                testFirst = testAt, testCount = r.u8(),
            )
            for (k in 0 until rule.testCount) tests[testAt + k] = r.u8()
            testAt += rule.testCount
            rule
        }
    }

    private fun decodeVoice(reader: (String) -> Reader): VoiceTables {
        val rn = reader("VNAM")
        val count = rn.u16()
        fun sized(id: String, expected: Int) {
            val r = reader(id)
            if (r.left != expected) fail("$id size")
        }
        if (count == 0 || count > 255) fail("phoneme count")
        sized("VATR", count * 4)
        sized("VPRM", count * 12)
        sized("VALT", count * 3)
        sized("VDUR", count * 2)
        sized("VGAN", 32)
        sized("VWAV", 4096)
        sized("VAMP", 1024)
        val shape1 = ruleShape(reader("VRL1"))
        val shape2 = ruleShape(reader("VRL2"))
        if (shape1.tests > 65535 - shape2.tests) fail("rule tests")

        val names = IntArray(count) { rn.u16() }
        val ra = reader("VATR")
        val attrs = IntArray(count) { ra.u32() }
        val rp = reader("VPRM")
        val f1 = rp.vector(count)
        val f2 = rp.vector(count)
        val f3 = rp.vector(count)
        val a1 = rp.vector(count)
        val a2 = rp.vector(count)
        val a3 = rp.vector(count)
        val voicing = rp.vector(count)
        val rank = rp.vector(count)
        val weight = rp.vector(count)
        val transitionIn = rp.vector(count)
        val transitionOut = rp.vector(count)
        val mouth = rp.vector(count)
        val rl = reader("VALT")
        val altF1 = rl.vector(count)
        val altF2 = rl.vector(count)
        val altF3 = rl.vector(count)
        val rd = reader("VDUR")
        val stressed = rd.vector(count)
        val unstressed = rd.vector(count)
        val gain = reader("VGAN").vector(32)
        val wave = reader("VWAV").vector(4096)
        val amp = reader("VAMP").vector(1024)
        if (rn.at != rn.end || ra.at != ra.end || rp.at != rp.end || rl.at != rl.end || rd.at != rd.end) {
            fail("voice sizes")
        }
        val rf = reader("VFRI")
        val fricativeCount = rf.u16()
        val fricativeLength = rf.u16()
        if (fricativeCount != FRICATIVE_COUNT || fricativeLength != FRICATIVE_LENGTH) fail("fricative shape")
        val fricatives = rf.vector(fricativeCount * fricativeLength)
        if (rf.at != rf.end) fail("fricative size")
        val tests = IntArray(shape1.tests + shape2.tests)
        val rules1 = decodeRules(reader("VRL1"), tests, 0)
        val rules2 = decodeRules(reader("VRL2"), tests, shape1.tests)

        if (count != VOICE_COUNT) fail("phoneme count")
        for (n in 0 until count) {
            if (a1[n] > 31 || a2[n] > 29 || a3[n] > 29 || stressed[n] > 0x3f || unstressed[n] > 0x3f ||
                transitionIn[n] > 0x3f || transitionOut[n] > 0x3f
            ) {
                fail("phoneme $n out of range")
            }
            if (names[n] shr 8 != 0) {
                for (other in 0 until n) if (names[n] == names[other]) fail("duplicate phoneme name")
            }
        }
        for (rule in rules1 + rules2) {
            val values = intArrayOf(rule.match, rule.left, rule.right, rule.replace, rule.insertBefore, rule.insertAfter)
            if (values.any { it != 0xff && it >= count }) fail("rule names a missing phoneme")
            if (rule.testFirst + rule.testCount > tests.size) fail("rule tests")
        }
        return VoiceTables(
            count = count, names = names, attrs = attrs,
            f1 = f1, f2 = f2, f3 = f3, altF1 = altF1, altF2 = altF2, altF3 = altF3,
            a1 = a1, a2 = a2, a3 = a3, voicing = voicing, rank = rank, weight = weight,
            transitionIn = transitionIn, transitionOut = transitionOut, mouth = mouth,
            stressed = stressed, unstressed = unstressed, gain = gain,
            allophoneRules = rules1, frameRules = rules2, ruleTests = tests,
            wave = wave, amp = amp,
            fricativeCount = fricativeCount, fricativeLength = fricativeLength, fricatives = fricatives,
        )
    }
}
