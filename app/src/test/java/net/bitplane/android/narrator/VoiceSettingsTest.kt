package net.bitplane.android.narrator

import net.bitplane.android.narrator.speech.NarratorParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSettingsTest {
    @Test
    fun `defaults are narrator device's own`() = assertEquals(NarratorParams(), VoiceSettings().params())

    @Test
    fun `picks the voice for each choice`() {
        assertEquals(NarratorVoice.MALE, VoiceSettings().voice)
        assertEquals(NarratorVoice.FEMALE, VoiceSettings(female = true).voice)
        assertEquals(NarratorVoice.MALE_ROBOTIC, VoiceSettings(robotic = true).voice)
        assertEquals(NarratorVoice.FEMALE_ROBOTIC, VoiceSettings(female = true, robotic = true).voice)
    }

    @Test
    fun `scales by Android's rate and pitch`() {
        val params = VoiceSettings(pitch = 200, rate = 100).params(androidRate = 150, androidPitch = 50)
        assertEquals(150, params.rate)
        assertEquals(100, params.pitch)
    }

    @Test
    fun `keeps within the narrator's limits`() {
        val high = VoiceSettings(pitch = 300, rate = 300).params(androidRate = 600, androidPitch = 600)
        assertEquals(VoiceSettings.MAX_RATE, high.rate)
        assertEquals(VoiceSettings.MAX_PITCH, high.pitch)
        val low = VoiceSettings(pitch = 70, rate = 50).params(androidRate = 10, androidPitch = 10)
        assertEquals(VoiceSettings.MIN_RATE, low.rate)
        assertEquals(VoiceSettings.MIN_PITCH, low.pitch)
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
