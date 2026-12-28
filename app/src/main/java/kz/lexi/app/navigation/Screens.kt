package kz.lexi.app.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kz.lexi.app.R
import kz.lexi.core.model.Language
import kz.lexi.feature.onboarding.*
import kz.lexi.feature.onboarding.OnboardingViewModel

internal val labels = mapOf(
    Language.KAZAKH to R.string.kk_language,
    Language.ENGLISH to R.string.english,
    Language.SPANISH to R.string.spanish,
    Language.GERMAN to R.string.german,
    Language.FRENCH to R.string.french,
    Language.TURKISH to R.string.turkish,
    Language.KOREAN to R.string.korean,
)

@Composable
internal fun Page(@StringRes title: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.headlineSmall)
        content()
    }
}

@Composable
internal fun Action(@StringRes label: Int, click: () -> Unit) {
    Button(onClick = click) { Text(stringResource(label)) }
}

@Composable
internal fun OnboardingRoute(
    repository: OnboardingRepository?, back: () -> Unit, editing: Boolean = false, onComplete: (Language) -> Unit,
) {
    val vm: OnboardingViewModel = viewModel { OnboardingViewModel(createSavedStateHandle(), repository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val exit by rememberUpdatedState(back)
    val done by rememberUpdatedState(onComplete)
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, vm) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            vm.effects.collect {
                when (it) {
                    OnboardingEffect.Exit -> exit()
                    is OnboardingEffect.Submitted -> done(it.language)
                }
            }
        }
    }
    androidx.activity.compose.BackHandler { vm.onAction(OnboardingUiAction.Back) }
    PersonalizedOnboarding(state, editing, vm::onAction, if (editing) null else back)
}

@Composable
internal fun HomePreviewRoute(search: () -> Unit, learn: (Language) -> Unit) {
    Page(R.string.home) {
        Text(stringResource(R.string.not_ready))
        Action(R.string.search, search)
        Text(stringResource(R.string.learning))
        Language.studyLanguages.forEach { language ->
            Action(labels.getValue(language)) { learn(language) }
        }
    }
}

@Composable
internal fun Placeholder(@StringRes title: Int, actions: @Composable () -> Unit = {}) {
    Page(title) {
        Text(stringResource(R.string.not_ready))
        actions()
    }
}
