package kz.lexi.feature.profile

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.window.Dialog
import java.time.LocalTime
import kz.lexi.core.designsystem.*
import kz.lexi.core.model.*

@Composable
private fun Sheet(title: String, busy: Boolean, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = { if (!busy) close() }) {
        Surface(shape = LexiShapes.large, color = LexiColors.Canvas) {
            Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = LexiType.button)
                content()
                TextButton(close, enabled = !busy) { Text("Бас тарту") }
            }
        }
    }
}

@Composable
private fun RowLink(label: String, value: String, enabled: Boolean, lilac: Boolean = false, click: () -> Unit) {
    Surface(onClick = click, enabled = enabled, shape = LexiShapes.card,
        color = if (lilac) LexiColors.Lilac else LexiColors.White) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = LexiType.button)
                if (value.isNotEmpty()) Text(value, style = LexiType.body)
            }
            Text("›", style = LexiType.heading)
        }
    }
}

@Composable
fun ProfileContent(state: ProfileUiState, study: String, offline: Boolean, error: String?,
                   send: (ProfileUiAction) -> Unit, settings: () -> Unit) {
    var edit by rememberSaveable(state.savedVersion) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Менің профилім", Modifier.semantics { heading() }, style = LexiType.heading)
        if (offline) Text("Офлайн режим")
        if (state.loading) LexiLoadingState()
        if (error != null && !edit) LexiErrorState(error, { send(ProfileUiAction.Retry) })
        state.profile?.let { profile ->
            Surface(shape = LexiShapes.hero, color = LexiColors.Lilac) {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(profile.displayName, style = LexiType.heading)
                            Text(study, style = LexiType.label)
                        }
                        LexiAnimatedSticker(Sticker.Owl, StickerMotion.Bounce, size = 96.dp, description = null)
                    }
                    state.totalXp?.let { Text("$it XP", style = LexiType.heading) }
                    TextButton({ edit = true }, enabled = !state.saving) { Text("Атымды өзгерту") }
                }
            }
            if (state.streak != null && state.wordCount != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LexiMetric("${state.streak} күн", "Үздіксіз оқу", LexiColors.Peach, Modifier.weight(1f))
                    LexiMetric("${state.wordCount} сөз", "Сөздік қоры", LexiColors.Sky, Modifier.weight(1f))
                }
            }
            Surface(shape = LexiShapes.large, color = LexiColors.Lime) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Жетістіктер", style = LexiType.button)
                        Text("Топтама кейін қосылады.")
                    }
                    LexiSticker(Sticker.Star, size = 76.dp, description = null)
                }
            }
            if (edit) Sheet("Атымды өзгерту", state.saving, { edit = false }) {
                var name by rememberSaveable { mutableStateOf(profile.displayName) }
                val valid = name.isNotBlank() && name.trim().let { it.codePointCount(0, it.length) <= 80 }
                LexiTextField(name, { name = it }, "Аты-жөнім", enabled = !state.saving,
                    errorMessage = if (!valid) "1–80 таңба енгізіңіз" else error)
                LexiPrimaryButton("Сақтау", { send(ProfileUiAction.Rename(name)) },
                    enabled = valid && !state.saving, loading = state.saving)
            }
        }
        RowLink("Баптаулар", "", !state.saving, click = settings)
    }
}

private enum class Editor { LANGUAGE, GOAL, TIME, ZONE, TARGET, LOGOUT }

