package kz.lexi.feature.profile

import androidx.compose.ui.res.stringResource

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
    LexiBottomSheet({ if (!busy) close() }) {
        Surface(shape = LexiShapes.large, color = Adaptive.Canvas) {
            Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = LexiType.button)
                content()
                TextButton(close, enabled = !busy) { Text(stringResource(R.string.v4_account_content_cancel)) }
            }
        }
    }
}

@Composable
private fun RowLink(label: String, value: String, enabled: Boolean, lilac: Boolean = false, click: () -> Unit) {
    Surface(onClick = click, enabled = enabled, shape = LexiShapes.card,
        color = if (lilac) Adaptive.Lilac else Adaptive.White) {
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
                   send: (ProfileUiAction) -> Unit, settings: () -> Unit, picker: (() -> Unit)? = null, plan: (() -> Unit)? = null, rewards: @Composable () -> Unit = {}) {
    var edit by rememberSaveable(state.savedVersion) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.v4_account_content_profile), Modifier.semantics { heading() }, style = LexiType.heading)
        if (offline) Text(stringResource(R.string.v4_account_content_offline))
        rewards()
        if (state.loading) LexiLoadingState()
        if (error != null && !edit) LexiErrorState(error, { send(ProfileUiAction.Retry) })
        state.profile?.let { profile ->
            Surface(shape = LexiShapes.hero, color = Adaptive.Lilac) {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(profile.displayName, style = LexiType.heading)
                            Text(study, style = LexiType.label)
                        }
                        LexiMascot(LocalCompanion.current.type, Modifier.size(96.dp))
                    }
                    state.totalXp?.let { Text(stringResource(R.string.v4_account_content_xp, it), style = LexiType.heading) }
                    TextButton({ edit = true }, enabled = !state.saving) { Text(stringResource(R.string.v4_account_content_rename)) }
                }
            }
            plan?.let { RowLink(stringResource(R.string.edit_plan), study, !state.saving, click = it) }
            picker?.let { RowLink(stringResource(R.string.v4_account_content_appearance), LocalCompanion.current.type.name, !state.saving, click = it) }
            if (state.streak != null && state.wordCount != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LexiMetric(stringResource(R.string.v4_account_content_days, state.streak), stringResource(R.string.v4_account_content_streak), Adaptive.Peach, Modifier.weight(1f))
                    LexiMetric(stringResource(R.string.v4_account_content_words, state.wordCount), stringResource(R.string.v4_account_content_vocabulary), Adaptive.Sky, Modifier.weight(1f))
                }
            }
            Surface(shape = LexiShapes.large, color = Adaptive.Lime) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.v4_account_content_achievements), style = LexiType.button)
                        Text(stringResource(R.string.v4_account_content_coming))
                    }
                }
            }
            if (edit) Sheet(stringResource(R.string.v4_account_content_rename), state.saving, { edit = false }) {
                var name by rememberSaveable { mutableStateOf(profile.displayName) }
                val valid = name.isNotBlank() && name.trim().let { it.codePointCount(0, it.length) <= 80 }
                LexiTextField(name, { name = it }, stringResource(R.string.v4_account_content_name), enabled = !state.saving,
                    errorMessage = if (!valid) stringResource(R.string.v4_account_content_invalid) else error)
                LexiPrimaryButton(stringResource(R.string.v4_account_content_save), { send(ProfileUiAction.Rename(name)) },
                    enabled = valid && !state.saving, loading = state.saving)
            }
        }
        RowLink(stringResource(R.string.v4_account_content_settings), "", !state.saving, click = settings)
    }
}

private enum class Editor { LANGUAGE, GOAL, TIME, ZONE, TARGET, LOGOUT }

