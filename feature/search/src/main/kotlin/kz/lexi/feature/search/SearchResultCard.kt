package kz.lexi.feature.search
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kz.lexi.core.designsystem.*
import kz.lexi.domain.repository.DictionaryEntry

@Composable
fun SearchResultCard(entry: DictionaryEntry, open: () -> Unit) {
    Surface(onClick = open, shape = LexiShapes.hero, color = LexiColors.Lime) {
        Row(Modifier.fillMaxWidth().heightIn(min = 160.dp).padding(LexiSpace.s20),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(entry.text, style = LexiType.heading)
                entry.translation?.let { Text(it, style = LexiType.body, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.height(LexiSpace.s16))
                Text("Толығырақ  ›", style = LexiType.label)
            }
            LexiCharacterBadge(Sticker.Pencil, size = 96.dp)
        }
    }
}