@Composable
fun SettingsContent(state: ProfileUiState, study: Language, name: (Language) -> String, offline: Boolean,
                    error: String?, send: (ProfileUiAction) -> Unit, back: () -> Unit, logout: () -> Unit) {
    var editor by rememberSaveable(state.savedVersion) { mutableStateOf<Editor?>(null) }
    var more by rememberSaveable { mutableStateOf(false) }
    val enabled = !state.saving
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(back, enabled = enabled) { Text("‹  Профиль") }
        Text("Баптаулар", Modifier.semantics { heading() }, style = LexiType.heading)
        if (offline) Text("Офлайн режим")
        if (state.loading) LexiLoadingState()
        if (state.saving) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error != null && editor == null) LexiErrorState(error, { send(ProfileUiAction.Retry) })
        state.settings?.let { prefs ->
            val time = prefs.reminderTime
            RowLink("Үйренетін тіл", name(study), enabled, true) { editor = Editor.LANGUAGE }
            RowLink("Күндік мақсат", "${prefs.dailyReviewGoal} жауап", enabled) { editor = Editor.GOAL }
            RowLink("Хабарландырулар", if (time == null) "Өшірулі" else "Уақыт сақталды", enabled) { editor = Editor.TIME }
            RowLink("Еске салу уақыты", time?.toString() ?: "Орнатылмаған", enabled) { editor = Editor.TIME }
            Text("Хабарландырулар әзірге жіберілмейді.", style = LexiType.label)
            Surface(shape = LexiShapes.large, color = LexiColors.Sky) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Аккаунт", style = LexiType.button)
                    Text(when (prefs.meta.syncStatus) {
                        SyncStatus.PENDING -> "Баптаулар жіберуді күтуде"
                        SyncStatus.CONFLICT -> "Баптауларда қайшылық бар"
                        else -> "Синхрондау әлі қосылмаған"
                    })
                    Text("Үйренетін тіл осы құрылғыда сақталады.", style = LexiType.caption)
                }
            }
            TextButton({ more = !more }) { Text(if (more) "Жасыру" else "Қосымша баптаулар") }
            AnimatedVisibility(more) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RowLink("Уақыт белдеуі", prefs.zoneId.id, enabled) { editor = Editor.ZONE }
                    RowLink("Аударма тілі", name(prefs.translationLanguage), enabled) { editor = Editor.TARGET }
                }
            }
            editor?.takeUnless { it == Editor.LOGOUT }?.let { page ->
                val title = when (page) {
                    Editor.LANGUAGE -> "Үйренетін тіл"
                    Editor.TARGET -> "Аударма тілі"
                    Editor.TIME -> "Еске салу уақыты"
                    Editor.ZONE -> "Уақыт белдеуі"
                    Editor.GOAL -> "Күндік мақсат"
                    Editor.LOGOUT -> "Аккаунттан шығасыз ба?"
                }
                Sheet(title, state.saving, { editor = null }) {
                    if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
                    when (page) {
                        Editor.LANGUAGE, Editor.TARGET -> {
                            val target = page == Editor.TARGET
                            (if (target) Language.entries else Language.studyLanguages).forEach { language ->
                                LexiChip(name(language), language == (if (target) prefs.translationLanguage else study), {
                                    send(if (target) ProfileUiAction.ChangeTranslation(language) else ProfileUiAction.Study(language))
                                }, Modifier.fillMaxWidth(), enabled)
                            }
                        }
                        Editor.LOGOUT -> Unit
                        else -> {
                            var input by rememberSaveable(page) { mutableStateOf(when (page) {
                                Editor.TIME -> time?.toString().orEmpty()
                                Editor.GOAL -> prefs.dailyReviewGoal.toString()
                                else -> prefs.zoneId.id
                            }) }
                            val parsed = runCatching { LocalTime.parse(input.trim()) }.getOrNull()
                            val goal = input.toIntOrNull()?.takeIf { it > 0 }
                            val invalid = when (page) {
                                Editor.TIME -> if (parsed == null) "HH:mm · ${prefs.zoneId.id}" else null
                                Editor.GOAL -> if (goal == null) "Оң бүтін сан енгізіңіз" else null
                                else -> null
                            }
                            LexiTextField(input, { input = it }, title, enabled = enabled, errorMessage = invalid)
                            LexiPrimaryButton("Сақтау", { send(when (page) {
                                Editor.TIME -> ProfileUiAction.UpdateReminder(parsed)
                                Editor.GOAL -> ProfileUiAction.UpdateGoal(checkNotNull(goal))
                                else -> ProfileUiAction.Zone(input)
                            }) }, enabled = enabled && invalid == null, loading = state.saving)
                            if (page == Editor.TIME) TextButton({ send(ProfileUiAction.UpdateReminder(null)) }, enabled = enabled) {
                                Text("Уақытты өшіру")
                            }
                        }
                    }
                }
            }
        }
        if (editor == Editor.LOGOUT) {
            Sheet("Аккаунттан шығасыз ба?", false, { editor = null }) {
                Text("Сөздік пен оқу тарихы құрылғыда қалады.")
                LexiPrimaryButton("Шығу", { editor = null; logout() })
            }
        }
        LexiPrimaryButton("Шығу", { editor = Editor.LOGOUT }, enabled = enabled)
    }
}
