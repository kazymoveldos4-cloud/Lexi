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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import kz.lexi.app.R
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
    var selected by rememberSaveable { mutableStateOf<Award?>(null) }
    LazyVerticalGrid(GridCells.Fixed(3), contentPadding=PaddingValues(horizontal=24.dp,vertical=16.dp),
        horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item(span={ GridItemSpan(3) }) {
            Column {
                LibraryHeader("Жетістіктер",back)
                Text("${state.detected.size} / 9 жетістік",Modifier.padding(vertical=12.dp),
                    style=LexiType.button,color=libraryAccent)
                LinearProgressIndicator({state.detected.size/9f},Modifier.fillMaxWidth().height(8.dp),
                    color=libraryAccent,trackColor=Adaptive.panel,drawStopIndicator={})
                Spacer(Modifier.height(12.dp))
            }
        }
        items(Award.entries,key={it.name}) { award ->
            val owned = award in state.detected
            Surface(onClick={selected=award},shape=androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                color=Adaptive.panel,contentColor=Adaptive.text) {
                Column(Modifier.heightIn(min=141.dp).padding(horizontal=4.dp,vertical=10.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.SpaceBetween) {
                    BadgeArt(award,Modifier.size(64.dp).alpha(if(owned) 1f else .25f))
                    Text(award.title,style=LexiType.label.copy(fontSize=12.sp),textAlign=TextAlign.Center,
                        color=if(owned) Adaptive.text else Adaptive.supporting)
                    if(owned) Text("Алынды",color=libraryAccent,style=LexiType.caption)
                    else Icon(painterResource(R.drawable.award_lock),"Құлыпталған",tint=Adaptive.supporting)
                }
            }
        }
    }
    selected?.let { item ->
        LexiDialog({selected=null},title={Text(item.title)},text={
            Column(Modifier.verticalScroll(rememberScrollState())) {
                BadgeArt(item,Modifier.size(130.dp))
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

private val badgeResources = listOf(R.drawable.award_0,R.drawable.award_1,R.drawable.award_2,
    R.drawable.award_3,R.drawable.award_4,R.drawable.award_5,R.drawable.award_6,R.drawable.award_7,R.drawable.award_8)

@Composable
private fun BadgeArt(item: Award, modifier: Modifier) {
    Image(painterResource(badgeResources[item.ordinal]),null,modifier)
}

@Composable
internal fun AwardCelebration(items: List<Award>, dismiss: () -> Unit) {
    if (items.isEmpty()) return
    var index by rememberSaveable(items) { mutableIntStateOf(0) }
    val choice = LocalCompanion.current
    androidx.compose.ui.window.Dialog(dismiss,properties=androidx.compose.ui.window.DialogProperties(
        usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        LexiScaffold(choice,ScaffoldDefaults.contentWindowInsets,{}) { padding ->
            Box(Modifier.padding(padding)) {
                key(items[index]) {
                    RewardContent(items[index],dismiss) {
                        if (index < items.lastIndex) index++ else dismiss()
                    }
                }
            }
        }
    }
}

@Composable
internal fun RewardContent(item: Award, back: () -> Unit, accept: () -> Unit) {
    val colors = listOf(libraryAccent,Color(0xFFFF9900),Color(0xFF159B58),Color(0xFFE90075))
    val motion = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(item) {
        if (android.animation.ValueAnimator.areAnimatorsEnabled())
            motion.animateTo(1f,androidx.compose.animation.core.tween(1400))
        else motion.snapTo(1f)
    }
    SettingsPage("",back) {
        Spacer(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth().height(268.dp),contentAlignment=Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                repeat(24) { i ->
                    drawCircle(colors[i%4],3.dp.toPx(),androidx.compose.ui.geometry.Offset(
                        size.width*((i*37)%101)/101f,size.height*(((i*17)%23)/23f+motion.value)%size.height))
                }
            }
            BadgeArt(item,Modifier.size(254.dp).scale(.84f+.16f*motion.value))
        }
        Text("Жаңа жетістік!",Modifier.fillMaxWidth(),style=LexiType.display,textAlign=TextAlign.Center)
        Text(item.title,Modifier.fillMaxWidth().padding(vertical=14.dp),style=LexiType.heading,
            color=libraryAccent,textAlign=TextAlign.Center)
        Text(item.rule,Modifier.fillMaxWidth(),style=LexiType.body,textAlign=TextAlign.Center)
        Spacer(Modifier.weight(1f))
        LexiPrimaryButton("Керемет!",accept,fill=libraryAccent,foreground=Color.White)
    }
}
