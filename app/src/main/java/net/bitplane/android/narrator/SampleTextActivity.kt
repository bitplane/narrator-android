package net.bitplane.android.narrator

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech

/** The sentence Android's settings play to demonstrate the engine. */
class SampleTextActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(
            TextToSpeech.LANG_AVAILABLE,
            Intent().putExtra("sampleText", getString(R.string.sample_text)),
        )
        finish()
    }
}
