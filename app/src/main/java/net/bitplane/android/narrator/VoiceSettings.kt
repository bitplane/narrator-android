package net.bitplane.android.narrator

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import net.bitplane.android.narrator.speech.NarratorParams

/**
 * How the engine speaks when an app asks for the settings voice: the choices on the app's screen.
 * Speed and pitch are Android's own settings, applied to every voice; see [params].
 */
data class VoiceSettings(
    val female: Boolean = false,
    val robotic: Boolean = false,
    /** Numbers, money, dates and symbols as words; false reads as translator.library did. */
    val readAsWords: Boolean = true,
) {
    val voice: NarratorVoice get() = NarratorVoice.of(female, robotic)

    /**
     * The narrator's parameters for [voice] at Android's rate and pitch, percentages of normal:
     * normal is narrator.device's own 150 words a minute and 110 Hz. The narrator's speaking time
     * is inverse to its rate and its pitch scales with its setting, as Android's are defined.
     */
    fun params(voice: NarratorVoice = this.voice, androidRate: Int = 100, androidPitch: Int = 100) =
        NarratorParams(
            rate = rate(androidRate),
            pitch = pitch(androidPitch),
            sex = voice.sex,
            mode = voice.mode,
        )

    fun save(context: Context) = prefs(context).edit {
        putBoolean(FEMALE, female)
        putBoolean(ROBOTIC, robotic)
        putBoolean(READ_AS_WORDS, readAsWords)
    }

    companion object {
        // narrator.device's own limits and defaults.
        const val MIN_RATE = 40
        const val MAX_RATE = 400
        const val NORMAL_RATE = 150
        const val MIN_PITCH = 65
        const val MAX_PITCH = 320
        const val NORMAL_PITCH = 110

        private const val FEMALE = "female"
        private const val ROBOTIC = "robotic"
        private const val READ_AS_WORDS = "read_as_words"

        /** Words a minute Android's rate asks for, before the narrator's limits. */
        fun wordsPerMinute(androidRate: Int): Double = NORMAL_RATE * androidRate / 100.0

        /** The narrator's rate for Android's: past [MAX_RATE], [speedUp] makes up the rest. */
        fun rate(androidRate: Int): Int = wordsPerMinute(androidRate).toInt().coerceIn(MIN_RATE, MAX_RATE)

        /** How much faster than the narrator's fastest Android's rate asks for; 1 within its range. */
        fun speedUp(androidRate: Int): Double = maxOf(1.0, wordsPerMinute(androidRate) / MAX_RATE)

        fun pitch(androidPitch: Int): Int = (NORMAL_PITCH * androidPitch / 100).coerceIn(MIN_PITCH, MAX_PITCH)

        private fun prefs(context: Context): SharedPreferences =
            context.getSharedPreferences("voice", Context.MODE_PRIVATE)

        fun load(context: Context): VoiceSettings {
            val prefs = prefs(context)
            val defaults = VoiceSettings()
            return VoiceSettings(
                female = prefs.getBoolean(FEMALE, defaults.female),
                robotic = prefs.getBoolean(ROBOTIC, defaults.robotic),
                readAsWords = prefs.getBoolean(READ_AS_WORDS, defaults.readAsWords),
            )
        }
    }
}