@Composable
fun SettingsContent(state: ProfileUiState, study: Language, name: @Composable (Language) -> String, offline: Boolean,
                    error: String?, send: (ProfileUiAction) -> Unit, back: () -> Unit, logout: () -> Unit, reminder: Boolean = false) {
    var editor by rememberSaveable(state.savedVersion) { mutableStateOf<Editor?>(if (reminder && state.savedVersion == 0) Editor.TIME else null) }
    var more by rememberSaveable { mutableStateOf(false) }
    val enabled = !state.saving
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(back, enabled = enabled) { Text(stringResource(R.string.v4_account_content_back)) }
        Text(stringResource(R.string.v4_account_content_settings), Modifier.semantics { heading() }, style = LexiType.heading)
        if (offline) Text(stringResource(R.string.v4_account_content_offline))
        if (state.loading) LexiLoadingState()
        if (state.saving) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error != null && editor == null) LexiErrorState(error, { send(ProfileUiAction.Retry) })
        state.settings?.let { prefs ->
            val time = prefs.reminderTime
            RowLink(stringResource(R.string.v4_account_content_study), name(study), enabled, true) { editor = Editor.LANGUAGE }
            RowLink(stringResource(R.string.v4_account_content_goal), stringResource(R.string.v4_account_content_reviews, prefs.dailyReviewGoal), enabled) { editor = Editor.GOAL }
            RowLink(stringResource(R.string.v4_account_content_notifications), if (time == null) stringResource(R.string.v4_account_content_off) else stringResource(R.string.v4_account_content_saved), enabled) { editor = Editor.TIME }
            RowLink(stringResource(R.string.v4_account_content_time), time?.toString() ?: stringResource(R.string.v4_account_content_unset), enabled) { editor = Editor.TIME }
            Text(stringResource(R.string.v4_account_content_inactive), style = LexiType.label)
            Surface(shape = LexiShapes.large, color = Adaptive.Sky) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(stringResource(R.string.v4_account_content_account), style = LexiType.button)
                    Text(when (prefs.meta.syncStatus) {
                        SyncStatus.PENDING -> stringResource(R.string.v4_account_content_pending)
                        SyncStatus.CONFLICT -> stringResource(R.string.v4_account_content_conflict)
                        else -> stringResource(R.string.v4_account_content_no_sync)
                    })
                    Text(stringResource(R.string.v4_account_content_local), style = LexiType.caption)
                }
            }
            TextButton({ more = !more }) { Text(if (more) stringResource(R.string.v4_account_content_hide) else stringResource(R.string.v4_account_content_more)) }
            AnimatedVisibility(more) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RowLink(stringResource(R.string.v4_account_content_zone), prefs.zoneId.id, enabled) { editor = Editor.ZONE }
                    RowLink(stringResource(R.string.v4_account_content_target), name(prefs.translationLanguage), enabled) { editor = Editor.TARGET }
                }
            }
            editor?.takeUnless { it == Editor.LOGOUT }?.let { page ->
                val title = when (page) {
                    Editor.LANGUAGE -> stringResource(R.string.v4_account_content_study)
                    Editor.TARGET -> stringResource(R.string.v4_account_content_target)
                    Editor.TIME -> stringResource(R.string.v4_account_content_time)
                    Editor.ZONE -> stringResource(R.string.v4_account_content_zone)
                    Editor.GOAL -> stringResource(R.string.v4_account_content_goal)
                    Editor.LOGOUT -> stringResource(R.string.v4_account_content_logout_prompt)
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
                                Editor.GOAL -> if (goal == null) stringResource(R.string.v4_account_content_positive) else null
                                else -> null
                            }
                            LexiTextField(input, { input = it }, title, enabled = enabled, errorMessage = invalid)
                            LexiPrimaryButton(stringResource(R.string.v4_account_content_save), { send(when (page) {
                                Editor.TIME -> ProfileUiAction.UpdateReminder(parsed)
                                Editor.GOAL -> ProfileUiAction.UpdateGoal(checkNotNull(goal))
                                else -> ProfileUiAction.Zone(input)
                            }) }, enabled = enabled && invalid == null, loading = state.saving)
                            if (page == Editor.TIME) TextButton({ send(ProfileUiAction.UpdateReminder(null)) }, enabled = enabled) {
                                Text(stringResource(R.string.v4_account_content_clear))
                            }
                        }
                    }
                }
            }
        }
        if (editor == Editor.LOGOUT) {
            Sheet(stringResource(R.string.v4_account_content_logout_prompt), false, { editor = null }) {
                Text(stringResource(R.string.v4_account_content_remain))
                LexiPrimaryButton(stringResource(R.string.v4_account_content_logout), { editor = null; logout() })
            }
        }
        LexiPrimaryButton(stringResource(R.string.v4_account_content_logout), { editor = Editor.LOGOUT }, enabled = enabled)
    }
}
