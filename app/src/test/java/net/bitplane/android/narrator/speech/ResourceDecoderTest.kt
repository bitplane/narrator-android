package net.bitplane.android.narrator.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Test
import kotlin.random.Random

class ResourceDecoderTest {
    private val bytes = Golden.asset("speech.iff")

    @Test
    fun `decodes the bundled free voice`() {
        val resource = ResourceDecoder.decode(bytes)
        assertNotNull(resource.translator)
        val voice = resource.voice!!
        assertEquals(112, voice.count)
        assertEquals("Public domain", resource.metadata.voiceLicense)
        assertEquals("Public domain; US Government work", resource.metadata.translatorLicense)
    }

    @Test
    fun `rejects every truncation`() {
        for (length in 0 until bytes.size) {
            assertThrows(ResourceException::class.java) { ResourceDecoder.decode(bytes.copyOf(length)) }
        }
    }

    /** Corrupt input may decode or be rejected, but never with anything but ResourceException. */
    @Test
    fun `survives corrupted bytes`() {
        val random = Random(1)
        repeat(20_000) {
            val mutated = bytes.copyOf()
            repeat(1 + random.nextInt(4)) { mutated[random.nextInt(mutated.size)] = random.nextInt(256).toByte() }
            try {
                ResourceDecoder.decode(mutated)
            } catch (_: ResourceException) {
            }
        }
    }
}
