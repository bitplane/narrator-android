package net.bitplane.android.narrator.speech

/** One letter-to-sound rule: `left[match]right = output`. Strings are the rule's bytes. */
class TransRule(
    val left: ByteArray,
    val match: ByteArray,
    val right: ByteArray,
    val output: ByteArray,
    val term: Int,
)

/** speech_data.h's SCTranslatorData. */
class TranslatorTables(
    /** Character classes for 0..127. */
    val classes: IntArray,
    val wildcards: ByteArray,
    /** Two-letter vowel phonemes the stress pass marks. */
    val vowels: List<ByteArray>,
    /** 28 buckets: A to Z, then digits, then everything else. */
    val buckets: List<List<TransRule>>,
    /** Public-domain NRL tables have no per-rule stress eligibility. */
    val forceStress: Boolean,
)

/** narrator.device's table-driven rewrite rule; its tests are a slice of [VoiceTables.ruleTests]. */
class RewriteRule(
    val match: Int,
    val left: Int,
    val right: Int,
    val flags: Int,
    val replace: Int,
    val insertBefore: Int,
    val insertAfter: Int,
    val testFirst: Int,
    val testCount: Int,
)

/** speech_data.h's SCVoiceData. Every byte table is unsigned, read as 0..255. */
class VoiceTables(
    val count: Int,
    /** Each phoneme's two-character name as a big-endian word; a one-letter name has a zero low byte. */
    val names: IntArray,
    val attrs: IntArray,
    val f1: IntArray,
    val f2: IntArray,
    val f3: IntArray,
    val altF1: IntArray,
    val altF2: IntArray,
    val altF3: IntArray,
    val a1: IntArray,
    val a2: IntArray,
    val a3: IntArray,
    val voicing: IntArray,
    val rank: IntArray,
    val weight: IntArray,
    val transitionIn: IntArray,
    val transitionOut: IntArray,
    val mouth: IntArray,
    val stressed: IntArray,
    val unstressed: IntArray,
    val gain: IntArray,
    val allophoneRules: List<RewriteRule>,
    val frameRules: List<RewriteRule>,
    val ruleTests: IntArray,
    val wave: IntArray,
    val amp: IntArray,
    val fricativeCount: Int,
    val fricativeLength: Int,
    /** fricativeCount tables of fricativeLength bytes, end to end. */
    val fricatives: IntArray,
)

class ResourceMetadata(
    val generator: String?,
    val translatorVersion: String?,
    val translatorSource: String?,
    val translatorLicense: String?,
    val voiceVersion: String?,
    val voiceSource: String?,
    val voiceLicense: String?,
)

/** A decoded `FORM NARR`: either half may be absent. */
class Resource(
    val translator: TranslatorTables?,
    val voice: VoiceTables?,
    val metadata: ResourceMetadata,
)
