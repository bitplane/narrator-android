package net.bitplane.android.narrator

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The launcher screen, and the one Android's text-to-speech settings open for this engine: the
 * voice settings, a box to hear them through Android's default engine, and Android's own settings
 * that apply: the default engine, speech rate and pitch.
 */
class SettingsActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null

    /** Bumped on each connection, so a late callback from a shut-down one is ignored. */
    private var generation = 0
    private var engine by mutableStateOf<Engine>(Engine.Connecting)
    private var speaking by mutableStateOf(false)

    /** Android's speech rate and pitch, percentages of normal, as last read. */
    private var androidRate by mutableIntStateOf(100)
    private var androidPitch by mutableIntStateOf(100)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val now = LocalTime.now().format(DateTimeFormatter.ofPattern("h:mma", Locale.US)).lowercase(Locale.US)
        val today = LocalDate.now().toString()
        setContent {
            MaterialTheme(colorScheme = Workbench) {
                // The example until something is typed; it only claims to be the narrator when it will be.
                var typed by rememberSaveable { mutableStateOf<String?>(null) }
                val ours = (engine as? Engine.Ready)?.ours == true
                val text = typed ?: stringResource(if (ours) R.string.try_text_ours else R.string.try_text, now, today)
                var settings by remember { mutableStateOf(VoiceSettings.load(this)) }
                SettingsScreen(
                    text = text,
                    onText = { typed = it },
                    engine = engine,
                    speaking = speaking,
                    onSpeak = { speak(text) },
                    onStop = { tts?.stop() },
                    settings = settings,
                    onSettings = {
                        settings = it
                        it.save(this)
                    },
                    androidRate = androidRate,
                    androidPitch = androidPitch,
                    onTtsSettings = ::openTtsSettings,
                )
            }
        }
    }

    // Connected and read while visible, so coming back from Android's settings finds the changes.
    override fun onStart() {
        super.onStart()
        androidRate = Settings.Secure.getInt(contentResolver, Settings.Secure.TTS_DEFAULT_RATE, 100)
        androidPitch = Settings.Secure.getInt(contentResolver, Settings.Secure.TTS_DEFAULT_PITCH, 100)
        val connection = ++generation
        engine = Engine.Connecting
        tts = TextToSpeech(this) { status -> if (connection == generation) connected(status) }
    }

    override fun onStop() {
        ++generation
        tts?.shutdown()
        tts = null
        speaking = false
        super.onStop()
    }

    private fun connected(status: Int) {
        val tts = tts ?: return
        if (status != TextToSpeech.SUCCESS) {
            engine = Engine.None
            return
        }
        val name = tts.defaultEngine
        engine = Engine.Ready(tts.engines.firstOrNull { it.name == name }?.label ?: name, name == packageName)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = runOnUiThread { speaking = true }
            override fun onDone(utteranceId: String?) = runOnUiThread { speaking = false }
            override fun onStop(utteranceId: String?, interrupted: Boolean) = runOnUiThread { speaking = false }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = runOnUiThread { speaking = false }
        })
    }

    private fun speak(text: String) {
        val tts = tts ?: return
        // Setting the language fetches the default voice afresh: for this engine, the settings voice.
        if ((engine as? Engine.Ready)?.ours == true) tts.language = Locale.US
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "try")
    }

    private fun openTtsSettings() {
        try {
            startActivity(Intent("com.android.settings.TTS_SETTINGS"))
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }
}

/** Android's default text-to-speech engine, as this screen last found it. */
sealed interface Engine {
    data object Connecting : Engine

    data object None : Engine

    data class Ready(val label: String, val ours: Boolean) : Engine
}

// Workbench's colours, which the icon uses too.
private val WorkbenchBlue = Color(0xFF0055AA)
private val WorkbenchBlack = Color(0xFF000022)
private val WorkbenchOrange = Color(0xFFFF8800)
private val DeepBlue = Color(0xFF003F80)
private val PaleBlue = Color(0xFFD6E4F2)

private val Workbench = darkColorScheme(
    primary = WorkbenchOrange,
    onPrimary = WorkbenchBlack,
    secondaryContainer = WorkbenchOrange,
    onSecondaryContainer = WorkbenchBlack,
    background = WorkbenchBlue,
    onBackground = Color.White,
    surface = WorkbenchBlue,
    onSurface = Color.White,
    onSurfaceVariant = PaleBlue,
    surfaceContainerHighest = DeepBlue,
    outline = Color.White,
    outlineVariant = PaleBlue,
)

