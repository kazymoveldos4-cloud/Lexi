package kz.lexi.app.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kz.lexi.core.designsystem.Sticker
import kz.lexi.core.designsystem.MascotChoice
import kz.lexi.core.designsystem.MascotPicker
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.Lifecycle
import kz.lexi.feature.auth.*
import kz.lexi.core.presentation.*
import kz.lexi.feature.statistics.StatisticsUiAction
import kz.lexi.feature.profile.ProfileUiAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.*
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.*
import java.util.UUID
import kz.lexi.core.designsystem.LexiMotion
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import kz.lexi.app.R
import kz.lexi.core.model.Language

@Composable
internal fun LexiApp(models: ScreenModels) {
    val vm: StartupViewModel = viewModel()
    val root by vm.root.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    if (failed) {
        Page(R.string.storage_failed) { Action(R.string.try_again, vm::retry) }
    } else if (root == Root.Loading) {
        Page(R.string.loading) { CircularProgressIndicator() }
    } else {
        val form: AuthViewModel = viewModel()
        LaunchedEffect(root) { if (root is Root.Main || root is Root.Setup) form.clearForm() }
        val state by form.state.collectAsStateWithLifecycle()
        val setup = (root as? Root.Setup)?.let { vm.plans(ScreenSession(it.session, vm.state)) }
        LexiHost(root, startup = vm, setupRepository = setup, form = state, send = form::submit, logout = vm::logout, models = models, sessionSource = vm, saveCompanion = vm::selectCompanion)
    }
}

