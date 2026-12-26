package kz.lexi.app.navigation

import androidx.datastore.preferences.core.*
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kz.lexi.core.designsystem.*
import kz.lexi.core.model.Language
import kz.lexi.data.network.remote.LearningProfile
import kz.lexi.data.repository.sync.PreferenceBase
import kz.lexi.feature.onboarding.*
import org.junit.Assert.*
import org.junit.Test

class CloudPreferencesTest {
    private val owner = UUID.randomUUID()
    private val value = LearningProfile("Luna", "Dark", Language.KOREAN, "B1", setOf("Work", "Travel"), setOf("Music"), 20)

    private fun isolated(test: suspend (androidx.datastore.core.DataStore<Preferences>) -> Unit) = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "cloud-${UUID.randomUUID()}.preferences_pb")
        val job = SupervisorJob()
        try {
            test(PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file })
        } finally {
            job.cancelAndJoin()
            file.delete()
        }
    }

    @Test fun cloudValueCompletesOnboardingOnNewDevice() = isolated { store ->
        val cloud = CloudPreferences(store)
        assertNull(cloud.load(owner).value)
        assertTrue(cloud.commit(owner, null, PreferenceBase(value, 7)))
        val prefs = store.data.first()
        assertTrue(prefs.completedPlan(owner))
        assertFalse(prefs.completedPlan(UUID.randomUUID()))
        assertEquals("ko", prefs[study(owner)])
        assertEquals(MascotChoice(MascotType.Luna, MascotTheme.Dark), MascotPreferences(store).observe(owner).first())
        assertEquals(value, cloud.load(owner).value)
        assertEquals(PreferenceBase(value, 7), cloud.load(owner).base)
    }

    @Test fun laterEditsOfLanguageAndCompanionAreIncluded() = isolated { store ->
        val cloud = CloudPreferences(store)
        cloud.commit(owner, null, PreferenceBase(value, 1))
        store.edit {
            it[study(owner)] = "fr"
            it[stringPreferencesKey("companion_v4_$owner")] = "Mint/Light"
        }
        val edited = value.copy(language = Language.FRENCH, mascot = "Mint", theme = "Light")
        assertEquals(edited, cloud.load(owner).value)
        assertEquals(value, cloud.load(owner).base?.value)
        // The value changed after it had been read, so the stale result is refused.
        assertFalse(cloud.commit(owner, value, PreferenceBase(value.copy(minutes = 5), 2)))
        assertEquals(edited, cloud.load(owner).value)
    }

    @Test fun unknownCloudOptionIsNotStored() = isolated { store ->
        val cloud = CloudPreferences(store)
        assertFalse(cloud.commit(owner, null, PreferenceBase(value.copy(mascot = "Future"), 1)))
        assertFalse(cloud.commit(owner, null, PreferenceBase(value.copy(minutes = 25), 1)))
        assertFalse(store.data.first().completedPlan(owner))
    }

    @Test fun everyOptionSurvivesConversion() {
        for (mascot in MascotType.entries) for (theme in MascotTheme.entries) {
            val answers = LearningPreferences(Language.TURKISH, ProficiencyLevel.Unknown, LearningGoal.entries.toSet(),
                LearningInterest.entries.toSet(), DailyStudyDuration.Thirty, MascotChoice(mascot, theme))
            assertEquals(answers, answers.profile()?.answers())
        }
        assertNull(LearningPreferences().profile())
    }
}
