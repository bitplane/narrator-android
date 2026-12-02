package net.bitplane.android.narrator

import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService
import android.speech.tts.Voice
import android.util.Log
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

    override fun onGetVoices(): List<Voice> = NarratorVoice.voices()

    override fun onIsValidVoiceName(voiceName: String?): Int =
        if (NarratorVoice.isValid(voiceName)) TextToSpeech.SUCCESS else TextToSpeech.ERROR

    override fun onLoadVoice(voiceName: String?): Int = onIsValidVoiceName(voiceName)

    override fun onGetDefaultVoiceNameFor(lang: String?, country: String?, variant: String?): String? =
        if (NarratorVoice.languageStatus(lang, country) >= TextToSpeech.LANG_AVAILABLE) NarratorVoice.SETTINGS else null

    override fun onStop() {
        stopped = true
    }

    override fun onSynthesizeText(request: SynthesisRequest, callback: SynthesisCallback) {
        stopped = false
        // Read each time: the app's screen may have changed them since the last request.
        val settings = VoiceSettings.load(this)
        val voice = NarratorVoice.named(request.voiceName) ?: settings.voice
        // Android's rate and pitch are percentages of narrator.device's normal; see VoiceSettings.
        val params = settings.params(voice, request.speechRate, request.pitch)
        val rate = Speaker.sampleRate(params.sampleFrequency)
        if (callback.start(rate, AudioFormat.ENCODING_PCM_16BIT, 1) != TextToSpeech.SUCCESS) return
        val max = callback.maxBufferSize
        val android = object : AudioOut {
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
        }
        // Faster than the narrator goes: its fastest, sped up the rest of the way.
        val speedUp = VoiceSettings.speedUp(request.speechRate)
        val stretch = if (speedUp > 1.0) TimeStretch(speedUp, android) else null
        val text = request.charSequenceText ?: ""
        var result = speaker.speak(text, params, settings.readAsWords, stretch ?: android)
        if (result == SC.OK && stretch != null && !stretch.finish()) result = SC.ERR_OUTPUT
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
