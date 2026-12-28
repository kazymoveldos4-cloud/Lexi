package kz.lexi.app.navigation

import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.net.URI
import kz.lexi.app.R
import kz.lexi.core.designsystem.*
import kz.lexi.core.model.Language

internal val libraryAccent: Color @Composable get() = LocalCompanion.current.type.accent

@Composable
internal fun LibraryHeader(title: String, back: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(back, Modifier.background(Adaptive.panel, CircleShape).semantics { contentDescription = "Артқа" }) {
            Text("‹", style = LexiType.display.copy(fontSize = 32.sp))
        }
        Spacer(Modifier.weight(1f))
        actions()
    }
    Spacer(Modifier.height(16.dp))
    Text(title, Modifier.semantics { heading() }, style = LexiType.display.copy(fontSize = 29.sp, lineHeight = 36.sp))
}

@Composable
internal fun LibraryQuery(query: String, change: (String) -> Unit) {
    val bg = Adaptive.panel
    TextField(query, change, Modifier.fillMaxWidth().semantics { contentDescription = "Сөзді іздеу" },
        singleLine = true, shape = RoundedCornerShape(18.dp), textStyle = LexiType.input,
        placeholder = { Text("Сөзді іздеу", style = LexiType.input) },
        leadingIcon = { Icon(painterResource(R.drawable.library_lookup), null, tint = Adaptive.supporting) },
        trailingIcon = if (query.isEmpty()) null else ({
            IconButton({ change("") }, Modifier.semantics { contentDescription = "Тазарту" }) { Text("×", style = LexiType.section) }
        }), colors = TextFieldDefaults.colors(focusedContainerColor = bg, unfocusedContainerColor = bg,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
}

@Composable
internal fun WordRow(text: String, translation: String?, language: Language, audio: URI? = null, open: () -> Unit) {
    Panel(72, radius = 18, click = open) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(text, style = LexiType.section.copy(fontSize = 19.sp))
                if (!translation.isNullOrBlank()) Text(translation, style = LexiType.body, color = Adaptive.supporting)
            }
            Speak(text, language, audio)
        }
    }
}

@Composable
internal fun WordCard(text: String, translation: String?, language: Language, transcription: String? = null,
    part: String? = null, example: String? = null, definition: String? = null, audio: URI? = null) {
    Panel(156, radius = 24) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = LexiType.display.copy(fontSize = 38.sp, lineHeight = 46.sp))
            Speak(text, language, audio)
        }
        val meta = listOfNotNull(transcription, part).filter { it.isNotBlank() }.joinToString(" · ")
        if (meta.isNotEmpty()) Text(meta, style = LexiType.input, color = Adaptive.supporting)
        if (!translation.isNullOrBlank()) Text(translation, Modifier.padding(top = 10.dp),
            style = LexiType.section.copy(fontSize = 22.sp), color = libraryAccent)
    }
    if (!example.isNullOrBlank()) {
        Text("Мысал", style = LexiType.section)
        Panel(112) { Text(example, style = LexiType.button) }
    }
    if (!definition.isNullOrBlank()) Panel(64) { Text(definition, style = LexiType.body) }
}

@Composable
internal fun SaveWordButton(enabled: Boolean, busy: Boolean, save: () -> Unit) {
    Button(save, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = enabled && !busy,
        colors = ButtonDefaults.buttonColors(containerColor = libraryAccent, contentColor = Color.White)) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp))
        else Icon(painterResource(R.drawable.library_bookmark), null)
        Spacer(Modifier.width(12.dp))
        Text("Сөзді сақтау", style = LexiType.button)
    }
}

@Composable
internal fun LibraryDetail(back: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
        val viewport = maxHeight
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = viewport)
            .padding(horizontal = 24.dp).padding(top = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            LibraryHeader("Сөз туралы", back)
            content()
        }
    }
}

// Create one voice engine lazily for the visible library screen, never one per list item.
private val LocalSpeaker = staticCompositionLocalOf<WordSpeaker?> { null }

@Composable
internal fun SpokenPage(content: @Composable () -> Unit) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val speaker = remember(context, lifecycle) { WordSpeaker(context) }
    DisposableEffect(speaker) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) speaker.stop() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); speaker.release() }
    }
    CompositionLocalProvider(LocalSpeaker provides speaker, content = content)
}

@Composable
private fun Speak(text: String, language: Language, audio: URI?) {
    val speaker = LocalSpeaker.current
    IconButton({ speaker?.play(text, language.code, audio) }) {
        Icon(painterResource(R.drawable.library_sound), "Тыңдау · $text", tint = libraryAccent)
    }
}

private class WordSpeaker(private val context: android.content.Context) {
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: (() -> Unit)? = null
    private var player: MediaPlayer? = null
    private var ticket = 0

    fun stop() {
        ticket++
        pending = null
        player?.release()
        player = null
        tts?.stop()
    }

    fun release() {
        stop()
        tts?.shutdown()
        tts = null
    }

    fun play(text: String, language: String, audio: URI?) {
        stop()
        val id = ticket
        fun unavailable() {
            if (id == ticket) Toast.makeText(context, "Бұл тілдің дауыс пакеті қолжетімсіз. Құрылғының тіл баптауларын тексеріңіз.", Toast.LENGTH_LONG).show()
        }
        fun speak() {
            val engine = tts ?: return
            val voice = engine.voices.orEmpty().filter { it.locale.language == language &&
                !it.isNetworkConnectionRequired && "notInstalled" !in it.features.orEmpty() }.maxByOrNull { it.quality }
            if (!ready || voice == null || engine.setVoice(voice) != TextToSpeech.SUCCESS ||
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id.toString()) != TextToSpeech.SUCCESS) unavailable()
        }
        fun local() {
            if (ticket != id) return
            player?.release()
            player = null
            if (ready) speak() else {
                pending = ::speak
                if (tts == null) tts = TextToSpeech(context) { status ->
                    main.post {
                        if (tts != null) {
                            ready = status == TextToSpeech.SUCCESS
                            pending?.invoke()
                            pending = null
                            if (!ready) { tts?.shutdown(); tts = null }
                        }
                    }
                }
            }
        }
        if (audio == null || audio.scheme != "https" || audio.host != "api.dictionaryapi.dev" ||
            audio.port !in setOf(-1, 443) || audio.userInfo != null || audio.query != null || audio.fragment != null) {
            local()
            return
        }
        try {
            val media = MediaPlayer()
            player = media
            media.setOnErrorListener { _, _, _ -> local(); true }
            media.setOnCompletionListener { if (id == ticket) stop() }
            media.setOnPreparedListener { if (player === it) it.start() }
            media.setDataSource(context, android.net.Uri.parse(audio.toASCIIString()),
                mapOf("android-allow-cross-domain-redirect" to "0"))
            media.prepareAsync()
            main.postDelayed({ if (player === media && !media.isPlaying) local() }, 3500)
        } catch (_: Exception) { local() }
    }
}
