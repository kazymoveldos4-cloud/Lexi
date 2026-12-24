package kz.lexi.feature.search

import androidx.compose.ui.res.stringResource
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
    Surface(onClick = open, shape = LexiShapes.hero, color = Adaptive.Lime) {
        Row(Modifier.fillMaxWidth().heightIn(min = 160.dp).padding(LexiSpace.s20),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(entry.text, style = LexiType.heading)
                entry.translation?.let { Text(it, style = LexiType.body, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.height(LexiSpace.s16))
                Text(stringResource(R.string.v4_search_result_card_details), style = LexiType.label)
            }
            LexiMascot(LocalCompanion.current.type, Modifier.size(72.dp), active = false, onTap = null)
        }
    }
}
