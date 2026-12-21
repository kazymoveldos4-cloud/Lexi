package kz.lexi.app.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import kz.lexi.feature.auth.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.*
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.*
import java.util.UUID
import kz.lexi.app.LexiWelcomeScreen
import kz.lexi.app.R
import kz.lexi.core.model.Language

@Composable
internal fun LexiApp() {
    val vm: StartupViewModel = viewModel()
    val root by vm.root.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    if (failed) {
        Page(R.string.storage_failed) { Action(R.string.try_again, vm::retry) }
    } else if (root == Root.Loading) {
        Page(R.string.loading) { CircularProgressIndicator() }
    } else {
        val form: AuthViewModel = viewModel()
        LaunchedEffect(root) { if (root is Root.Main) form.clearForm() }
        val state by form.state.collectAsStateWithLifecycle()
        LexiHost(root, vm::complete, form = state, send = form::submit, logout = vm::logout)
    }
}

private data class Tab(val route: MainTab, val label: Int, val icon: Int)
private val tabs = listOf(
    Tab(Home, R.string.home, R.drawable.ic_nav_home),
    Tab(Dictionary, R.string.dictionary, R.drawable.ic_nav_dictionary),
    Tab(Statistics, R.string.statistics, R.drawable.ic_nav_statistics),
    Tab(Profile, R.string.profile, R.drawable.ic_nav_profile),
)

private fun NavHostController.active(source: NavBackStackEntry): Boolean =
    source === currentBackStackEntry && source.lifecycle.currentState == Lifecycle.State.RESUMED

private fun <T : Any> NavHostController.open(source: NavBackStackEntry, target: T) {
    if (active(source)) navigate(target) { launchSingleTop = true }
}

@Composable
private fun Tabs(nav: NavHostController, root: Root) {
    val entry by nav.currentBackStackEntryAsState()
    val source = entry ?: return
    val selected = tabs.find { source.destination.hasRoute(it.route::class) } ?: return
    if (!showTabs(root, selected.route)) return
    NavigationBar {
        tabs.forEach { tab ->
            NavigationBarItem(
                selected = tab == selected,
                onClick = {
                    if (tab != selected && nav.active(source)) {
                        nav.navigate(tab.route) {
                            popUpTo<Home> { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = { Text(stringResource(tab.label)) },
            )
        }
    }
}

@Composable
internal fun LexiHost(
    root: Root,
    complete: (Language) -> Unit,
    form: AuthUiState = AuthUiState(),
    send: (AuthUiAction) -> Unit = { it.wipe() },
    logout: (UUID) -> Unit = {},
    dictionary: @Composable (() -> Unit, (UUID) -> Unit) -> Unit = { search, _ ->
        Placeholder(R.string.dictionary) { Action(R.string.search, search) }
    },
    lesson: @Composable (Language, (UUID) -> Unit) -> Unit = { _, _ ->
        Placeholder(R.string.learning)
    },
) {
    val currentForm by androidx.compose.runtime.rememberUpdatedState(form)
    val start: Any = when (root) {
        Root.Startup -> StartupGraph
        Root.Auth -> AuthGraph
        is Root.Main -> MainGraph
        Root.Loading -> return
    }
    // Discard the entire controller, including saved tabs, at a session boundary.
    key(root) {
        val nav = rememberNavController()
        Scaffold(
            contentWindowInsets = if (root == Root.Startup) WindowInsets(0, 0, 0, 0)
                else ScaffoldDefaults.contentWindowInsets,
            bottomBar = { Tabs(nav, root) },
        ) { padding ->
            NavHost(nav, startDestination = start, modifier = Modifier.padding(padding)) {
                when (root) {
                    Root.Startup -> navigation<StartupGraph>(startDestination = Welcome) {
                        composable<Welcome> { source ->
                            LexiWelcomeScreen { nav.open(source, Onboarding) }
                        }
                        composable<Onboarding> { OnboardingRoute(complete) }
                    }
                    Root.Auth -> navigation<AuthGraph>(startDestination = SignIn) {
                        composable<SignIn> {
                            androidx.activity.compose.BackHandler(currentForm.step != AuthStep.Login) {
                                send(AuthUiAction.Open(AuthStep.Login))
                            }
                            AuthPanel(currentForm, stringResource(R.string.sign_in), stringResource(R.string.sign_up), send)
                        }
                    }
                    is Root.Main -> {
                        navigation<MainGraph>(startDestination = Home) {
                            composable<Home> { source ->
                                HomePreviewRoute(
                                    search = { nav.open(source, Search) },
                                    learn = { nav.open(source, Learning(it.code)) },
                                )
                            }
                            composable<Dictionary> { source ->
                                dictionary({ nav.open(source, Search) }) { id ->
                                    validId(id.toString())?.let { nav.open(source, WordDetails(it.toString())) }
                                }
                            }
                            composable<Search> { Placeholder(R.string.search) }
                            composable<WordDetails> { source ->
                                val id = validId(source.toRoute<WordDetails>().wordId)
                                Placeholder(if (id == null) R.string.invalid_link else R.string.details)
                            }
                            composable<Statistics> { Placeholder(R.string.statistics) }
                            composable<Profile> { source ->
                                Placeholder(R.string.profile) {
                                    Action(R.string.settings) { nav.open(source, Settings) }
                                    if (root.session.offline) Text("Офлайн режим")
                                    Button(onClick = { logout(root.session.owner) }) { Text("Шығу") }
                                }
                            }
                            composable<Settings> { Placeholder(R.string.settings) }
                        }
                        navigation<LearningGraph>(startDestination = Learning::class) {
                            composable<Learning> { source ->
                                val language = studyLanguage(source.toRoute<Learning>().languageCode)
                                if (language == null) {
                                    Placeholder(R.string.invalid_link)
                                } else lesson(language) { id ->
                                    if (nav.active(source) && validId(id.toString()) != null) {
                                        nav.navigate(LearningResult(id.toString())) {
                                            popUpTo<Home> { inclusive = false }
                                            launchSingleTop = true
                                        }
                                    }
                                }
                            }
                            composable<LearningResult> { source ->
                                val id = validId(source.toRoute<LearningResult>().sessionId)
                                Placeholder(if (id == null) R.string.invalid_link else R.string.result) {
                                    Action(R.string.to_home) {
                                        if (nav.active(source)) nav.popBackStack<Home>(inclusive = false)
                                    }
                                }
                            }
                        }
                    }
                    Root.Loading -> Unit
                }
            }
        }
    }
}
