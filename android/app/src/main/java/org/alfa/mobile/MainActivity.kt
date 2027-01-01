package org.alfa.mobile

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier

internal enum class Screen { CHAT, SETTINGS, FILES }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = getSharedPreferences("choices", MODE_PRIVATE)
        setContent {
            var choices by remember { mutableStateOf(Choices.read { store.getString(it, null) }) }
            val dark = when (choices.look) {
                Look.SYSTEM -> isSystemInDarkTheme()
                Look.LIGHT -> false
                Look.DARK -> true
            }
            LaunchedEffect(dark) {
                // The header is teal in both looks, so the status bar icons stay light.
                enableEdgeToEdge(
                    SystemBarStyle.dark(Color.TRANSPARENT),
                    SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                )
            }
            AlfaTheme(dark) {
                Alfa(choices) { next ->
                    choices = next
                    store.edit().apply { next.write { key, value -> putString(key, value) } }.apply()
                }
            }
        }
    }
}

@Composable
internal fun Alfa(choices: Choices, onChoices: (Choices) -> Unit) {
    var screen by rememberSaveable { mutableStateOf(Screen.CHAT) }
    var chat by rememberSaveable(stateSaver = ChatSaver) { mutableStateOf(Chat()) }
    var sample by rememberSaveable(stateSaver = SampleSaver) { mutableStateOf(Sample()) }
    val kept = rememberSaveableStateHolder()
    val back = { screen = Screen.CHAT }
    BackHandler(screen != Screen.CHAT, back)
    Box(Modifier.fillMaxSize().background(palette.ground)) {
        kept.SaveableStateProvider(screen) {
            when (screen) {
                Screen.CHAT -> ChatScreen(chat, { chat = it(chat) }, choices, onChoices) { screen = it }
                Screen.SETTINGS -> SettingsScreen(sample, { sample = it }, choices, onChoices, { chat = Chat() }, back)
                Screen.FILES -> Notebook(back)
            }
        }
    }
}
