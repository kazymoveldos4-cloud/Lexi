package kz.lexi.app.navigation

import java.util.UUID
import kz.lexi.core.model.Language
import org.junit.Assert.*
import org.junit.Test

class RoutingTest {
    private val user = UUID.randomUUID()
    private val session = AuthState.Confirmed(user, UUID.randomUUID())

    @Test fun incompleteIdentityCannotRestoreProtectedTabs() {
        val nil = UUID(0, 0)
        for (invalid in listOf(session.copy(owner = nil), session.copy(epoch = nil))) {
            val root = rootFor(true, invalid)
            assertEquals(Root.Auth, root)
            assertFalse(showTabs(root, Profile))
            assertNull(reminderTarget(root, invalid.owner, "en"))
        }
    }

    @Test fun revokedSessionWinsOverRestoredPreferences() {
        val roots = listOf(session, AuthState.Checking, AuthState.LoggedOut)
            .map { rootFor(true, it, completed = true) }
        assertEquals(listOf(Root.Main(session), Root.Loading, Root.Auth), roots)
        assertFalse(roots.drop(1).any { reminderTarget(it, user, "en") != null })
    }

    @Test fun noPrivateGraphWhileRestoring() {
        assertEquals(Root.Loading, rootFor(false, session))
        assertEquals(Root.Loading, rootFor(true, AuthState.Checking))
    }

    @Test fun firstLaunchWithoutSessionStartsAtLogin() {
        assertEquals(Root.Auth, rootFor(true, AuthState.SignedOut))
    }

    @Test fun signedOutCannotOpenSetup() {
        assertEquals(Root.Auth, rootFor(true, AuthState.SignedOut, completed = true))
    }

    @Test fun completedOnboardingDoesNotGrantAccess() {
        assertEquals(Root.Auth, rootFor(true, AuthState.LoggedOut))
        assertEquals(Root.Auth, rootFor(true, AuthState.SignedOut))
    }

    @Test fun restoredConfirmationKeepsSameNavigationScope() {
        assertEquals(Root.Main(session), rootFor(true, session.copy(), completed = true))
        assertEquals(Root.Setup(session), rootFor(true, session))
    }

    @Test fun incompletePlanCannotBypassSetup() {
        for (offline in listOf(false, true)) {
            val active = session.copy(offline = offline)
            val pending = rootFor(true, active)
            assertEquals(Root.Setup(active), pending)
            assertNull(reminderTarget(pending, user, "en"))
            assertFalse(showTabs(pending, Home))
            assertEquals(Root.Main(active), rootFor(true, active, completed = true))
            assertEquals(Root.Auth, rootFor(true, AuthState.LoggedOut, completed = true))
        }
    }

    @Test fun logoutDropsPrivateRootEvenWithoutLocalPreferences() {
        assertEquals(Root.Auth, rootFor(true, AuthState.LoggedOut))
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
        assertNull(reminderTarget(Root.Auth, user, "fr"))
    }

    @Test fun tabsOnlyAppearOnFiveMainDestinations() {
        val main = Root.Main(session)
        listOf(Home, Dictionary, StudyHub, Profile, Statistics).forEach {
            assertTrue(showTabs(main, it))
            assertFalse(showTabs(Root.Auth, it))
            assertFalse(showTabs(Root.Setup(session), it))
        }
        listOf(Onboarding, SignIn, SignUp, Search, WordDetails(user.toString()),
            Learning("en"), LearningResult(user.toString()), Settings).forEach {
            assertFalse(showTabs(main, it))
        }
    }
}
