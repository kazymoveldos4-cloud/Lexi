package kz.lexi.app.navigation

import android.app.TimePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kz.lexi.core.designsystem.*
import kz.lexi.core.model.Language
import kz.lexi.feature.onboarding.*
import kz.lexi.feature.profile.*

@Composable
internal fun SettingsPage(title: String, back: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
        val viewport = maxHeight
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min=viewport)
            .padding(horizontal=24.dp).padding(top=16.dp,bottom=32.dp)) {
            if (title.isNotEmpty()) LibraryHeader(title,back)
            else IconButton(back,Modifier.background(Adaptive.panel,RoundedCornerShape(22.dp))
                .semantics { contentDescription="Артқа" }) { Text("‹",style=LexiType.heading) }
            Spacer(Modifier.height(30.dp))
            content()
        }
    }
}

@Composable
private fun ColumnScope.SaveSetting(enabled: Boolean, save: () -> Unit) {
    Spacer(Modifier.weight(1f))
    Button(save,Modifier.fillMaxWidth().padding(top=18.dp).heightIn(min=56.dp),enabled=enabled,
        shape=RoundedCornerShape(18.dp),colors=ButtonDefaults.buttonColors(containerColor=libraryAccent,contentColor=Color.White)) {
        Text("Сақтау",style=LexiType.button)
    }
}

@Composable
private fun Label(text: String) {
    Text(text,Modifier.padding(bottom=8.dp),color=Adaptive.supporting,style=LexiType.label)
}

@Composable
private fun FieldValue(label: String, value: String, numeric: Boolean=false, edit: (String)->Unit) {
    Label(label)
    TextField(value,edit,Modifier.fillMaxWidth().padding(bottom=18.dp).heightIn(min=58.dp)
        .semantics { contentDescription=label },singleLine=true,shape=RoundedCornerShape(18.dp),
        keyboardOptions=KeyboardOptions(keyboardType=if(numeric) KeyboardType.Number else KeyboardType.Text),
        colors=TextFieldDefaults.colors(focusedContainerColor=Adaptive.panel,unfocusedContainerColor=Adaptive.panel,
            focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent),
        textStyle=LexiType.button.copy(color=Adaptive.text))
}

@Composable
internal fun PersonalInfo(initial: String,email: String?,busy: Boolean,back: ()->Unit,save: (String)->Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    SettingsPage("Жеке мәліметтер",back) {
        FieldValue("Аты",name) { name=it }
        Label("Электрондық пошта")
        Panel(58,radius=18) { Text(email ?: "Қолжетімсіз",style=LexiType.button) }
        val valid = name.isNotBlank() && name.trim().let { it.codePointCount(0,it.length)<=80 }
        if (!valid) Text("Атыңыз 1–80 таңбадан тұруы керек",color=MaterialTheme.colorScheme.error)
        SaveSetting(valid && !busy) { save(name.trim()) }
    }
}

@Composable
private fun <T> Selection(title: String,current: T,options: List<T>,label: @Composable (T)->String,select: (T)->Unit) {
    var expanded by remember { mutableStateOf(false) }
    Label(title)
    Box(Modifier.padding(bottom=18.dp)) {
        Panel(58,radius=18,click={expanded=true}) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(label(current),Modifier.weight(1f),style=LexiType.button)
                Text("⌄")
            }
        }
        DropdownMenu(expanded,{expanded=false}) {
            options.forEach { item ->
                DropdownMenuItem(text={Text(label(item))},onClick={select(item);expanded=false})
            }
        }
    }
}

@Composable
internal fun StudySettings(plan: LearningPreferences,goal: Int,busy: Boolean,back: ()->Unit,
    advanced: () -> Unit,save: (LearningPreferences,Int)->Unit) {
    var language by rememberSaveable { mutableStateOf(requireNotNull(plan.language)) }
    var level by rememberSaveable { mutableStateOf(requireNotNull(plan.level)) }
    var duration by rememberSaveable { mutableStateOf(requireNotNull(plan.time)) }
    var count by rememberSaveable { mutableStateOf(goal.toString()) }
    SettingsPage("Оқу параметрлері",back) {
        Selection("Үйренетін тіл",language,Language.studyLanguages,{it.localName()}) { language=it }
        Selection("Тіл деңгейі",level,ProficiencyLevel.entries,{if(it==ProficiencyLevel.Unknown) "Білмеймін" else it.name}) { level=it }
        FieldValue("Күндік мақсат · сөз",count,true) { count=it.filter(Char::isDigit) }
        Selection("Оқу уақыты",duration,DailyStudyDuration.entries,{"${it.minutes} минут"}) { duration=it }
        TextButton(advanced,enabled=!busy) { Text("Қосымша баптаулар") }
        SaveSetting(!busy && (count.toIntOrNull() ?: 0)>0) {
            save(plan.copy(language=language,level=level,time=duration),count.toInt())
        }
    }
}

@Composable
internal fun AppearanceSettings(initial: MascotChoice,busy: Boolean,back: ()->Unit,save: (MascotChoice)->Unit) {
    var theme by rememberSaveable { mutableStateOf(initial.theme) }
    SettingsPage("Көрініс",back) {
        listOf(MascotTheme.System to "Жүйе",MascotTheme.Light to "Ашық",MascotTheme.Dark to "Қараңғы").forEach { (value,label) ->
            Panel(62,Modifier.padding(bottom=14.dp).semantics { selected=theme==value },radius=18,click={theme=value}) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(label,Modifier.weight(1f),style=LexiType.button)
                    RadioButton(theme==value,null,colors=RadioButtonDefaults.colors(selectedColor=libraryAccent))
                }
            }
        }
        SaveSetting(!busy) { save(initial.copy(theme=theme)) }
    }
}

@Composable
internal fun NotificationSettings(initial: LocalTime?,busy: Boolean,back: ()->Unit,save: (LocalTime?)->Unit) {
    var enabled by rememberSaveable { mutableStateOf(initial!=null) }
    var minutes by rememberSaveable { mutableIntStateOf(initial?.let { it.hour*60+it.minute } ?: 1140) }
    val time=LocalTime.of(minutes/60,minutes%60)
    var picker by rememberSaveable { mutableStateOf(false) }
    val context=LocalContext.current
    if(picker) DisposableEffect(context) {
        val dialog=TimePickerDialog(context,{ _,h,m -> minutes=h*60+m },time.hour,time.minute,true)
        dialog.setOnDismissListener { picker=false }
        dialog.show()
        onDispose { dialog.dismiss() }
    }
    SettingsPage("Хабарландырулар",back) {
        Label("Күнделікті еске салу")
        Panel(58,radius=18) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(if(enabled) "Қосулы" else "Өшірулі",Modifier.weight(1f),style=LexiType.button)
                Switch(enabled,{enabled=it},Modifier.semantics { contentDescription="Күнделікті еске салу" },
                    colors=SwitchDefaults.colors(checkedTrackColor=libraryAccent))
            }
        }
        Spacer(Modifier.height(18.dp))
        Label("Еске салу уақыты")
        Panel(58,radius=18,click=if(enabled) ({picker=true}) else null) {
            Text(if(enabled) time.format(DateTimeFormatter.ofPattern("HH:mm")) else "—",style=LexiType.button)
        }
        if(enabled) {
            Text("Уақыт сақталады. Хабарландыруды жіберу әлі қосылмаған.",Modifier.padding(top=12.dp),style=LexiType.label)
            if(android.os.Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) Text("Хабарландыруға рұқсат жоқ.",style=LexiType.label)
        }
        SaveSetting(!busy) { save(time.takeIf { enabled }) }
    }
}
