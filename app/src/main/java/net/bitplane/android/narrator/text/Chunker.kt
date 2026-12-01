package net.bitplane.android.narrator.text

/**
 * Splits cleaned text into pieces to translate and speak one at a time: at sentence ends, then
 * clause punctuation, then spaces. Small pieces keep the engine's sentence under its 512-phoneme
 * limit and let a stop request take effect quickly.
 */
object Chunker {
    /** The translator gives up on a word longer than this. */
    const val MAX_WORD = 100

    private val sentenceEnd = Regex("(?<=[.!?])\\s+")
    private val clauseEnd = Regex("(?<=[,;:])\\s+")

    fun chunks(text: String, max: Int = 200): List<String> =
        text.split(sentenceEnd).flatMap { sentence ->
            if (sentence.length <= max) pack(sentence, max) else sentence.split(clauseEnd).flatMap { pack(it, max) }
        }.filter { it.isNotBlank() }

    /** Greedily packs words into pieces of at most [max] characters, breaking overlong words. */
    private fun pack(text: String, max: Int): List<String> {
        val words = text.split(' ').filter { it.isNotEmpty() }.flatMap { it.chunked(MAX_WORD) }
        val pieces = mutableListOf<String>()
        val piece = StringBuilder()
        for (word in words) {
            if (piece.isNotEmpty() && piece.length + 1 + word.length > max) {
                pieces += piece.toString()
                piece.clear()
            }
            if (piece.isNotEmpty()) piece.append(' ')
            piece.append(word)
        }
        if (piece.isNotEmpty()) pieces += piece.toString()
        return pieces
    }

    /** Splits [text] at the space nearest its middle, or null if it's one word. */
    fun halve(text: String): Pair<String, String>? {
        val middle = text.length / 2
        val before = text.lastIndexOf(' ', middle)
        val after = text.indexOf(' ', middle)
        val at = when {
            before < 0 && after < 0 -> return null
            before < 0 -> after
            after < 0 -> before
            middle - before <= after - middle -> before
            else -> after
        }
        return text.substring(0, at) to text.substring(at + 1)
    }
}
