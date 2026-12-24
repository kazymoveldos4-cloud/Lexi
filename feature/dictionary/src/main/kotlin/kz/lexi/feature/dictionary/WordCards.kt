package kz.lexi.feature.dictionary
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
    Surface(shape = LexiShapes.hero, color = LexiColors.Lilac) {
        Row(Modifier.fillMaxWidth().heightIn(min = 145.dp).padding(LexiSpace.s20),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("$total сөз", style = LexiType.display.copy(fontSize = 36.sp))
                Text("$due сөз қайталауға дайын", style = LexiType.label)
            }
            LexiCharacterBadge(Sticker.Book, size = 92.dp)
        }
    }
}

@Composable
fun WordTile(word: Word, index: Int, mastery: Int?, open: () -> Unit) {
    val fill = when (index % 3) {
        0 -> LexiColors.Lime
        1 -> LexiColors.Sky
        else -> LexiColors.Peach
    }
    Surface(onClick = open, shape = LexiShapes.card, color = fill) {
        Row(Modifier.fillMaxWidth().heightIn(min = 74.dp).padding(horizontal = LexiSpace.s16, vertical = LexiSpace.s12),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(word.text, style = LexiType.button)
                Text(word.translation, style = LexiType.label)
                if (mastery != null) Text("Меңгеру деңгейі $mastery%", style = LexiType.caption)
            }
            Text("›", Modifier.clearAndSetSemantics {}, style = LexiType.heading)
        }
    }
}

@Composable
fun WordHero(text: String, translation: String?, transcription: String?, definition: String?) {
    Surface(shape = LexiShapes.hero, color = LexiColors.Peach) {
        Column(Modifier.fillMaxWidth().heightIn(min = 255.dp).padding(LexiSpace.s20)) {
            Text(text, Modifier.semantics { heading() }, style = LexiType.display)
            if (!transcription.isNullOrBlank()) Text(transcription, style = LexiType.button)
            Spacer(Modifier.height(LexiSpace.s24))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(translation.orEmpty(), Modifier.weight(1f), style = LexiType.heading)
                LexiCharacterBadge(Sticker.Pencil, size = 108.dp)
            }
        }
    }
    if (!definition.isNullOrBlank()) {
        Text("Анықтамасы", style = LexiType.button)
        LexiCard(Modifier.fillMaxWidth()) { Text(definition) }
    }
}
