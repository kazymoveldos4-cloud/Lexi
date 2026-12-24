package kz.lexi.app.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kz.lexi.app.R
import kz.lexi.core.designsystem.*

@Composable
internal fun StudyLanding(language: String, start: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(LexiSpace.s16)) {
        LexiTopBar(stringResource(R.string.study_tab), insets = WindowInsets(0))
        Column(Modifier.padding(horizontal = LexiSpace.screen),
            verticalArrangement = Arrangement.spacedBy(LexiSpace.s20)) {
            LexiBentoCard(Modifier.fillMaxWidth(), Adaptive.Lilac) {
                Text(language, style = LexiType.label)
                LexiMascot(LocalCompanion.current.type, Modifier.align(Alignment.CenterHorizontally).size(164.dp))
                Text(stringResource(R.string.study_deck), style = LexiType.heading)
                Spacer(Modifier.height(LexiSpace.s8))
                Text(stringResource(R.string.study_hint), style = LexiType.body)
            }
            LexiPrimaryButton(stringResource(R.string.study_begin), start)
            Spacer(Modifier.height(LexiSpace.s8))
        }
    }
}
