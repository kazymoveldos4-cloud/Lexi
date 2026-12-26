package kz.lexi.app.navigation

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import java.util.UUID
import kotlinx.coroutines.flow.first
import kz.lexi.core.designsystem.MascotChoice
import kz.lexi.core.designsystem.MascotType
import kz.lexi.core.designsystem.MascotTheme
import kz.lexi.feature.onboarding.*

internal fun plan(owner: UUID) = stringPreferencesKey("learning_v1_$owner")
internal fun study(owner: UUID) = stringPreferencesKey("study_$owner")
private fun companion(owner: UUID) = stringPreferencesKey("companion_v4_$owner")
private fun editing(owner: UUID) = stringPreferencesKey("learning_edit_v1_$owner")

private fun MutablePreferences.commitPlan(owner: UUID, draft: OnboardingDraft) {
    require(draft.answers.valid && draft.step == OnboardingStep.Plan)
    this[plan(owner)] = draft.encode()
    this[study(owner)] = requireNotNull(draft.answers.language).code
    val choice = draft.answers.choice
    this[companion(owner)] = "${choice.type.name}/${choice.theme.name}"
    remove(editing(owner))
}

internal fun Preferences.completedPlan(owner: UUID): Boolean {
    val draft = OnboardingDraft.decode(this[plan(owner)]) ?: return false
    return draft.step == OnboardingStep.Plan && draft.answers.valid
}

internal class PlanStore(
    private val store: DataStore<Preferences>,
    private val account: ScreenSession,
    private val editExisting: Boolean = false,
) : OnboardingRepository {
    override suspend fun load(): OnboardingDraft? {
        val prefs = store.data.first()
        if (!account.valid()) return null
        val owner = account.key.owner
        OnboardingDraft.decode(prefs[editing(owner)])?.let { return it }
        val base = OnboardingDraft.decode(prefs[plan(owner)])?.answers ?: LearningPreferences()
        val parts = prefs[companion(owner)]?.split('/')
        val choice = MascotChoice(
            MascotType.entries.find { it.name == parts?.getOrNull(0) } ?: base.choice.type,
            MascotTheme.entries.find { it.name == parts?.getOrNull(1) } ?: base.choice.theme,
        )
        return OnboardingDraft(answers = base.copy(
            language = prefs[study(owner)]?.let(::studyLanguage) ?: base.language, choice = choice))
    }

    override suspend fun save(draft: OnboardingDraft, submit: Boolean): Boolean {
        if (!account.valid() || OnboardingDraft.decode(draft.encode()) != draft) return false
        if (submit && (draft.step != OnboardingStep.Plan || !draft.answers.valid)) return false
        var accepted = false
        store.edit { prefs ->
            if (!account.valid()) return@edit
            val owner = account.key.owner
            val complete = prefs.completedPlan(owner)
            if (complete != editExisting) {
                // A queued first-run event cannot revert or replace a published plan.
                accepted = complete && submit && prefs[plan(owner)] == draft.encode()
                return@edit
            }
            if (submit) prefs.commitPlan(owner, draft) else prefs[editing(owner)] = draft.encode()
            accepted = true
        }
        return accepted
    }
}
