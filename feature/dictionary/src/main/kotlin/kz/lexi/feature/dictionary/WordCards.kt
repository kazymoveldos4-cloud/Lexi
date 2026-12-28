package kz.lexi.feature.dictionary

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.lexi.core.designsystem.*
import kz.lexi.core.model.Word


@Composable
fun VocabularySummary(total: Long, due: Long) {
    Surface(shape = LexiShapes.hero, color = Adaptive.Lilac) {
        Row(Modifier.fillMaxWidth().heightIn(min = 145.dp).padding(LexiSpace.s20),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.v4_word_cards_total, total), style = LexiType.display.copy(fontSize = 36.sp))
                Text(stringResource(R.string.v4_word_cards_due, due), style = LexiType.label)
            }
            LexiMascot(LocalCompanion.current.type, Modifier.size(84.dp))
        }
    }
}

@Composable
fun WordTile(word: Word, index: Int, mastery: Int?, open: () -> Unit) {
    val fill = when (index % 3) {
        0 -> Adaptive.Lime
        1 -> Adaptive.Sky
        else -> Adaptive.Peach
    }
    Surface(onClick = open, shape = LexiShapes.card, color = fill) {
        Row(Modifier.fillMaxWidth().heightIn(min = 74.dp).padding(horizontal = LexiSpace.s16, vertical = LexiSpace.s12),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(word.text, style = LexiType.button)
                Text(word.translation, style = LexiType.label)
                if (mastery != null) Text(stringResource(R.string.v4_word_cards_mastery, mastery), style = LexiType.caption)
            }
            Text("›", Modifier.clearAndSetSemantics {}, style = LexiType.heading)
        }
    }
}

@Composable
fun WordHero(text: String, translation: String?, transcription: String?, definition: String?) {
    Surface(shape = LexiShapes.hero, color = Adaptive.Peach) {
        Column(Modifier.fillMaxWidth().heightIn(min = 255.dp).padding(LexiSpace.s20)) {
            Text(text, Modifier.semantics { heading() }, style = LexiType.display)
            if (!transcription.isNullOrBlank()) Text(transcription, style = LexiType.button)
            Spacer(Modifier.height(LexiSpace.s24))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(translation.orEmpty(), Modifier.weight(1f), style = LexiType.heading)
                LexiMascot(LocalCompanion.current.type, Modifier.size(72.dp), active = false, onTap = null)
            }
        }
    }
    if (!definition.isNullOrBlank()) {
        Text(stringResource(R.string.v4_word_cards_definition), style = LexiType.button)
        LexiCard(Modifier.fillMaxWidth()) { Text(definition) }
    }
}
