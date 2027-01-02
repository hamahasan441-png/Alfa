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
import androidx.compose.ui.semantics.clearAndSetSemantics

internal enum class Screen { CHAT, SETTINGS, CONNECT, FILES, NOTEBOOK, GITHUB, FLOWS, EXAM, SKILLS, SERVERS, PHONE, TRADING, LOCAL_AI }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val desk = Desk.of(this)
        if (savedInstanceState == null) opened(intent)
        setContent {
            val dark = when (desk.choices.look) {
                Look.SYSTEM -> isSystemInDarkTheme()
                Look.LIGHT -> false
                Look.DARK -> true
            }
            LaunchedEffect(dark) {
                val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(bars, bars)
            }
            AlfaTheme(dark, desk.lang) { Alfa(desk) }
        }
    }
    override fun onNewIntent(intent: android.content.Intent) { super.onNewIntent(intent); opened(intent) }
    /** A notice leads back to the chat it is about. */
    private fun opened(intent: android.content.Intent?) {
        intent?.let { receive(this, Desk.of(this), it) }
        intent?.getStringExtra("chat")?.takeIf { it.isNotEmpty() }?.let { Desk.of(this).go(it) }
    }
    override fun onStart() { super.onStart(); Working.visible = true }
    override fun onStop() { super.onStop(); Working.visible = false; Desk.of(this).keepDraft() }
}

@Composable
internal fun Alfa(desk: Desk) {
    // The way back: the chat is always at the bottom.
    var path by rememberSaveable { mutableStateOf(listOf(Screen.CHAT)) }
    val go = { s: Screen -> path = if (s == Screen.CHAT) listOf(s) else path - s + s }
    val back = { path = path.dropLast(1).ifEmpty { listOf(Screen.CHAT) } }
    BackHandler(path.size > 1, back)
    Box(Modifier.fillMaxSize().background(palette.ground)) {
        val screen = path.last()
        // Everything was replaced: no screen keeps what it showed before.
        key(desk.epoch) {
            val kept = rememberSaveableStateHolder()
            val over = remember { Over() }
            var localQuestion by remember { mutableStateOf("") }
            LaunchedEffect(screen) { if (screen != Screen.LOCAL_AI) localQuestion = "" }
            kept.SaveableStateProvider(screen) { CompositionLocalProvider(LocalOver provides over, LocalReading provides desk.reading, LocalPen provides desk.pen) { Box(if (over.look == null) Modifier else Modifier.clearAndSetSemantics { }) {
                when (screen) {
                    Screen.CHAT -> ChatScreen(desk, go)
                    Screen.SETTINGS -> SettingsScreen(desk, go, back)
                    Screen.CONNECT -> ConnectScreen(desk, back)
                    Screen.FILES -> FilesScreen(desk, go, back)
                    Screen.NOTEBOOK -> Notebook(back)
                    Screen.GITHUB -> GitHubScreen(desk, go, back)
                    Screen.FLOWS -> FlowsScreen(desk, go, back)
                    Screen.EXAM -> ExamScreen(desk, back)
                    Screen.SKILLS -> SkillsScreen(desk, go, back)
                    Screen.TRADING -> TradingScreen(desk, back, { desk.new(text = it); go(Screen.CHAT) }) { localQuestion = it; go(Screen.LOCAL_AI) }
                    Screen.LOCAL_AI -> LocalModelScreen(desk, localQuestion, back) { go(Screen.CHAT) }
                    Screen.PHONE -> PhoneScreen(desk, go, back)
                    Screen.SERVERS -> ServersScreen(desk, back)
                }
            } } }
            over.look?.let { Viewer(it.files, it.start, it.onUse) { over.look = null } }
        }
        BackupNews(desk)
    }
}