@Composable
private fun SettingsScreen(
    text: String,
    onText: (String) -> Unit,
    engine: Engine,
    speaking: Boolean,
    onSpeak: () -> Unit,
    onStop: () -> Unit,
    settings: VoiceSettings,
    onSettings: (VoiceSettings) -> Unit,
    androidRate: Int,
    androidPitch: Int,
    onTtsSettings: () -> Unit,
) {
    // A Surface, not just a background, so plain Text takes the scheme's white rather than black.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = FontFamily.Monospace,
            )
            // Looks like a switch, but Android decides the default engine: tapping it goes there.
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(engine is Engine.Ready && engine.ours, role = Role.Switch) { onTtsSettings() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.default_engine))
                    Text(
                        when (engine) {
                            Engine.Connecting -> stringResource(R.string.engine_connecting)
                            Engine.None -> stringResource(R.string.engine_none)
                            is Engine.Ready ->
                                if (engine.ours) stringResource(R.string.engine_ours)
                                else stringResource(R.string.engine_other, engine.label)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = engine is Engine.Ready && engine.ours, onCheckedChange = null)
            }
            OutlinedTextField(
                value = text,
                onValueChange = onText,
                label = { Text(stringResource(R.string.try_label)) },
                minLines = 3,
                colors = OutlinedTextFieldDefaults.colors(focusedLabelColor = Color.White, cursorColor = Color.White),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onSpeak, enabled = engine is Engine.Ready && text.isNotBlank()) {
                    Text(stringResource(R.string.speak))
                }
                OutlinedButton(onClick = onStop, enabled = speaking, colors = whiteOutlined()) {
                    Text(stringResource(R.string.stop))
                }
            }

            Heading(stringResource(R.string.voice_heading))
            Choice(stringResource(R.string.male), stringResource(R.string.female), settings.female) {
                onSettings(settings.copy(female = it))
            }
            Choice(stringResource(R.string.natural), stringResource(R.string.robotic), settings.robotic) {
                onSettings(settings.copy(robotic = it))
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(settings.readAsWords, role = Role.Switch) {
                        onSettings(settings.copy(readAsWords = it))
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.read_as_words), Modifier.weight(1f))
                Switch(checked = settings.readAsWords, onCheckedChange = null)
            }
            Text(
                stringResource(R.string.read_as_words_off),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = { onSettings(VoiceSettings()) },
                enabled = settings != VoiceSettings(),
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
            ) { Text(stringResource(R.string.reset)) }

            Heading(stringResource(R.string.speed_heading))
            Reading(stringResource(R.string.rate), rateValue(androidRate), onTtsSettings)
            Reading(stringResource(R.string.pitch), pitchValue(androidPitch), onTtsSettings)
            Text(
                stringResource(R.string.speed_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** White on blue: the default outlined button's orange text is too faint there. */
@Composable
private fun whiteOutlined() = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)

@Composable
private fun Heading(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))

/** Two choices side by side; [chosen] is true when the second is the chosen one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Choice(first: String, second: String, chosen: Boolean, onChoose: (Boolean) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf(first, second).forEachIndexed { index, label ->
            SegmentedButton(
                selected = chosen == (index == 1),
                onClick = { onChoose(index == 1) },
                shape = SegmentedButtonDefaults.itemShape(index, 2),
            ) { Text(label) }
        }
    }
}

/** One of Android's settings as it stands, which tapping opens Android's settings to change. */
@Composable
private fun Reading(label: String, value: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
    ) {
        Text(label)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Android's percentage as a multiple: 150 is "1.5". */
private fun times(percent: Int): String = BigDecimal(percent).movePointLeft(2).stripTrailingZeros().toPlainString()

@Composable
private fun rateValue(androidRate: Int): String {
    val words = VoiceSettings.wordsPerMinute(androidRate).toInt()
    return if (words < VoiceSettings.MIN_RATE) {
        stringResource(R.string.rate_slowest, times(androidRate))
    } else {
        pluralStringResource(R.plurals.rate_value, words, times(androidRate), words)
    }
}

@Composable
private fun pitchValue(androidPitch: Int): String {
    val wanted = VoiceSettings.NORMAL_PITCH * androidPitch / 100
    val hz = VoiceSettings.pitch(androidPitch)
    val words = when {
        wanted < hz -> R.string.pitch_lowest
        wanted > hz -> R.string.pitch_highest
        else -> R.string.pitch_value
    }
    return stringResource(words, times(androidPitch), hz)
}
