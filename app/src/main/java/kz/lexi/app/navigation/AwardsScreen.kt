package kz.lexi.app.navigation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.*
import kz.lexi.core.designsystem.*

internal val LocalAwards = compositionLocalOf<AwardsState?> { null }

@Composable
internal fun AwardSummary(section: String, open: () -> Unit) {
    val state = LocalAwards.current ?: return
    val activity = state.activity
    LexiCard(Modifier.fillMaxWidth()) {
        TextButton(open) {
            Text((if(section=="profile") "Менің жетістіктерім" else "Жетістіктер")+" · "+state.detected.size+"/9")
        }
        Text("Күндік серия · "+activity.current+" күн")
        if (section=="home") {
            Award.entries.filterNot { it in state.detected }.maxByOrNull(state::ratio)?.let {
                Text(it.title+" · "+state.values[it]+"/"+it.goal)
                LexiProgressBar(state.ratio(it),it.title)
            }
        } else {
            Text("Ең ұзақ серия: "+activity.longest+" · Белсенді күндер: "+activity.days)
            if (section=="profile") {
                Text(state.values[Award.Champion].toString()+" XP")
                val latest = state.detected.entries.sortedByDescending { it.value }.take(3)
                if(latest.isNotEmpty()) Text(latest.joinToString(" · ") { it.key.title })
            } else Text("Соңғы 7 күн: "+activity.week.joinToString(" ") { if(it) "●" else "○" })
        }
    }
}

@Composable
internal fun AwardsScreen(state: AwardsState, back: () -> Unit) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableStateOf<Award?>(null) }
    LazyVerticalGrid(GridCells.Fixed(3), contentPadding=PaddingValues(12.dp),
        horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        item(span={ GridItemSpan(3) }) {
            Column {
                TextButton(back) { Text("‹ Артқа") }
                LexiMascot(LocalCompanion.current.type,Modifier.size(82.dp))
                Text("Жетістіктер",Modifier.semantics { heading() },style=LexiType.heading)
                Text("Алынған: "+state.detected.size+"/9 · Күндік серия: "+state.activity.current)
                LexiProgressBar(state.detected.size/9f,"Жинақ")
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("Барлығы","Алынған","Құлыпталған").forEachIndexed { i,label ->
                        LexiChip(label,filter==i,{filter=i})
                    }
                }
            }
        }
        items(Award.entries.filter { filter==0 || (filter==1)==(it in state.detected) },key={it.name}) { award ->
            val owned = award in state.detected
            Surface(onClick={selected=award},shape=LexiShapes.card,
                color=if(owned) Adaptive.selected else Adaptive.panel,contentColor=Adaptive.text) {
                Column(Modifier.padding(9.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    LexiSticker(award.art,size=64.dp)
                    Text(award.title,style=LexiType.label)
                    Text(if(owned) "✓ Алынған" else state.values[award].toString()+"/"+award.goal,style=LexiType.caption)
                    LexiProgressBar(if(owned) 1f else state.ratio(award),award.title)
                }
            }
        }
    }
    selected?.let { item ->
        LexiDialog({selected=null},title={Text(item.title)},text={
            Column(Modifier.verticalScroll(rememberScrollState())) {
                LexiSticker(item.art,size=130.dp)
                Text(item.rule)
                val value = state.values.getValue(item)
                Text("Қазіргі көрсеткіш: "+value+" / "+item.goal)
                val detected = state.detected[item]
                if (detected == null) Text("Құлыпталған · Қалды: "+(item.goal-value).coerceAtLeast(0))
                else Text("Алынған · Анықталған күн: "+Instant.ofEpochMilli(detected).atZone(ZoneId.systemDefault()).toLocalDate())
            }
        },confirmButton={TextButton({selected=null}) { Text("Жабу") }})
    }
}

@Composable
internal fun AwardCelebration(items: List<Award>, dismiss: () -> Unit) {
    val actor = remember { MascotAnimationController() }
    LaunchedEffect(Unit) { actor.send(MascotEvent.Correct) }
    LexiDialog(dismiss,title={Text("Жаңа жетістік!")},text={
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),horizontalAlignment=Alignment.CenterHorizontally) {
            Box(Modifier.background(Brush.radialGradient(listOf(Adaptive.Peach,Color.Transparent)))) {
                LexiAnimatedSticker(items.first().art,StickerMotion.RewardPop,size=128.dp)
            }
            LexiMascot(LocalCompanion.current.type,Modifier.size(72.dp),actor)
            Text(items.joinToString(" · ") { it.title },style=LexiType.button)
        }
    },confirmButton={TextButton(dismiss) { Text("Керемет!") }})
}
