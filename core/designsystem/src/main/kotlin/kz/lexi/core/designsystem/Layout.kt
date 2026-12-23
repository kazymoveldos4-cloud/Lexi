package kz.lexi.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun LexiTopBar(
    title: String, modifier: Modifier = Modifier,
    insets: WindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
    navigation: @Composable () -> Unit = {}, actions: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().windowInsetsPadding(insets).padding(horizontal = LexiSpace.screen)
            .heightIn(min = LexiSpace.touch),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        navigation()
        Text(title, Modifier.weight(1f).semantics { heading() }, style = LexiType.heading)
        actions()
    }
}

data class LexiTab(val label: String, val sticker: Sticker)

@Composable
fun LexiBottomNavigation(
    tabs: List<LexiTab>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier,
) {
    Surface(
        modifier.fillMaxWidth().navigationBarsPadding().imePadding()
            .padding(horizontal = LexiSpace.s16, vertical = LexiSpace.s8),
        shape = LexiShapes.navigation, color = LexiColors.panel,
    ) {
        Row(
            Modifier.selectableGroup().padding(LexiSpace.s4).height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(LexiSpace.s4),
        ) {
            tabs.forEachIndexed { index, item ->
                val selected = selectedIndex == index
                val color by animateColorAsState(
                    if (selected) LexiColors.selected else LexiColors.panel, tween(LexiMotion.Micro),
                )
                Surface(
                    Modifier.weight(1f).fillMaxHeight(), shape = LexiShapes.tab,
                    color = color, contentColor = if (selected) LexiColors.text else LexiColors.supporting,
                ) {
                    Column(
                        Modifier.selectable(selected, role = Role.Tab) { onSelect(index) }
                            .heightIn(min = 60.dp).padding(vertical = LexiSpace.s4),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        LexiCharacterBadge(item.sticker)
                        Text(item.label, style = LexiType.caption, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatePanel(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().padding(LexiSpace.screen).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(LexiSpace.s12), content = content,
    )
}

@Composable
fun LexiLoadingState(modifier: Modifier = Modifier, message: String = stringResource(R.string.lexi_loading)) {
    StatePanel(modifier) {
        CircularProgressIndicator()
        Text(message, style = LexiType.body)
    }
}

@Composable
fun LexiEmptyState(message: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    StatePanel(modifier) {
        Text(message, style = LexiType.body, textAlign = TextAlign.Center)
        action()
    }
}

@Composable
fun LexiErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    StatePanel(modifier) {
        LexiCard(color = LexiColors.errorContainer) {
            Text(message, Modifier.semantics { error(message) }, style = LexiType.body)
        }
        LexiSecondaryButton(stringResource(R.string.lexi_retry), onRetry, enabled = enabled)
    }
}
