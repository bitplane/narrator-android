package net.bitplane.android.narrator

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale

/** The voices the engine offers: speech.device's male and female, natural and robotic. */
enum class NarratorVoice(val id: String, val sex: Int, val mode: Int) {
    MALE("en-us-x-narrator-male", sex = 0, mode = 0),
    FEMALE("en-us-x-narrator-female", sex = 1, mode = 0),
    MALE_ROBOTIC("en-us-x-narrator-male-robotic", sex = 0, mode = 1),
    FEMALE_ROBOTIC("en-us-x-narrator-female-robotic", sex = 1, mode = 1),
    ;

    fun toVoice(): Voice = voice(id)

    companion object {
        /**
         * The default voice: whichever one the app's screen has chosen, looked up each time it
         * speaks. Apps keep the voice name they were given when they set their language, so a
         * fixed default would ignore later changes on that screen until they set it again.
         */
        const val SETTINGS = "en-us-x-narrator"

        /** Every voice Android lists, the settings voice first. */
        fun voices(): List<Voice> = listOf(voice(SETTINGS)) + entries.map { it.toVoice() }

        fun isValid(name: String?): Boolean = name == SETTINGS || named(name) != null

        fun named(name: String?): NarratorVoice? = entries.firstOrNull { it.id == name }

        fun of(female: Boolean, robotic: Boolean): NarratorVoice = when {
            female && robotic -> FEMALE_ROBOTIC
            female -> FEMALE
            robotic -> MALE_ROBOTIC
            else -> MALE
        }

        private fun voice(id: String) =
            Voice(id, Locale.US, Voice.QUALITY_NORMAL, Voice.LATENCY_VERY_LOW, false, emptySet())

        /**
         * The translator's rules are English, and US English in their choices, so any English is
         * spoken; only US English claims the country. Android passes ISO 639-2/3166 alpha-3 codes.
         */
        fun languageStatus(language: String?, country: String?): Int = when {
            !language.equals("eng", ignoreCase = true) && !language.equals("en", ignoreCase = true) ->
                TextToSpeech.LANG_NOT_SUPPORTED
            country.equals("USA", ignoreCase = true) || country.equals("US", ignoreCase = true) ->
                TextToSpeech.LANG_COUNTRY_AVAILABLE
            else -> TextToSpeech.LANG_AVAILABLE
        }
    }
}
