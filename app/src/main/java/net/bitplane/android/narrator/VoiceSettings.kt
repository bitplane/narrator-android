package net.bitplane.android.narrator

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import net.bitplane.android.narrator.speech.NarratorParams

/**
 * How the engine speaks when an app asks for the settings voice: the choices on the app's screen.
 * Android's own speech rate and pitch are percentages applied on top of [rate] and [pitch].
 */
data class VoiceSettings(
    val female: Boolean = false,
    val robotic: Boolean = false,
    /** Baseline pitch in Hz. */
    val pitch: Int = DEFAULT_PITCH,
    /** Words per minute. */
    val rate: Int = DEFAULT_RATE,
    /** Numbers, money, dates and symbols as words; false reads as translator.library did. */
    val readAsWords: Boolean = true,
) {
    val voice: NarratorVoice get() = NarratorVoice.of(female, robotic)

    /** The narrator's parameters for [voice], scaled by Android's rate and pitch percentages. */
    fun params(voice: NarratorVoice = this.voice, androidRate: Int = 100, androidPitch: Int = 100) =
        NarratorParams(
            rate = (rate * androidRate / 100).coerceIn(MIN_RATE, MAX_RATE),
            pitch = (pitch * androidPitch / 100).coerceIn(MIN_PITCH, MAX_PITCH),
            sex = voice.sex,
            mode = voice.mode,
        )

    fun save(context: Context) = prefs(context).edit {
        putBoolean(FEMALE, female)
        putBoolean(ROBOTIC, robotic)
        putInt(PITCH, pitch)
        putInt(RATE, rate)
        putBoolean(READ_AS_WORDS, readAsWords)
    }

    companion object {
        // narrator.device's own limits and defaults.
        const val MIN_RATE = 40
        const val MAX_RATE = 400
        const val DEFAULT_RATE = 150
        const val MIN_PITCH = 65
        const val MAX_PITCH = 320
        const val DEFAULT_PITCH = 110

        private const val FEMALE = "female"
        private const val ROBOTIC = "robotic"
        private const val PITCH = "pitch"
        private const val RATE = "rate"
        private const val READ_AS_WORDS = "read_as_words"

        private fun prefs(context: Context): SharedPreferences =
            context.getSharedPreferences("voice", Context.MODE_PRIVATE)

        fun load(context: Context): VoiceSettings {
            val prefs = prefs(context)
            val defaults = VoiceSettings()
            return VoiceSettings(
                female = prefs.getBoolean(FEMALE, defaults.female),
                robotic = prefs.getBoolean(ROBOTIC, defaults.robotic),
                pitch = prefs.getInt(PITCH, defaults.pitch).coerceIn(MIN_PITCH, MAX_PITCH),
                rate = prefs.getInt(RATE, defaults.rate).coerceIn(MIN_RATE, MAX_RATE),
                readAsWords = prefs.getBoolean(READ_AS_WORDS, defaults.readAsWords),
            )
        }
    }
}