private data class Tab(val route: MainTab, val label: Int, val sticker: Sticker)
private val tabs = listOf(
    Tab(Home, R.string.home_tab, Sticker.Speech),
    Tab(Dictionary, R.string.library_tab, Sticker.Book),
    Tab(StudyHub, R.string.study_tab, Sticker.Pencil),
    Tab(Statistics, R.string.statistics, Sticker.Star),
    Tab(Profile, R.string.profile, Sticker.Owl),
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
    val ranking = source.destination.hasRoute<Ranking>()
    val selected = if (ranking) tabs.first { it.route == Statistics } else tabs.find { source.destination.hasRoute(it.route::class) } ?: return
    if (!showTabs(root, selected.route)) return
    kz.lexi.core.designsystem.LexiBottomNavigation(
        tabs = tabs.map { tab ->
            kz.lexi.core.designsystem.LexiTab(stringResource(tab.label), tab.sticker)
        },
        selectedIndex = tabs.indexOf(selected),
        onSelect = { index ->
            val tab = tabs[index]
            if (ranking && nav.active(source)) nav.popBackStack()
            if (tab != selected && (ranking || nav.active(source))) {
                nav.navigate(tab.route) {
                    popUpTo<Home> { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        },
    )
}

@Composable
internal fun LexiHost(
    root: Root,
    form: AuthUiState = AuthUiState(),
    send: (AuthUiAction) -> Unit = { it.wipe() },
    logout: (UUID) -> Unit = {},
    models: ScreenModels? = null,
    startup: StartupViewModel? = null,
    setupRepository: kz.lexi.feature.onboarding.OnboardingRepository? = null,
    sessionSource: SessionSource? = null,
    saveCompanion: suspend (ScreenSession, MascotChoice) -> Boolean = { _, _ -> false },
    dictionary: @Composable (() -> Unit, (UUID) -> Unit) -> Unit = { search, _ ->
        Placeholder(R.string.dictionary) { Action(R.string.search, search) }
    },
    lesson: @Composable (Language, (UUID) -> Unit) -> Unit = { _, _ ->
        Placeholder(R.string.learning)
    },
) {
    val currentForm by androidx.compose.runtime.rememberUpdatedState(form)
    val start: Any = when (root) {
        Root.Auth -> AuthGraph
        is Root.Setup -> Onboarding
        is Root.Main -> MainGraph
        Root.Loading -> return
    }
    // Discard the entire controller, including saved tabs, at a session boundary.
    val identity = (root as? Root.Main)?.session ?: (root as? Root.Setup)?.session
    key(start, identity?.owner, identity?.epoch) {
        val nav = rememberNavController()
        var awards by remember { mutableStateOf<AwardsState?>(null) }
        var notifications by remember { mutableStateOf(emptyList<Award>()) }
        val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
        if (root is Root.Main && models != null && sessionSource != null) {
            LaunchedEffect(root.session.epoch) {
                val account = ScreenSession(root.session,sessionSource.state)
                awardsFlow(models,account,context.startupStore).collect { value ->
                    if (account.valid()) {
                        awards = value
                        notifications = notifications + value.fresh
                    }
                }
            }
        }
        var finalReaction by remember { mutableStateOf<kz.lexi.core.model.ReviewRating?>(null) }
        kz.lexi.core.designsystem.LexiScaffold(
            choice = (root as? Root.Main)?.companion ?: MascotChoice(),
            contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
            bottomBar = { Tabs(nav, root) },
            statusFill = when {
                root == Root.Auth && currentForm.step == AuthStep.Welcome ->
                    if (androidx.compose.foundation.isSystemInDarkTheme()) androidx.compose.ui.graphics.Color(0xFF101010)
                    else androidx.compose.ui.graphics.Color.White
                root == Root.Auth || root is Root.Setup -> androidx.compose.ui.graphics.Color(0xFF2694FA)
                else -> null
            },
        ) { padding ->
            if (notifications.isNotEmpty()) AwardCelebration(notifications) { notifications=emptyList() }
            CompositionLocalProvider(LocalAwards provides awards) {
            NavHost(nav, startDestination = start, modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
                when (root) {
                    is Root.Setup -> composable<Onboarding> {
                        val account = sessionSource?.let { ScreenSession(root.session, it.state) }
                        var confirm by remember { mutableStateOf(false) }
                        OnboardingRoute(setupRepository, { confirm = true }) {
                            // Only the committed DataStore record can open Main.
                        }
                        if (confirm) AlertDialog(onDismissRequest = { confirm = false },
                            title = { Text(stringResource(R.string.setup_logout)) },
                            confirmButton = { TextButton({
                                confirm = false
                                if (account?.valid() != false) logout(root.session.owner)
                            }) { Text(stringResource(R.string.logout)) } },
                            dismissButton = { TextButton({ confirm = false }) { Text(stringResource(R.string.cancel)) } })
                    }
                    Root.Auth -> navigation<AuthGraph>(startDestination = SignIn) {
                        composable<SignIn> {
                            AuthPanel(currentForm, stringResource(R.string.sign_in), stringResource(R.string.sign_up), send) { enabled, back ->
                                androidx.activity.compose.BackHandler(enabled, back)
                            }
                        }
                    }
                    is Root.Main -> {
                        val account = sessionSource?.let { ScreenSession(root.session, it.state) }
                        navigation<MainGraph>(
                            startDestination = Home,
                            enterTransition = { fadeIn(tween(LexiMotion.Tab)) },
                            exitTransition = { fadeOut(tween(LexiMotion.Tab)) },
                        ) {
                            composable<Home> { source ->
                                val search = { nav.open(source, Search) }
                                val learn: (Language) -> Unit = { nav.open(source, Learning(it.code)) }
                                if (models == null) HomePreviewRoute(search, learn)
                                else {
                                    val home = viewModel { HomeViewModel(checkNotNull(account), models.users,
                                        models.settings, models.learning, models.statistics, models.clock) }
                                    val state by home.state.collectUiState()
                                    OnceResumed(home, home::refresh)
                                    var choose by remember { mutableStateOf(false) }
                                    if (choose) AlertDialog(onDismissRequest = { choose = false },
                                        title = { Text(stringResource(R.string.v4_dashboard_screens_language)) },
                                        text = { Column {
                                            state.available.forEach { language ->
                                                TextButton({ choose = false; learn(language) }) { Text(language.localName()) }
                                            }
                                        } }, confirmButton = {
                                            TextButton({ choose = false }) { Text(stringResource(R.string.v4_dashboard_screens_cancel)) }
                                        })
                                    if (state.error != null) Failure(state.error, home::refresh)
                                    else WithPath(viewModel { PathViewModel(checkNotNull(account), models) }) { plan ->
                                        MainHome(state, plan, { nav.open(source, PersonalPath) },
                                            { nav.open(source, LessonDetails(it)) },
                                            { if (state.available.size > 1) choose = true else learn(state.activeLanguage ?: state.available.singleOrNull() ?: plan.language) },
                                            { nav.open(source, CompanionPicker) },
                                            { nav.open(source, TopicSelection(it.topic.name, it.text)) }) { word ->
                                            voiceButtons(word.language.code, word.text, word.wordId(root.session.owner), {}, compact = true)
                                        }
                                    }
                                }
                            }
                            composable<EditPlan> { source ->
                                val back = { if (nav.active(source)) nav.popBackStack(); Unit }
                                if (models != null && startup != null && account != null) {
                                    val vm = viewModel { SettingsViewModel(account, models.settings) }
                                    val state by vm.state.collectUiState()
                                    val store = remember(account.key) { startup.plans(account,editing=true) }
                                    val prefs by produceState<kz.lexi.feature.onboarding.LearningPreferences?>(null,store) {
                                        value = store.load()?.answers
                                    }
                                    LaunchedEffect(state.savedVersion) { if(state.savedVersion>0) back() }
                                    val plan = prefs
                                    val settings = state.settings
                                    if (plan != null && plan.valid && settings != null) {
                                        StudySettings(plan,settings.dailyReviewGoal,state.saving,back,
                                            { nav.open(source,Settings) }) { p,g -> vm.saveLearning(store,p,g) }
                                    } else if (plan != null && !plan.valid) {
                                        OnboardingRoute(store,back,true) { back() }
                                    }
                                    state.error?.let { error -> Failure(error) { vm.onAction(ProfileUiAction.Retry) } }
                                }
                            }
                            composable<Appearance> { source ->
                                val scope = rememberCoroutineScope()
                                var saving by remember { mutableStateOf(false) }
                                var error by remember { mutableStateOf(false) }
                                val back = { if(nav.active(source) && !saving) nav.popBackStack(); Unit }
                                androidx.activity.compose.BackHandler(onBack=back)
                                AppearanceSettings(root.companion,saving,back) { choice ->
                                    if (!saving && account?.valid()==true && nav.active(source)) {
                                        saving=true
                                        scope.launch {
                                            val success=saveCompanion(account,choice)
                                            saving=false
                                            if(success) back() else error=true
                                        }
                                    }
                                }
                                if(error) Text("Сақтау мүмкін болмады")
                            }
                            composable<CompanionPicker> { source ->
                                val scope = rememberCoroutineScope()
                                var saving by remember { mutableStateOf(false) }
                                var error by remember { mutableStateOf(false) }
                                val back = { if (nav.active(source) && !saving) nav.popBackStack(); Unit }
                                androidx.activity.compose.BackHandler(onBack = back)
                                MascotPicker(root.companion, onConfirm = { choice ->
                                    if (!saving && account?.valid() == true && nav.active(source)) {
                                        saving = true
                                        error = false
                                        scope.launch {
                                            val success = saveCompanion(account, choice)
                                            saving = false
                                            if (success) back() else error = true
                                        }
                                    }
                                }, onBack = back, saving = saving, error = error)
                            }
                            composable<Dictionary> { source ->
                                if (models != null) {
                                    val vm = viewModel { DictionaryViewModel(checkNotNull(account), models.words,
                                        models.clock, models.ids, models.statistics, models.learning) }
                                    val state by vm.state.collectUiState()
                                    LibraryMain(state.summary?.total, { nav.open(source, Search) },
                                        { nav.open(source, SavedLibrary) }) {
                                        if (it == null) nav.open(source, Topics) else nav.open(source, TopicSelection(it.name))
                                    }
                                } else dictionary({ nav.open(source, Search) }, { nav.open(source, WordDetails(it.toString())) })
                            }
                            composable<TopicSelection> { source ->
                                val topic = VocabularyTopic.entries.find { it.name == source.toRoute<TopicSelection>().name }
                                if (models != null) TopicLibrary(viewModel { PathViewModel(checkNotNull(account), models) },
                                    topic, source.toRoute<TopicSelection>().query) { if (nav.active(source)) nav.popBackStack() }
                            }
                            composable<SavedLibrary> { source ->
                                val search = { nav.open(source, Search) }
                                val details: (UUID) -> Unit = { id ->
                                    validId(id.toString())?.let { nav.open(source, WordDetails(it.toString())) }
                                }
                                if (models == null) dictionary(search, details)
                                else DictionaryScreen(viewModel { DictionaryViewModel(checkNotNull(account), models.words,
                                    models.clock, models.ids, models.statistics, models.learning) }, root.study, search, details,
                                    { if (nav.active(source)) nav.popBackStack() }) { nav.open(source, Topics) }
                            }
                            composable<Search> { source ->
                                if (models == null) Placeholder(R.string.search)
                                else {
                                    val vm = viewModel<SearchViewModel> {
                                        SearchViewModel(checkNotNull(account), models.dictionary,
                                            models.words, models.clock, models.ids, root.study)
                                    }
                                    SearchScreen(vm, back = { if (nav.active(source)) nav.popBackStack() }) { index ->
                                        vm.clearOutcome()
                                        nav.open(source, LookupDetails(index))
                                    }
                                }
                            }
                            composable<LookupDetails> { source ->
                                val parent = remember(source) { nav.getBackStackEntry<Search>() }
                                if (models != null) {
                                    val vm = viewModel<SearchViewModel>(viewModelStoreOwner = parent) {
                                        SearchViewModel(checkNotNull(account), models.dictionary,
                                            models.words, models.clock, models.ids, root.study)
                                    }
                                    LookupScreen(vm, source.toRoute<LookupDetails>().index,
                                        back = { if (nav.active(source)) nav.popBackStack() },
                                        dictionary = {
                                            if (nav.active(source) && !nav.popBackStack<Dictionary>(false)) {
                                                nav.navigate(Dictionary) {
                                                    popUpTo<Search> { inclusive = true }
                                                    launchSingleTop = true
                                                }
                                            }
                                        })
                                }
                            }
                            composable<WordDetails> { source ->
                                val id = validId(source.toRoute<WordDetails>().wordId)
                                if (id == null || models == null)
                                    Placeholder(if (id == null) R.string.invalid_link else R.string.details)
                                else DetailsScreen(viewModel { WordDetailsViewModel(checkNotNull(account),
                                    createSavedStateHandle(), models) }) { if (nav.active(source)) nav.popBackStack() }
                            }
                            composable<Awards> {
                                LocalAwards.current?.let { AwardsScreen(it) { nav.popBackStack() } }
                            }
                            composable<Notebook> { source ->
                                if (models != null) NotebookScreen(viewModel {
                                    MistakeNotebookViewModel(checkNotNull(account),models)
                                }, { nav.popBackStack() }, { nav.open(source,it) })
                            }
                            composable<StudyHub> { source ->
                                if (models == null) StudyLanding(root.study.localName()) { nav.open(source, Learning(root.study.code)) }
                                else WithPath(viewModel { PathViewModel(checkNotNull(account), models) }) { plan ->
                                    StudyMain(plan, { nav.open(source, PersonalPath) }, { nav.open(source, LessonDetails(it)) },
                                        { nav.open(source, Notebook) }) { mode ->
                                        nav.open(source, Learning(plan.language.code, mode = mode.name, exercise = true))
                                    }
                                }
                            }
                            composable<PersonalPath> { source ->
                                val review = { nav.open(source, Learning(root.study.code)) }
                                if (models == null) StudyLanding(root.study.localName(), review)
                                else PathScreen(viewModel { PathViewModel(checkNotNull(account), models) },
                                    { nav.open(source, LessonDetails(it)) }, { if (nav.active(source)) nav.popBackStack() })
                            }
                            composable<LessonDetails> { source ->
                                if (models != null) LessonDetailsScreen(
                                    viewModel { PathViewModel(checkNotNull(account), models) },
                                    source.toRoute<LessonDetails>().lessonId,
                                    { if (nav.active(source)) nav.popBackStack() },
                                    { nav.open(source, it) })
                            }
                            composable<Topics> { source ->
                                if (models != null) TopicLibrary(viewModel { PathViewModel(checkNotNull(account), models) }) {
                                    if (nav.active(source)) nav.popBackStack()
                                }
                            }
                            composable<Ranking> { source ->
                                RankingMain(emptyList()) { if (nav.active(source)) nav.popBackStack() }
                            }
                            composable<Statistics> { source ->
                                if (models == null) Placeholder(R.string.statistics)
                                else {
                                    val vm = viewModel { StatisticsViewModel(checkNotNull(account), models.statistics,
                                        models.learning, models.settings, models.clock) }
                                    val state by vm.state.collectUiState()
                                    OnceResumed(vm) { vm.onAction(StatisticsUiAction.Refresh) }
                                    val error = state.dailyStats as? LoadState.Error
                                    when {
                                        error != null -> Failure(error.error) { vm.onAction(StatisticsUiAction.Refresh) }
                                        state.today == null -> kz.lexi.core.designsystem.LexiLoadingState()
                                        else -> StatsMain(state, { nav.open(source, Ranking) },
                                            { nav.open(source, ActivityHistory) }, { nav.open(source, Awards) })
                                    }
                                }
                            }
                            composable<ActivityHistory> { source ->
                                if (models == null) Placeholder(R.string.statistics)
                                else Column {
                                    MistakeBento(viewModel { MistakeNotebookViewModel(checkNotNull(account),models) },true) {
                                        nav.open(source,Notebook)
                                    }
                                    StatsScreen(viewModel { StatisticsViewModel(checkNotNull(account), models.statistics,
                                    models.learning, models.settings, models.clock) }, root.session.offline, awards = { nav.open(source,Awards) }) { nav.open(source, LearningResult(it.toString())) }
                                }
                            }
                            composable<Profile> { source ->
                                if (models == null) Placeholder(R.string.profile) {
                                    Action(R.string.settings) { nav.open(source, Settings) }
                                    Button(onClick = { logout(root.session.owner) }) { Text(stringResource(R.string.logout)) }
                                } else {
                                    val vm = viewModel { ProfileViewModel(checkNotNull(account), models.users, models, logout) }
                                    val state by vm.state.collectUiState()
                                    val profile = state.profile
                                    when {
                                        state.error != null -> Failure(state.error) { vm.onAction(ProfileUiAction.Retry) }
                                        profile == null -> kz.lexi.core.designsystem.LexiLoadingState()
                                        else -> ProfileMain(profile.displayName, { nav.open(source, PersonalDetails) },
                                            { nav.open(source, EditPlan) }, { nav.open(source, CompanionPicker) },
                                            { nav.open(source, Notifications) }, { vm.onAction(ProfileUiAction.SignOut) },
                                            { nav.open(source, Appearance) })
                                    }
                                }
                            }
                            composable<Notifications> { source ->
                                if (models != null && account != null) {
                                    val vm = viewModel { SettingsViewModel(account, models.settings) }
                                    val state by vm.state.collectUiState()
                                    val back = { if(nav.active(source)) nav.popBackStack(); Unit }
                                    LaunchedEffect(state.savedVersion) { if(state.savedVersion>0) back() }
                                    state.settings?.let { prefs ->
                                        NotificationSettings(prefs.reminderTime,state.saving,back) {
                                            vm.onAction(ProfileUiAction.UpdateReminder(it))
                                        }
                                    }
                                    Failure(state.error) { vm.onAction(ProfileUiAction.Retry) }
                                }
                            }
                            composable<PersonalDetails> { source ->
                                if (models != null && account != null) {
                                    val vm = viewModel { ProfileViewModel(account,models.users,models,logout) }
                                    val state by vm.state.collectUiState()
                                    val email by produceState<String?>(null,account.key) { value=startup?.profileEmail(account) }
                                    val back = { if(nav.active(source)) nav.popBackStack(); Unit }
                                    LaunchedEffect(state.savedVersion) { if(state.savedVersion>0) back() }
                                    state.profile?.let { profile ->
                                        PersonalInfo(profile.displayName,email,state.saving,back) {
                                            vm.onAction(ProfileUiAction.Rename(it))
                                        }
                                    }
                                    Failure(state.error) { vm.onAction(ProfileUiAction.Retry) }
                                }
                                else Placeholder(R.string.profile) {
                                    Action(R.string.settings) { nav.open(source, Settings) }
                                    if (root.session.offline) Text(stringResource(R.string.offline_mode))
                                    Button(onClick = { logout(root.session.owner) }) { Text(stringResource(R.string.logout)) }
                                }
                            }
                            composable<Settings> { source ->
                                if (models == null) Placeholder(R.string.settings)
                                else SettingsScreen(viewModel { SettingsViewModel(checkNotNull(account), models.settings) },
                                    root, back = { if (nav.active(source)) nav.popBackStack() },
                                    logout = { if (nav.active(source) && account?.valid() == true) logout(root.session.owner) })
                            }
                        }
                        navigation<LearningGraph>(startDestination = Learning::class) {
                            composable<Learning> { source ->
                                val language = studyLanguage(source.toRoute<Learning>().languageCode)
                                if (language == null) {
                                    Placeholder(R.string.invalid_link)
                                } else {
                                    val finish: (UUID) -> Unit = { id ->
                                        if (nav.active(source) && validId(id.toString()) != null) {
                                            nav.navigate(LearningResult(id.toString())) {
                                                popUpTo<Home> { inclusive = false }
                                                launchSingleTop = true
                                            }
                                        }
                                    }
                                    val route = source.toRoute<Learning>()
                                    val exercise by produceState<Boolean?>(null,source,account?.key?.epoch) {
                                        value = when {
                                            models == null || account == null -> false
                                            route.exercise || route.lessonId != null || route.mode != ExerciseType.Flashcards.name -> true
                                            else -> kz.lexi.data.database.ExerciseStore(models.database)
                                                .active(account.key.owner,account.key.epoch.toString(),language.code,route.mode,null) != null
                                        }
                                    }
                                    if (models == null) lesson(language, finish)
                                    else if (exercise == null) kz.lexi.core.designsystem.LexiLoadingState()
                                    else if (exercise == true) {
                                        ExerciseScreen(viewModel { ExerciseSessionViewModel(checkNotNull(account),
                                            models, source.toRoute<Learning>(), createSavedStateHandle()) },
                                            home = { if (nav.active(source)) nav.popBackStack<Home>(inclusive = false) },
                                            study = { if (nav.active(source) && route.mode == "Notebook") nav.popBackStack()
                                                else if (nav.active(source)) nav.navigate(StudyHub) {
                                                popUpTo<Home> { inclusive = false }
                                                launchSingleTop = true
                                            } })
                                    } else LessonScreen(viewModel { LearningViewModel(checkNotNull(account),
                                        createSavedStateHandle(), language, models.learning, models.words,
                                        models.statistics, models.clock, models.ids, models, source.toRoute<Learning>().lessonId) }, root.companion, { id, rating ->
                                            finalReaction = rating
                                            finish(id)
                                        }) {
                                        if (nav.active(source)) nav.popBackStack<Home>(inclusive = false)
                                    }
                                }
                            }
                            composable<LearningResult> { source ->
                                val id = validId(source.toRoute<LearningResult>().sessionId)
                                if (models != null && id != null) ResultScreen(viewModel {
                                    LearningResultViewModel(checkNotNull(account), createSavedStateHandle(), models)
                                }, root.companion, finalReaction, { finalReaction = null }, home = {
                                    if (nav.active(source)) nav.popBackStack<Home>(inclusive = false)
                                })
                                else Placeholder(if (id == null) R.string.invalid_link else R.string.result) {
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
}
