package net.bitplane.android.narrator

import net.bitplane.android.narrator.speech.NarratorParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSettingsTest {
    @Test
    fun `Android's normal is narrator device's own`() = assertEquals(NarratorParams(), VoiceSettings().params())

    @Test
    fun `picks the voice for each choice`() {
        assertEquals(NarratorVoice.MALE, VoiceSettings().voice)
        assertEquals(NarratorVoice.FEMALE, VoiceSettings(female = true).voice)
        assertEquals(NarratorVoice.MALE_ROBOTIC, VoiceSettings(robotic = true).voice)
        assertEquals(NarratorVoice.FEMALE_ROBOTIC, VoiceSettings(female = true, robotic = true).voice)
    }

    @Test
    fun `scales by Android's rate and pitch`() {
        val params = VoiceSettings().params(androidRate = 150, androidPitch = 50)
        assertEquals(225, params.rate)
        // Half of 110 Hz is below the narrator's lowest.
        assertEquals(VoiceSettings.MIN_PITCH, params.pitch)
        assertEquals(220, VoiceSettings().params(androidPitch = 200).pitch)
    }

    @Test
    fun `keeps within the narrator's limits`() {
        val high = VoiceSettings().params(androidRate = 600, androidPitch = 400)
        assertEquals(VoiceSettings.MAX_RATE, high.rate)
        assertEquals(VoiceSettings.MAX_PITCH, high.pitch)
        val low = VoiceSettings().params(androidRate = 10, androidPitch = 25)
        assertEquals(VoiceSettings.MIN_RATE, low.rate)
        assertEquals(VoiceSettings.MIN_PITCH, low.pitch)
    }

    @Test
    fun `speeds up only past the narrator's fastest`() {
        assertEquals(1.0, VoiceSettings.speedUp(100), 0.0)
        assertEquals(1.0, VoiceSettings.speedUp(250), 0.0)
        assertEquals(1.0, VoiceSettings.speedUp(10), 0.0)
        // 6x is 900 words a minute: the narrator's 400, sped up 2.25 times.
        assertEquals(2.25, VoiceSettings.speedUp(600), 1e-9)
        assertEquals(400 * 2.25, VoiceSettings.wordsPerMinute(600), 1e-9)
    }

    @Test
    fun `a voice an app picked overrides the setting`() {
        val params = VoiceSettings(female = true).params(NarratorVoice.MALE_ROBOTIC)
        assertEquals(0, params.sex)
        assertEquals(1, params.mode)
    }

    @Test
    fun `the settings voice is valid but not a fixed voice`() {
        assertTrue(NarratorVoice.isValid(NarratorVoice.SETTINGS))
        assertNull(NarratorVoice.named(NarratorVoice.SETTINGS))
        assertTrue(NarratorVoice.entries.all { NarratorVoice.isValid(it.id) })
    }
}
