package kz.lexi.core.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun LexiPrimaryButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, loading: Boolean = false,
    fill: Color = Adaptive.action, foreground: Color = MaterialTheme.colorScheme.onPrimary,
) = ActionButton(text, onClick, modifier, enabled, loading, fill, foreground)

@Composable
fun LexiSecondaryButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, loading: Boolean = false,
) = ActionButton(text, onClick, modifier, enabled, loading, Adaptive.selected, Adaptive.text)

@Composable
private fun ActionButton(
    text: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean, loading: Boolean,
    fill: Color, foreground: Color,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .97f else 1f, tween(LexiMotion.Press))
    val busy = stringResource(R.string.lexi_loading)
    Button(
        onClick = onClick, enabled = enabled && !loading, interactionSource = source,
        modifier = modifier.fillMaxWidth().heightIn(min = LexiSpace.primaryHeight).scale(scale).semantics {
            if (loading) stateDescription = busy
        },
        shape = LexiShapes.pill,
        colors = ButtonDefaults.buttonColors(
            containerColor = fill, contentColor = foreground,
            disabledContainerColor = Adaptive.disabled, disabledContentColor = Adaptive.supporting,
        ),
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(LexiSpace.s20), color = LocalContentColor.current)
            Spacer(Modifier.width(LexiSpace.s8))
        }
        Text(text, style = LexiType.button, textAlign = TextAlign.Center)
    }
}

@Composable
fun LexiIconButton(
    description: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, icon: @Composable () -> Unit,
) {
    IconButton(
        onClick = onClick, enabled = enabled,
        modifier = modifier.sizeIn(minWidth = LexiSpace.touch, minHeight = LexiSpace.touch)
            .semantics { contentDescription = description },
        content = icon,
    )
}

@Composable
fun LexiTextField(
    value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier,
    enabled: Boolean = true, errorMessage: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    transformation: VisualTransformation = VisualTransformation.None,
    placeholder: String? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Column(modifier) {
        Text(label, style = LexiType.label, color = Adaptive.text, modifier = Modifier.clearAndSetSemantics {})
        Spacer(Modifier.height(LexiSpace.s8))
        TextField(
            value, onValueChange, enabled = enabled, singleLine = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).semantics {
                contentDescription = label
                if (errorMessage != null) error(errorMessage)
            },
            visualTransformation = transformation, keyboardOptions = keyboardOptions,
            placeholder = placeholder?.let { hint -> { Text(hint, color = Adaptive.supporting) } },
            trailingIcon = trailing, shape = LexiShapes.card, textStyle = LexiType.body,
            isError = errorMessage != null,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Adaptive.panel, unfocusedContainerColor = Adaptive.panel,
                disabledContainerColor = Adaptive.disabled, errorContainerColor = Adaptive.errorContainer,
                focusedIndicatorColor = Adaptive.action, unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent, errorIndicatorColor = Color.Transparent,
            ),
        )
        if (errorMessage != null) Text(errorMessage, style = LexiType.label, color = Adaptive.text,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

@Composable
fun LexiPasswordField(
    value: String, onValueChange: (String) -> Unit, visible: Boolean,
    onVisibilityChange: (Boolean) -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, errorMessage: String? = null,
    label: String = stringResource(R.string.lexi_password),
) {
    LexiTextField(
        value, onValueChange, label, modifier, enabled, errorMessage,
        KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        if (visible) VisualTransformation.None else PasswordVisualTransformation(),
    ) {
        TextButton(onClick = { onVisibilityChange(!visible) }, enabled = enabled) {
            Text(stringResource(if (visible) R.string.lexi_hide else R.string.lexi_show))
        }
    }
}

@Composable
fun LexiCard(
    modifier: Modifier = Modifier, color: Color = Adaptive.panel,
    content: @Composable ColumnScope.() -> Unit,
) {
    val visibility = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { visibility.animateTo(1f, tween(LexiMotion.Card)) }
    Surface(modifier.graphicsLayer {
        alpha = visibility.value
        translationY = (1f - visibility.value) * 6.dp.toPx()
    }, shape = LexiShapes.card, color = color, contentColor = Adaptive.text) {
        Column(Modifier.padding(LexiSpace.s16), content = content)
    }
}

@Composable
fun LexiProgressBar(
    progress: Float, description: String, modifier: Modifier = Modifier,
    track: Color = Adaptive.selected,
) {
    val target = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
    val amount by animateFloatAsState(target, tween(LexiMotion.ChartStart))
    LinearProgressIndicator(
        progress = { amount },
        modifier = modifier.fillMaxWidth().height(LexiSpace.progressHeight).semantics { contentDescription = description },
        color = Adaptive.action, trackColor = track, gapSize = 0.dp, drawStopIndicator = {},
    )
}

@Composable
fun LexiChip(
    label: String, selected: Boolean, onClick: () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true,
) {
    FilterChip(
        selected, onClick, { Text(label) }, modifier.heightIn(min = LexiSpace.touch),
        enabled = enabled, shape = LexiShapes.pill, border = null,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Adaptive.panel, selectedContainerColor = Adaptive.selected,
            labelColor = Adaptive.text, selectedLabelColor = Adaptive.text,
        ),
    )
}
