package kz.lexi.app.navigation

import java.util.UUID
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kz.lexi.core.model.Language

@Serializable internal data object AuthGraph
@Serializable internal data object MainGraph
@Serializable internal data object LearningGraph

@Serializable internal data object Onboarding
@Serializable internal data object SignIn
@Serializable internal data object SignUp
internal sealed interface MainTab
@Serializable internal data object Home : MainTab
@Serializable internal data object Dictionary : MainTab
@Serializable internal data object Awards
@Serializable internal data object Notebook
@Serializable internal data object StudyHub : MainTab
@Serializable internal data object Statistics : MainTab
@Serializable internal data object Profile : MainTab
@Serializable internal data object Appearance
@Serializable internal data object EditPlan
@Serializable internal data object CompanionPicker
@Serializable internal data object Settings
@Serializable internal data object Search
@Serializable internal data class LookupDetails(val index: Int)
@Serializable internal data class WordDetails(val wordId: String)
@Serializable internal data class LessonDetails(val lessonId: String)
@Serializable internal data object Topics
@Serializable internal data class TopicSelection(val name: String, val query: String = "")
@Serializable internal data object SavedLibrary
@Serializable internal data object PersonalPath
@Serializable internal data object Ranking
@Serializable internal data object ActivityHistory
@Serializable internal data object Notifications
@Serializable internal data object PersonalDetails
@Serializable internal data class Learning(val languageCode: String, val lessonId: String? = null, val mode: String = "Flashcards", val exercise: Boolean = false)
@Serializable internal data class LearningResult(val sessionId: String)

internal sealed interface AuthState {
    data object Checking : AuthState
    data object SignedOut : AuthState
    data object LoggedOut : AuthState
    // Local navigation epoch changes at every new sign-in. Never a credential.
    data class Confirmed(val owner: UUID, val epoch: UUID, val offline: Boolean = false) : AuthState
}

internal interface SessionSource {
    val state: StateFlow<AuthState>
}

internal sealed interface Root {
    data object Loading : Root
    data object Auth : Root
    data class Setup(val session: AuthState.Confirmed) : Root
    data class Main(val session: AuthState.Confirmed, val study: Language = Language.ENGLISH,
                    val companion: kz.lexi.core.designsystem.MascotChoice = kz.lexi.core.designsystem.MascotChoice()) : Root
}

internal fun rootFor(ready: Boolean, auth: AuthState, completed: Boolean = false): Root = when {
    !ready || auth == AuthState.Checking -> Root.Loading
    auth is AuthState.Confirmed -> {
        val nil = UUID(0, 0)
        when {
            auth.owner == nil || auth.epoch == nil -> Root.Auth
            completed -> Root.Main(auth)
            else -> Root.Setup(auth)
        }
    }
    else -> Root.Auth
}

internal fun validId(raw: String): UUID? {
    if (raw.length != 36) return null
    return try {
        UUID.fromString(raw).takeIf { it.toString().equals(raw, ignoreCase = true) && it != UUID(0, 0) }
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal fun studyLanguage(code: String) = Language.studyLanguages.find { it.code == code }

internal fun showTabs(root: Root, destination: Any?) = root is Root.Main && destination is MainTab

/** Resolve a reminder only after checking the account that scheduled it. */
internal fun reminderTarget(root: Root, owner: UUID, code: String): Learning? =
    if (root is Root.Main && root.session.owner == owner && studyLanguage(code) != null)
        Learning(code) else null
