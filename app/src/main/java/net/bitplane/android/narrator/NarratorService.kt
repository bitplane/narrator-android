package net.bitplane.android.narrator

import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService
import android.speech.tts.Voice
import android.util.Log
import net.bitplane.android.narrator.speech.NarratorParams
import net.bitplane.android.narrator.speech.ResourceDecoder
import net.bitplane.android.narrator.speech.SC

/** The engine Android's text-to-speech settings list. Requests arrive one at a time, on one thread. */
class NarratorService : TextToSpeechService() {
    private lateinit var speaker: Speaker

    @Volatile
    private var stopped = false

    override fun onCreate() {
        // Before super.onCreate(), which loads the default language.
        speaker = Speaker(ResourceDecoder.decode(assets.open("speech.iff").use { it.readBytes() }))
        super.onCreate()
    }

    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?): Int =
        NarratorVoice.languageStatus(lang, country)

    override fun onLoadLanguage(lang: String?, country: String?, variant: String?): Int =
        NarratorVoice.languageStatus(lang, country)

    override fun onGetLanguage(): Array<String> = arrayOf("eng", "USA", "")

    override fun onGetVoices(): List<Voice> = NarratorVoice.entries.map { it.toVoice() }

    override fun onIsValidVoiceName(voiceName: String?): Int =
        if (NarratorVoice.named(voiceName) != null) TextToSpeech.SUCCESS else TextToSpeech.ERROR

    override fun onLoadVoice(voiceName: String?): Int = onIsValidVoiceName(voiceName)

    override fun onGetDefaultVoiceNameFor(lang: String?, country: String?, variant: String?): String? =
        if (NarratorVoice.languageStatus(lang, country) >= TextToSpeech.LANG_AVAILABLE) NarratorVoice.DEFAULT.id else null

    override fun onStop() {
        stopped = true
    }

    override fun onSynthesizeText(request: SynthesisRequest, callback: SynthesisCallback) {
        stopped = false
        val voice = NarratorVoice.named(request.voiceName) ?: NarratorVoice.DEFAULT
        val params = NarratorParams(
            // Android's rate and pitch are percentages of normal; speech.device scales the same way.
            rate = (150 * request.speechRate / 100).coerceIn(40, 400),
            pitch = (110 * request.pitch / 100).coerceIn(65, 320),
            sex = voice.sex,
            mode = voice.mode,
        )
        val rate = Speaker.sampleRate(params.sampleFrequency)
        if (callback.start(rate, AudioFormat.ENCODING_PCM_16BIT, 1) != TextToSpeech.SUCCESS) return
        val max = callback.maxBufferSize
        val result = speaker.speak(request.charSequenceText ?: "", params, object : AudioOut {
            override fun audio(pcm: ByteArray, length: Int): Boolean {
                var at = 0
                while (at < length) {
                    val n = minOf(max, length - at)
                    if (callback.audioAvailable(pcm, at, n) != TextToSpeech.SUCCESS) return false
                    at += n
                }
                return true
            }

            override fun cancelled() = stopped
        })
        if (result == SC.OK || stopped) {
            callback.done()
        } else {
            Log.w(TAG, "synthesis failed: $result")
            callback.error(TextToSpeech.ERROR_SYNTHESIS)
        }
    }

    private companion object {
        const val TAG = "Narrator"
    }
}
