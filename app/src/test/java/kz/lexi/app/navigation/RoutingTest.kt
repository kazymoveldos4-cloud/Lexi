package kz.lexi.app.navigation

import java.util.UUID
import kz.lexi.core.model.Language
import org.junit.Assert.*
import org.junit.Test

class RoutingTest {
    private val user = UUID.randomUUID()
    private val session = AuthState.Confirmed(user, UUID.randomUUID())

    @Test fun noPrivateGraphWhileRestoring() {
        assertEquals(Root.Loading, rootFor(false, true, session))
        assertEquals(Root.Loading, rootFor(true, true, AuthState.Checking))
    }

    @Test fun firstLaunchWithoutSessionStartsAtWelcome() {
        assertEquals(Root.Startup, rootFor(true, false, AuthState.Unavailable))
    }

    @Test fun unfinishedOnboardingStaysInStartup() {
        assertEquals(Root.Startup, rootFor(true, false, AuthState.SignedOut))
    }

    @Test fun completedOnboardingDoesNotGrantAccess() {
        assertEquals(Root.Auth, rootFor(true, true, AuthState.Unavailable))
        assertEquals(Root.Auth, rootFor(true, true, AuthState.SignedOut))
    }

    @Test fun restoredConfirmationKeepsSameNavigationScope() {
        assertEquals(Root.Main(session), rootFor(true, true, session.copy()))
        assertEquals(Root.Main(session), rootFor(true, false, session))
    }

    @Test fun logoutDropsPrivateRootEvenWithoutLocalPreferences() {
        assertEquals(Root.Auth, rootFor(true, false, AuthState.LoggedOut))
        assertNull(reminderTarget(Root.Auth, user, "en"))
    }

    @Test fun newAccountAndNewSignInCannotReuseOldScope() {
        assertNotEquals(Root.Main(session), Root.Main(session.copy(owner = UUID.randomUUID())))
        assertNotEquals(Root.Main(session), Root.Main(session.copy(epoch = UUID.randomUUID())))
    }

    @Test fun rejectsMalformedNonCanonicalAndNilIdentifiers() {
        assertEquals(user, validId(user.toString()))
        listOf("", "1-1-1-1-1", "../profile", UUID(0, 0).toString(), "x".repeat(36)).forEach {
            assertNull(validId(it))
        }
    }

    @Test fun learningAcceptsOnlySupportedStudyCodes() {
        assertEquals(Language.ENGLISH, studyLanguage("en"))
        listOf("kk", "zz", "en/profile", "").forEach { assertNull(studyLanguage(it)) }
    }

    @Test fun remindersRequireMatchingConfirmedAccount() {
        val main = Root.Main(session)
        assertEquals(Learning("fr"), reminderTarget(main, user, "fr"))
        assertNull(reminderTarget(main, UUID.randomUUID(), "fr"))
        assertNull(reminderTarget(main, user, "kk"))
        assertNull(reminderTarget(Root.Startup, user, "fr"))
    }

    @Test fun tabsOnlyAppearOnFourMainDestinations() {
        val main = Root.Main(session)
        listOf(Home, Dictionary, Profile, Statistics).forEach {
            assertTrue(showTabs(main, it))
            assertFalse(showTabs(Root.Auth, it))
        }
        listOf(Welcome, Onboarding, SignIn, SignUp, Search, WordDetails(user.toString()),
            Learning("en"), LearningResult(user.toString()), Settings).forEach {
            assertFalse(showTabs(main, it))
        }
    }
}
