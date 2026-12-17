package com.njit.timetable.ui.query

import android.app.DatePickerDialog
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.njit.timetable.TimetableApplication
import com.njit.timetable.data.local.entity.AcademicRecord
import com.njit.timetable.data.remote.*
import com.njit.timetable.domain.engine.PeriodTimes
import com.njit.timetable.ui.timetable.TimetableViewModel
import com.njit.timetable.ui.timetable.observeSchedule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.*
import java.time.format.DateTimeFormatter

private const val TTL = 5 * 60_000L

@Composable
private fun QueryPage(
    app:TimetableApplication, title:String, kind:String, selection:String, valid:Boolean,
    back:()->Unit, login:()->Unit, web:()->Unit,
    request:suspend (Long,String)->AcademicRecord, filters:@Composable ()->Unit,
    display:androidx.compose.foundation.lazy.LazyListScope.(List<org.json.JSONObject>,LocalDateTime)->Unit
) {
    val user by app.settingsStore.currentUserId.collectAsState(initial = -1L)
    val token by app.sessionGate.active.collectAsState()
    val base by app.settingsStore.jwglxtBase.collectAsState(initial = null)
    val online = token?.userId == user && user > 0 && base != null
    key(user,selection) {
        val scope = rememberCoroutineScope()
        var snapshot by remember { mutableStateOf<AcademicRecord?>(null) }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        var checked by remember { mutableStateOf(false) }
        var now by remember { mutableStateOf(LocalDateTime.now()) }
        LaunchedEffect(Unit) {
            while (true) { delay(30000); now = LocalDateTime.now() }
        }
        fun refresh() {
            if (!valid || busy || !checked || !online) return
            val startingToken = token
            val url = base ?: return
            busy = true
            error = null
            scope.launch {
                try {
                    snapshot = request(user,url)
                    now = LocalDateTime.now()
                } catch (e:CancellationException) {
                    throw e
                } catch (e:SessionExpiredException) {
                    if (app.sessionGate.active.value?.userId == user && app.sessionGate.active.value == startingToken)
                        app.sessionGate.invalidate()
                    error = "在线会话已失效，请重新登录。"
                } catch (e:QueryUnavailable) {
                    error = e.message
                } catch (e:java.io.IOException) {
                    error = "网络连接失败，请检查网络后再试。"
                } catch (_:Exception) {
                    error = "无法确认教务返回的数据，请到教务原页核对。"
                } finally { busy = false }
            }
        }
        LaunchedEffect(user,selection) {
            snapshot = if (user > 0 && valid) app.database.cacheDao().record(user,kind,selection) else null
            checked = true
        }
        LaunchedEffect(checked,online) {
            if (checked && online && kind == "exam" && snapshot == null) refresh()
        }
        val data = snapshot
        val rows = remember(data) { runCatching { AcademicQuery.items(data?.content ?: "[]") }.getOrNull() }
        val old = data != null && kind == "room" && Duration.between(
            Instant.ofEpochMilli(data.updatedAt),now.atZone(ZoneId.systemDefault()).toInstant()).toMillis() >= TTL
        QueryScaffold(title,back,{ if (!online) login() else refresh() }) { modifier ->
            LazyColumn(modifier,contentPadding = PaddingValues(horizontal=16.dp,vertical=8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Surface(shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) { filters() }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                        if (online) {
                            TextButton(onClick = web,enabled = !busy) { Text("教务原页") }
                            Button(onClick = { refresh() },enabled = !busy && valid && checked) {
                                Text(if (kind=="exam") "刷新考试安排" else "查询空教室")
                            }
                        } else Button(onClick = login) { Text("登录教务") }
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (!online) Text("当前没有已验证的在线会话。登录后可查询，已有缓存仍可查看。",style=MaterialTheme.typography.bodySmall)
                    error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
                    if (data != null) {
                        val stamp = Instant.ofEpochMilli(data.updatedAt).atZone(ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                        val label = if (old || error!=null || !online) "历史查询" else "上次更新"
                        Text("$label  $stamp" + if (old) " · 已超过 5 分钟，请重新查询" else "",
                            color=if (old) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            style=MaterialTheme.typography.labelMedium)
                        if (rows == null) Text("缓存无法读取，请重新查询")
                        else if (rows.isEmpty()) Text(if (kind=="exam") "该学期暂无考试安排" else "该时段没有查询到空教室")
                    }
                }
                if (data != null && !rows.isNullOrEmpty()) display(rows,now)
            }
        }
    }
}

@Composable
fun ExamScreen(app:TimetableApplication, back:()->Unit, login:()->Unit, web:()->Unit) {
    val configured by app.semesters.active.collectAsState(initial=null)
    val selected=configured ?: return
    var half by androidx.compose.runtime.saveable.rememberSaveable(selected.id) { mutableIntStateOf(selected.half) }
    var year by androidx.compose.runtime.saveable.rememberSaveable(selected.id) { mutableIntStateOf(selected.year) }
    val term=AcademicTerm(year,half)
    val years = AcademicTerm.yearLabels(LocalDate.now())
    val terms = listOf("第一学期","第二学期")
    QueryPage(app,"考试安排","exam",term.key,true,back,login,web,
        { uid,base -> app.academic.exams(uid,base,term) }, {
            PickerRow("学年",years[term.year-AcademicTerm.FIRST_YEAR],years) { year=AcademicTerm.FIRST_YEAR+it }
            PickerRow("学期",terms[term.term-1],terms) { half=it+1 }
        }) { rows,now ->
        val exams = rows.map(Exam::read).sortedBy { it.start ?: LocalDateTime.MAX }
        val (pending, finished) = exams.partition { it.status(now) != "已结束" }
        listOf("待考及进行中" to pending, "已结束" to finished).forEach { (title, group) ->
            if (group.isNotEmpty()) item {
                Text("$title · ${group.size} 场", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleMedium)
            }
            items(group) { exam ->
                val colors = MaterialTheme.colorScheme
                val status = exam.status(now)
                val urgent = status != "已结束" && exam.date?.let { it <= now.toLocalDate().plusDays(1) } == true
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.width(52.dp).padding(top = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        exam.date?.let { day ->
                            Text("${day.monthValue}月", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                            Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text("周" + "一二三四五六日"[day.dayOfWeek.value - 1], style = MaterialTheme.typography.bodySmall)
                        } ?: Text("待定")
                    }
                    Surface(Modifier.weight(1f), shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(status, color = when {
                                urgent -> colors.tertiary
                                status == "已结束" -> colors.onSurfaceVariant
                                else -> colors.primary
                            }, style = MaterialTheme.typography.labelLarge)
                            Text(exam.name, style = MaterialTheme.typography.titleMedium)
                            if (exam.time.isNotBlank()) Text(exam.time, style = MaterialTheme.typography.bodyMedium)
                            Text(listOf(exam.location,exam.room).filter(String::isNotBlank).distinct()
                                .joinToString(" · ").ifBlank { "考场待定" }, style = MaterialTheme.typography.bodyMedium)
                            val extra = listOfNotNull(exam.seat.takeIf(String::isNotBlank)?.let { "座位号 $it" },
                                exam.type.takeIf(String::isNotBlank)).joinToString(" · ")
                            if (extra.isNotBlank()) Text(extra, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Choices(labels:List<String>, selected:Int=-1, choose:(Int)->Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i,text -> FilterChip(i==selected, { choose(i) }, { Text(text) }) }
    }
}

@Composable
fun EmptyRoomScreen(app:TimetableApplication, back:()->Unit, login:()->Unit, web:()->Unit) {
    val context = LocalContext.current
    val configured by remember(app) { app.observeSchedule() }.collectAsState(initial=null)
    val schedule=configured ?: return
    val selected=schedule.term
    // 没有课表时仍允许独立查询空教室。
    val weeks=schedule.lastWeek ?: TimetableViewModel.MAX_WEEK
    val start = selected.monday
    val today = LocalDate.now()
    var date by remember { mutableStateOf(today) }
    var first by remember { mutableIntStateOf(1) }
    var last by remember { mutableIntStateOf(2) }
    var hint by remember { mutableStateOf("") }
    val q = RoomRequest(start,date,first,last,selected.term,weeks,LocalDate.parse(selected.start))
    var expanded by remember(q) { mutableStateOf(false) }
    var building by remember(q) { mutableStateOf("") }
    var campus by remember(q) { mutableStateOf("") }
    var type by remember(q) { mutableStateOf("常用教室") }
    var seats by remember(q) { mutableIntStateOf(0) }
    val periodNames = (1..11).map { "第 ${it} 节" }
    fun range(a:Int,b:Int) { first=a; last=b; hint="" }
    QueryPage(app,"空教室查询","room",q.key,q.valid,back,login,web,
        { uid,base -> app.academic.rooms(uid,base,q) }, {
            Column {
                Choices(listOf("今天","明天","选日期"),when(date){today->0;today.plusDays(1)->1;else->2}) {
                    hint=""
                    if (it<2) date=today.plusDays(it.toLong())
                    else DatePickerDialog(context,{_,y,m,d -> date=LocalDate.of(y,m+1,d) },
                        date.year,date.monthValue-1,date.dayOfMonth).show()
                }
                val weekday = "一二三四五六日"[date.dayOfWeek.value-1]
                PickerRow("日期","$date 周$weekday" + if(q.valid) " · 第 ${q.week} 周" else "",
                    (1..weeks).map { "第 ${it} 周 · 周$weekday" }) {
                    date=start.plusWeeks(it.toLong()).plusDays(date.dayOfWeek.value-1L)
                    hint=""
                }
                if (!q.valid) Text("不在本学期 1–${weeks} 周内，请检查开学日期。",color=MaterialTheme.colorScheme.error)
                Choices(listOf("当前空闲","下一节","今晚自习","上午","下午","晚上")) { i ->
                    val time=LocalTime.now()
                    when(i) {
                        0,1 -> {
                            val idx=PeriodTimes.ALL.indexOfFirst {
                                if(i==0) time>=LocalTime.parse(it.start) && time<LocalTime.parse(it.end)
                                else time<LocalTime.parse(it.start)
                            }
                            if(idx<0 && i==0) hint="现在是课间或非上课时间，请选择下一节或自定节次。"
                            else {
                                date=if(idx<0) today.plusDays(1) else today
                                val p=idx.coerceAtLeast(0)+1
                                range(p,p)
                            }
                        }
                        2 -> { date=today; range(9,11) }
                        3 -> range(1,4)
                        4 -> range(5,8)
                        else -> range(9,11)
                    }
                }
                if (hint.isNotBlank()) Text(hint,style=MaterialTheme.typography.bodySmall)
                Row {
                    Box(Modifier.weight(1f)) { PickerRow("从",periodNames[first-1],periodNames) { range(it+1,maxOf(last,it+1)) } }
                    Box(Modifier.weight(1f)) { PickerRow("到",periodNames[last-1],periodNames.drop(first-1)) { range(first,first+it) } }
                }
                Text("${PeriodTimes.ALL[first-1].start} – ${PeriodTimes.ALL[last-1].end} · 仅显示整段空闲的教室，实际使用以现场为准。",style=MaterialTheme.typography.bodySmall)
            }
        }) { rows,_ ->
        val rooms=rows.map(Classroom::read)
        val common = setOf("普通教室","多媒体教室","智慧教室")
        val labeled = rooms.any { it.type.isNotBlank() }
        val filtered=rooms.filter { (building.isEmpty() || it.building==building) &&
            (type.isEmpty() || it.type==type || (type=="常用教室" && (!labeled || it.type in common)))
            && (campus.isEmpty() || it.campus==campus) && (seats==0 || (it.seats.toIntOrNull() ?: 0)>=seats) }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("符合条件 ${filtered.size} 间 · 共 ${rooms.size} 间", style = MaterialTheme.typography.titleMedium)
                    Text(listOf(campus, building, if (labeled) type else "", if (seats > 0) "$seats 座以上" else "")
                        .filter(String::isNotBlank).joinToString(" · ").ifBlank { "全部教室" },
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起筛选" else "筛选") }
            }
            AnimatedVisibility(visible = expanded,
                enter = androidx.compose.animation.expandVertically(expandFrom=Alignment.Top) + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.shrinkVertically(shrinkTowards=Alignment.Top) + androidx.compose.animation.fadeOut()) {
                Column {
                    RoomFilter("校区",rooms.map { it.campus },campus) { campus=it }
                    RoomFilter("教学楼",rooms.map { it.building },building) { building=it }
                    if (labeled) RoomFilter("类型",listOf("常用教室") + rooms.map { it.type },type) { type=it }
                    if (labeled && type=="常用教室") Text("仅看普通、多媒体和智慧教室。选择全部可查看实验室等其他场地。",style=MaterialTheme.typography.bodySmall)
                    if (rooms.any { it.seats.toIntOrNull()!=null }) {
                        val sizes=listOf(0,30,50,80,100)
                        Choices(sizes.map { if(it==0) "不限座位" else "$it 座以上" },sizes.indexOf(seats)) { seats=sizes[it] }
                    }
                }
            }
            if (filtered.isEmpty()) Text("暂无匹配教室，请调整筛选条件。", style = MaterialTheme.typography.bodyMedium)
        }
        filtered.groupBy { listOf(it.campus,it.building).filter(String::isNotBlank).joinToString(" · ") }.forEach { (group,list) ->
            item {
                Text("${group.ifEmpty { "未标注教学楼" }} · ${list.size} 间", Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            items(list) { room ->
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(room.name,fontWeight=FontWeight.Bold)
                            Text(listOf(room.type, room.seats.takeIf(String::isNotBlank)?.plus(" 座")).filterNotNull()
                                .filter(String::isNotBlank).joinToString(" · "),style=MaterialTheme.typography.bodySmall)
                        }
                        Text(if (first == last) "第 $first 节空闲" else "第 $first–$last 节空闲", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun RoomFilter(label:String,values:List<String>,selected:String,change:(String)->Unit) {
    val options=listOf("")+values.filter(String::isNotBlank).distinct().sorted()
    if(options.size>1 || selected.isNotEmpty()) PickerRow(label,selected.ifEmpty { "全部" },
        options.map { it.ifEmpty { "全部" } }) { change(options[it]) }
}
