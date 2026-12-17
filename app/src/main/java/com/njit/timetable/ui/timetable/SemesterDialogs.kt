package com.njit.timetable.ui.timetable

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.njit.timetable.TimetableApplication
import com.njit.timetable.data.local.*
import com.njit.timetable.data.remote.AcademicTerm
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

@Composable
fun SemesterDialog(app: TimetableApplication, close: () -> Unit) {
    val user by app.semesters.user.collectAsState(initial = -1L)
    if (user < 0) return
    val list by remember(user) { app.database.semesters().all(user) }.collectAsState(initial=null)
    val terms = list ?: return
    key(user) {
        val active = terms.firstOrNull { it.active }
        val scope = rememberCoroutineScope()
        var mode by rememberSaveable { mutableStateOf(if(active==null) "first" else "list") }
        var year by rememberSaveable { mutableIntStateOf(0) }
        var half by rememberSaveable { mutableIntStateOf(0) }
        var choosing by rememberSaveable { mutableStateOf("") }
        var start by rememberSaveable { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf("") }
        val legacy by produceState<Pair<Int,String>?>(null) {
            val count=app.database.semesters().legacyCount(user)
            value = count to if(count>0) app.settingsStore.semesterStart.first()?.takeIf { runCatching { LocalDate.parse(it) }.isSuccess }.orEmpty() else ""
        }
        val context = LocalContext.current
        fun save(draft: Semester) {
            if(busy) return
            busy=true
            scope.launch {
                try {
                    app.semesters.save(draft,if(mode=="edit") active else null)
                    close()
                } catch(e: CancellationException) { throw e }
                catch(e: Exception) { error=if(e is IllegalArgumentException) "请检查学年、学期和开学日期" else "该学期已存在或档案有变，请重新选择" }
                finally { busy=false }
            }
        }
        fun form(edit: Semester?) {
            mode=if(edit==null) "add" else "edit"
            year=edit?.year ?: 0
            half=edit?.half ?: 0
            start=edit?.start.orEmpty()
            error=""
        }
        val years=AcademicTerm.yearLabels(LocalDate.now())
        val halves=listOf("第一学期","第二学期")
        // 在同一个对话框内切换内容，避免把全屏底部面板挂在对话框窗口上。
        if (choosing.isNotEmpty()) {
            val forYear = choosing=="学年"
            val options = if(forYear) years else halves
            val selected = if(forYear) year-AcademicTerm.FIRST_YEAR else half-1
            AlertDialog(onDismissRequest={ choosing="" },title={ Text("选择$choosing") },
                text={
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        options.forEachIndexed { index, option ->
                            val checked = index==selected
                            Surface(shape=MaterialTheme.shapes.medium,
                                color=if(checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
                                Row(Modifier.fillMaxWidth().selectable(checked,role=Role.RadioButton,onClick={
                                    if(forYear) year=AcademicTerm.FIRST_YEAR+index else half=index+1
                                    choosing=""
                                }).heightIn(min=52.dp).padding(horizontal=12.dp,vertical=8.dp),
                                    verticalAlignment=Alignment.CenterVertically) {
                                    Text(option,Modifier.weight(1f),style=MaterialTheme.typography.bodyLarge)
                                    RadioButton(selected=checked,onClick=null)
                                }
                            }
                        }
                    }
                }, confirmButton={ TextButton(onClick={choosing=""}) { Text("取消") } })
        } else AlertDialog(onDismissRequest={ if(!busy) close() }, title={ Text(when(mode) {
            "edit" -> "修改当前学期"
            "add" -> "新建学期"
            "first" -> "设置首个学期"
            else -> "学期管理"
        }) }, text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                if(user==0L) Text("访客课表 · 各账号的学期独立保存")
                if(mode=="list") {
                    for (item in terms) {
                        Surface(onClick={ if(!item.active) save(item) },enabled=!busy,
                            color=if(item.active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            shape=MaterialTheme.shapes.medium) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Text((if(item.active) "当前 · " else "")+item.label,style=MaterialTheme.typography.titleSmall)
                                Text("${item.start} 开学",style=MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    TextButton(onClick={form(active)}) { Text("修改当前学期和开学日期") }
                    active?.let { UndoButtons(app,it,close) }
                } else {
                    if(mode=="first" && (legacy?.first ?: 0)>0) {
                        Text("已有 ${legacy?.first} 条课程，保存后将归入所选学期。请核对旧日期。")
                        legacy?.second?.takeIf { it.isNotBlank() }?.let { old ->
                            TextButton(onClick={start=old}) { Text("沿用原开学日期 $old") }
                        }
                    }
                    if(mode=="edit") Text("只修改当前档案。新学期请另建，以免改变原课程归属。")
                    if(mode=="add") Text("新学期从空课表开始。你可以随时切回原学期。")
                    SemesterField("学年",years.getOrNull(year-AcademicTerm.FIRST_YEAR)) { choosing="学年" }
                    SemesterField("学期",halves.getOrNull(half-1)) { choosing="学期" }
                    SemesterField("开学日期",start.takeIf { it.isNotEmpty() }) {
                        val initial=if(start.isEmpty()) LocalDate.now() else LocalDate.parse(start)
                        DatePickerDialog(context,{_,y,m,d -> start=LocalDate.of(y,m+1,d).toString() },
                            initial.year,initial.monthValue-1,initial.dayOfMonth).show()
                    }
                    val hint=if(start.isEmpty()) "" else "第 1 周周一为 ${LocalDate.parse(start).with(java.time.DayOfWeek.MONDAY)}。"
                    Text("${hint}周数随课表和考试安排自动调整。",style=MaterialTheme.typography.bodySmall)
                }
                if(error.isNotEmpty()) Text(error,color=MaterialTheme.colorScheme.error)
            }
        },confirmButton={
            if(mode=="list") TextButton(onClick={form(null)},enabled=!busy) { Text("新建学期") }
            else TextButton(enabled=!busy && year>0 && half>0 && start.isNotBlank() && legacy!=null,
                onClick={ save(if(mode=="edit" && active!=null) active.copy(year=year,half=half,start=start)
                    else Semester(userId=user,year=year,half=half,start=start)) }) { Text("保存并使用") }
        },dismissButton={ TextButton(enabled=!busy,onClick={
            if(mode=="edit" || mode=="add") { mode="list"; error="" } else close()
        }) { Text(if(mode=="list") "完成" else "取消") } })
    }
}

@Composable
private fun SemesterField(label:String, value:String?, onClick:()->Unit) {
    OutlinedCard(onClick=onClick,modifier=Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min=52.dp).padding(horizontal=12.dp,vertical=10.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(label,style=MaterialTheme.typography.bodyMedium)
            Text(value ?: "请选择",Modifier.weight(1f),style=MaterialTheme.typography.titleSmall,
                textAlign=androidx.compose.ui.text.style.TextAlign.End,
                color=if(value==null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,null)
        }
    }
}

@Composable
private fun UndoButtons(app:TimetableApplication, term: Semester, close:()->Unit) {
    var undo by remember(term) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    val sources=mapOf("ZHENG_FANG" to "教务","OULU_IMPORT" to "奥卢")
    for ((source,label) in sources) {
        val history by remember(term,source) {
            app.database.cacheDao().observe(term.userId,"undo:${term.id}:$source")
        }.collectAsState(initial=emptyList())
        if(history.isNotEmpty()) TextButton(onClick={undo=source}) { Text("撤销上次${label}课表更新") }
    }
    if(undo.isNotEmpty()) AlertDialog(onDismissRequest={ if(!busy) undo="" },
        title={ Text("恢复更新前的${sources[undo]}课表？") },
        text={ Text(if(error) "课表已变更，请重新打开学期管理。" else "只影响${term.label}的${sources[undo]}课程。首次导入会恢复为空，撤销后无法重做。") },
        confirmButton={ TextButton(enabled=!busy && !error,onClick={
            busy=true
            scope.launch {
                try { app.accounts.undo(term,undo);close() }
                catch(e:CancellationException) { throw e }
                catch(_:Exception) { error=true;busy=false }
            }
        }) { Text("确认撤销") } },dismissButton={ TextButton(enabled=!busy,onClick={undo="";error=false}) { Text("取消") } })
}

@Composable
fun ScheduleDialog(plan: SchedulePreview, busy: Boolean, error: String?, confirm:()->Unit, cancel:()->Unit) {
    val diff=plan.diff
    var accepted by remember(plan) { mutableStateOf(false) }
    AlertDialog(onDismissRequest={ if(!busy) cancel() },title={ Text("核对${plan.sourceName}课表") },
        text={
            Column(Modifier.width(320.dp).heightIn(max=480.dp)) {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f,fill=false).padding(vertical=6.dp)) {
                    item {
                        Text(plan.semester.label,style=MaterialTheme.typography.titleSmall)
                        Text("${diff.oldCount} → ${diff.newCount} 次课 · 仅替换本学期${plan.sourceName}课程")
                        if(plan.rows.isEmpty()) Text("没有有效课程，已保留原课表。",color=MaterialTheme.colorScheme.error)
                        if(diff.reduced) Text("课程减少至少四分之一，请核对是否返回完整。",color=MaterialTheme.colorScheme.error)
                        if(diff.removedWeeks.isNotEmpty()) Text("整周缺课 · "+formatWeeks(diff.removedWeeks),color=MaterialTheme.colorScheme.error)
                        if(plan.beyond>0) Text("本次课表排至第 ${plan.beyond} 周。")
                        if(plan.issues.isNotEmpty()) Text("未识别 ${plan.issues.size} 条，确认后可在手动课程中修正。",color=MaterialTheme.colorScheme.error)
                    }
                    items(plan.issues.size) { Text(plan.issues[it].message,color=MaterialTheme.colorScheme.error) }
                    items(diff.changes.size) {
                        Text(diff.changes[it],Modifier.padding(vertical=8.dp),style=MaterialTheme.typography.bodyMedium)
                        HorizontalDivider()
                    }
                    if(diff.changes.isEmpty() && plan.rows.isNotEmpty()) item { Text("上课安排没有变化") }
                }
                if(plan.risk && plan.rows.isNotEmpty()) Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(accepted,onCheckedChange={accepted=it})
                    Text("已核对缺失或未识别的课程")
                }
                error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            }
        }, confirmButton={ TextButton(enabled=!busy && plan.canConfirm(accepted),onClick=confirm) { Text("确认更新") } },
        dismissButton={ TextButton(enabled=!busy,onClick=cancel) { Text("保留原课表") } })
}
