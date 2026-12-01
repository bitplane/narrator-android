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

    fun toVoice(): Voice = Voice(id, Locale.US, Voice.QUALITY_NORMAL, Voice.LATENCY_VERY_LOW, false, emptySet())

    companion object {
        val DEFAULT = MALE

        fun named(name: String?): NarratorVoice? = entries.firstOrNull { it.id == name }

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
