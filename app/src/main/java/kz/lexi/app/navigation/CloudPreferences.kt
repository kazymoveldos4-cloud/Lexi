package kz.lexi.app.navigation

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import java.util.UUID
import kotlinx.coroutines.flow.*
import kz.lexi.core.designsystem.*
import kz.lexi.data.network.remote.LearningProfile
import kz.lexi.data.repository.sync.*
import kz.lexi.feature.onboarding.*

private fun companion(owner: UUID) = stringPreferencesKey("companion_v4_$owner")
private fun base(owner: UUID) = stringPreferencesKey("cloud_v1_$owner")

internal fun LearningPreferences.profile(): LearningProfile? = if (!valid) null else LearningProfile(
    choice.type.name, choice.theme.name, requireNotNull(language), requireNotNull(level).name,
    goals.mapTo(mutableSetOf()) { it.name }, interests.mapTo(mutableSetOf()) { it.name }, requireNotNull(time).minutes)

/** Null if the account was edited by a newer application with options unknown to this one. */
internal fun LearningProfile.answers(): LearningPreferences? = try {
    LearningPreferences(language, ProficiencyLevel.valueOf(level),
        goals.mapTo(mutableSetOf(), LearningGoal::valueOf), interests.mapTo(mutableSetOf(), LearningInterest::valueOf),
        DailyStudyDuration.entries.first { it.minutes == minutes },
        MascotChoice(MascotType.valueOf(mascot), MascotTheme.valueOf(theme)))
} catch (_: IllegalArgumentException) { null } catch (_: NoSuchElementException) { null }

/** Adapts the existing DataStore records. The only new record is the last state agreed with the cloud. */
internal class CloudPreferences(private val store: DataStore<Preferences>) : PreferenceStore {
    private fun Preferences.local(owner: UUID): LocalPreferences {
        val draft = OnboardingDraft.decode(this[plan(owner)])?.takeIf { completedPlan(owner) }
        val parts = this[companion(owner)]?.split('/')
        // The study language and the companion can be changed later, separately from the plan.
        val answers = draft?.answers?.let { saved ->
            saved.copy(language = this[study(owner)]?.let(::studyLanguage) ?: saved.language, choice = MascotChoice(
                MascotType.entries.find { it.name == parts?.getOrNull(0) } ?: saved.choice.type,
                MascotTheme.entries.find { it.name == parts?.getOrNull(1) } ?: saved.choice.theme))
        }
        val record = this[base(owner)]
        val revision = record?.substringBefore('/')?.toLongOrNull()
        val agreed = OnboardingDraft.decode(record?.substringAfter('/'))?.answers?.profile()
        return LocalPreferences(answers?.profile(),
            if (revision == null || agreed == null) null else PreferenceBase(agreed, revision))
    }

    override fun observe(owner: UUID) = store.data.map { it.local(owner) }.distinctUntilChanged()
    override suspend fun load(owner: UUID) = store.data.first().local(owner)

    override suspend fun commit(owner: UUID, seen: LearningProfile?, next: PreferenceBase): Boolean {
        val answers = next.value.answers() ?: return false
        val draft = OnboardingDraft(OnboardingStep.Plan, answers).encode()
        var accepted = false
        store.edit { prefs ->
            if (prefs.local(owner).value != seen) return@edit
            if (seen != next.value) {
                prefs[plan(owner)] = draft
                prefs[study(owner)] = next.value.language.code
                prefs[companion(owner)] = "${next.value.mascot}/${next.value.theme}"
            }
            prefs[base(owner)] = "${next.revision}/$draft"
            accepted = true
        }
        return accepted
    }
}
