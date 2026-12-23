package kz.lexi.app.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kz.lexi.app.R
import kz.lexi.core.model.Language
import kz.lexi.feature.onboarding.OnboardingUiAction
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
internal fun OnboardingRoute(onComplete: (Language) -> Unit) {
    val vm: OnboardingViewModel = viewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    val complete by rememberUpdatedState(onComplete)
    LaunchedEffect(owner, state.completed) {
        if (state.completed) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            state.selectedLanguage?.let(complete)
        }
    }
    Page(R.string.choose_language) {
        Language.studyLanguages.forEach { language ->
            val selected = state.selectedLanguage == language
            Row(
                Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) {
                    vm.onAction(OnboardingUiAction.Select(language.code))
                }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected, onClick = null)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(labels.getValue(language)))
            }
        }
        Button(
            enabled = state.selectedLanguage != null && !state.completed,
            onClick = { vm.onAction(OnboardingUiAction.Continue) },
        ) { Text(stringResource(R.string.next_step)) }
    }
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
