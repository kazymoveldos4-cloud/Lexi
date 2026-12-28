package kz.lexi.app.navigation

import androidx.datastore.preferences.core.*
import java.io.File
import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kz.lexi.data.database.*
import kz.lexi.data.network.remote.LearningProfile
import kz.lexi.data.repository.sync.PreferenceStore
import kz.lexi.feature.onboarding.*

/** Preferences of one simulated device in their own DataStore file. */
internal class DevicePreferences(directory: File) : AutoCloseable {
    private val file = File(directory, "live-${UUID.randomUUID()}.preferences_pb")
    private val job = SupervisorJob()
    private val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
    val cloud: PreferenceStore = CloudPreferences(store)

    suspend fun choose(owner: UUID, value: LearningProfile) {
        val answers = requireNotNull(value.answers())
        store.edit {
            it[plan(owner)] = OnboardingDraft(OnboardingStep.Plan, answers).encode()
            it[study(owner)] = value.language.code
            it[stringPreferencesKey("companion_v4_$owner")] = "${value.mascot}/${value.theme}"
        }
    }

    override fun close() {
        runBlocking { job.cancelAndJoin() }
        file.delete()
    }
}

/** Awards that are calculated from synchronized data. */
internal suspend fun syncedAwards(db: LexiDatabase, owner: UUID): Map<String, Long> {
    val facts = ExerciseStore(db)
    val state = evaluateAwards(facts.words(owner).first(), facts.reviews(owner).first(), emptyList(), 0,
        ZoneOffset.UTC, Instant.now())
    return state.values.mapKeys { it.key.name } + ("Streak" to state.activity.current.toLong())
}
