package kz.lexi.app.navigation

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import java.util.UUID
import kotlinx.coroutines.flow.first
import kz.lexi.core.designsystem.MascotChoice
import kz.lexi.core.model.Language
import kz.lexi.feature.onboarding.*

internal val guestDraft = stringPreferencesKey("plan_guest_v1")
internal val pendingPlan = booleanPreferencesKey("plan_waiting_for_auth")
internal val returning = booleanPreferencesKey("known_installation")
private fun plan(owner: UUID) = stringPreferencesKey("learning_v1_$owner")
private fun study(owner: UUID) = stringPreferencesKey("study_$owner")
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

// Confirmed UUID only. One DataStore transaction publishes the plan and clears the guest record.
internal suspend fun DataStore<Preferences>.attachPlan(owner: UUID, current: () -> Boolean) {
    require(owner != UUID(0, 0))
    edit { prefs ->
        if (!current()) return@edit
        // Adopt a pre-V4 installation preference once. Never use it as a shared default.
        if (prefs[returning] != true && prefs[study(owner)] == null && prefs[pendingPlan] != true) {
            prefs[languageKey]?.let(::studyLanguage)?.let { prefs[study(owner)] = it.code }
        }
        val draft = OnboardingDraft.decode(prefs[guestDraft])
        if (prefs[pendingPlan] == true && draft?.step == OnboardingStep.Plan && draft.ready) {
            if (prefs[plan(owner)] == null && prefs[study(owner)] == null && prefs[companion(owner)] == null) {
                prefs.commitPlan(owner, draft)
            } else if (prefs[editing(owner)] == null && prefs[plan(owner)] == null) {
                // Existing settings win. Review the imported answers explicitly from Profile.
                prefs[editing(owner)] = draft.copy(step = OnboardingStep.Language).encode()
            }
            prefs.remove(guestDraft)
            prefs.remove(pendingPlan)
        }
        prefs[returning] = true
    }
}

internal class PlanStore(
    private val store: DataStore<Preferences>,
    private val account: ScreenSession? = null,
    private val studyLanguage: Language? = null,
    private val appearance: MascotChoice = MascotChoice(),
) : OnboardingRepository {
    override suspend fun load(): OnboardingDraft? {
        val prefs = store.data.first()
        val owner = account?.key?.owner ?: return OnboardingDraft.decode(prefs[guestDraft])
        if (!account.valid()) return null
        OnboardingDraft.decode(prefs[editing(owner)])?.let { return it }
        val base = OnboardingDraft.decode(prefs[plan(owner)])?.answers ?: LearningPreferences()
        return OnboardingDraft(answers = base.copy(language = studyLanguage, choice = appearance))
    }

    override suspend fun save(draft: OnboardingDraft, submit: Boolean): Boolean {
        if (submit && (!draft.ready || draft.step != OnboardingStep.Plan)) return false
        var accepted = false
        store.edit { prefs ->
            if (account == null) {
                if (prefs[returning] == true || prefs[pendingPlan] == true) return@edit
                prefs[guestDraft] = draft.encode()
                if (submit) prefs[pendingPlan] = true
            } else {
                if (!account.valid()) return@edit
                val owner = account.key.owner
                if (submit) prefs.commitPlan(owner, draft) else prefs[editing(owner)] = draft.encode()
            }
            accepted = true
        }
        return accepted
    }
}
