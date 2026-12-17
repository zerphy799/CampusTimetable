package com.njit.timetable.ui.timetable

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.*
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate
import com.njit.timetable.TimetableApplication
import com.njit.timetable.domain.engine.PeriodTimes
import com.njit.timetable.domain.engine.WeekCalculator
import com.njit.timetable.domain.model.Course
import com.njit.timetable.domain.model.CourseSource
import com.njit.timetable.domain.model.CourseType
import kotlinx.coroutines.launch
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TimetableScreen(
    app: TimetableApplication,
    onOpenLogin: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenExams: () -> Unit,
    onOpenManualCourses: () -> Unit
) {
    val viewModel: TimetableViewModel = androidx.lifecycle.viewmodel.compose.viewModel {
        TimetableViewModel(app)
    }
    val data by viewModel.data.collectAsState()
    val owner by app.semesters.user.collectAsState(initial=-1L)
    var manage by remember { mutableStateOf(false) }
    if(manage) SemesterDialog(app) { manage=false }
    val snapshot=data?.takeIf { it.term.userId==owner }
    if(snapshot==null) {
        // 等待首次查询，避免每次返回课表时闪现“设置学期”。
        val unconfigured by produceState(false,owner) {
            if(owner>=0) value=app.database.semesters().current(owner)==null
        }
        if(!unconfigured) {
            Box(Modifier.fillMaxSize())
            return
        }
        Column(Modifier.fillMaxSize().padding(24.dp),verticalArrangement=Arrangement.Center,
            horizontalAlignment=Alignment.CenterHorizontally) {
            Icon(Icons.Filled.CalendarMonth,null,Modifier.size(48.dp),tint=MaterialTheme.colorScheme.primary)
            Text("先确认课表所属学期",Modifier.padding(vertical=16.dp),style=MaterialTheme.typography.titleLarge)
            Text("请选择学年、学期和开学日期。周数随课表自动调整。已有课程会保留，确认后归入首个学期。")
            Button(onClick={manage=true},modifier=Modifier.padding(top=20.dp)) { Text("设置学期") }
        }
        return
    }
    val term=snapshot.term
    val courses=snapshot.courses
    val start=term.monday
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while(true) { now=LocalDateTime.now();delay(30_000) }
    }
    val current=WeekCalculator.weekOfDate(start,now.toLocalDate()).coerceIn(1,term.weeks)
    var selectedCourse by remember(term) { mutableStateOf<Course?>(null) }
    selectedCourse?.let { CourseDetailDialog(course=it,onDismiss={selectedCourse=null}) }
    val pagerState=key(term.userId,term.id,term.start,term.weeks) {
        rememberPagerState(initialPage=current-1) { term.weeks }
    }
    val scope=rememberCoroutineScope()
    val week=pagerState.currentPage+1
    val exams=snapshot.exams
    var selectedExams by remember(term,exams) { mutableStateOf(emptyList<ExamEntry>()) }
    if (selectedExams.isNotEmpty()) {
        ExamDetails(selectedExams, now, { selectedExams = emptyList() }, onOpenExams)
    }
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 338 || LocalDensity.current.fontScale > 1.18f
    var agenda by rememberSaveable(compact) { mutableStateOf(compact) }
    var menu by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClickLabel = "学期管理") {
                manage = true
            }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f,fill=false)) {
                    Text("第${week}周", style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    Text("${term.year}–${term.year+1} · ${term.half}",style=MaterialTheme.typography.labelSmall,maxLines=1)
                }
                Icon(Icons.Filled.ArrowDropDown, null, tint = colors.primary)
            }
            if (term.contains(now.toLocalDate()) && week != current) {
                TextButton(onClick = {
                    scope.launch { pagerState.animateScrollToPage(current - TimetableViewModel.MIN_WEEK) }
                }) { Text("本周") }
            }
            IconButton(onClick = { agenda = !agenda }) {
                Icon(if (agenda) Icons.Filled.CalendarMonth else Icons.Filled.ViewAgenda,
                    if (agenda) "周课表" else "课程列表")
            }
            IconButton(onClick = onOpenManualCourses) {
                Icon(Icons.Filled.AddCircle, "手动课程", tint = colors.primary)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "更多操作") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("更新教务课表") }, leadingIcon = { Icon(Icons.Filled.Refresh, null) },
                        onClick = { menu = false; onOpenLogin() })
                    DropdownMenuItem(text = { Text("导入课表") }, leadingIcon = { Icon(Icons.Filled.FileUpload, null) },
                        onClick = { menu = false; onOpenImport() })
                    DropdownMenuItem(text = { Text("考试安排") }, leadingIcon = { Icon(Icons.Filled.Event, null) },
                        onClick = { menu = false; onOpenExams() })
                    DropdownMenuItem(text = { Text("学期管理") }, leadingIcon = { Icon(Icons.Filled.CalendarMonth, null) },
                        onClick = { menu = false; manage = true })
                    DropdownMenuItem(text = { Text("设置") }, leadingIcon = { Icon(Icons.Filled.Settings, null) },
                        onClick = { menu = false; onOpenSettings() })
                }
            }
        }
        HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { page ->
            val pageWeek = page + TimetableViewModel.MIN_WEEK
            val days = WeekCalculator.weekDays(start, pageWeek)
            val rows = remember(courses, pageWeek) { courses.filter { pageWeek in it.weeks } }
            val weekExams = exams.forWeek(start, pageWeek)
            val today = if(term.contains(now.toLocalDate())) days.indexOf(now.toLocalDate()) + 1 else 0
            val open: (Course) -> Unit = { selectedCourse = it }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val notice = weekExams.weekNotice(now)
                val showNotice = maxHeight > 300.dp || !agenda
                val showNext = maxHeight > 440.dp && (notice == null || maxHeight > 535.dp)
                Column(Modifier.fillMaxSize()) {
                    if (showNext && rows.isNotEmpty()) {
                        val next = nextClass(rows, today, now.toLocalTime())
                        val span = "${days.first().monthValue}.${days.first().dayOfMonth} – ${days.last().monthValue}.${days.last().dayOfMonth}"
                        Surface(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                            shape = RoundedCornerShape(16.dp), color = colors.primaryContainer) {
                            Row(Modifier.then(if (next != null) Modifier.clickable { open(next) } else Modifier)
                                .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (next != null) {
                                    val time = PeriodTimes.ALL[next.startPeriod - 1].start
                                    Text(if (now.toLocalTime() < LocalTime.parse(time)) "下一节" else "进行中",
                                        style = MaterialTheme.typography.labelLarge)
                                    Column(Modifier.weight(1f)) {
                                        Text(next.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(listOf(time, next.location).filter(String::isNotBlank).joinToString("  ·  "),
                                            style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                                } else {
                                    Text(span, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                    Text(when {
                                        today == 0 -> "本周 ${rows.size} 次课"
                                        notice?.exam?.date == now.toLocalDate() && notice.exam.status(now) != "已结束" -> "今天有考试"
                                        else -> "今天没有待上课程"
                                    }, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                    if (notice != null && showNotice) {
                        ExamNotice("本周考试 ${weekExams.size} 场", notice) {
                            selectedExams = weekExams
                        }
                    }
                    when {
                        rows.isEmpty() && weekExams.isEmpty() -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(Icons.Filled.CalendarMonth, null, Modifier.size(40.dp), tint = colors.primary)
                            Text("第${pageWeek}周暂无课程", Modifier.padding(12.dp), style = MaterialTheme.typography.titleMedium)
                            Text(if(term.weeks>1) "左右滑动切换周次" else "更新或导入后自动调整周数", color = colors.onSurfaceVariant)
                            Button(onClick = onOpenLogin, modifier = Modifier.padding(top = 16.dp)) { Text("同步教务课表") }
                            TextButton(onClick = onOpenImport) { Text("导入课表") }
                        }
                        agenda -> WeekAgenda(rows, weekExams, days, today, open) { selectedExams = listOf(it) }
                        else -> TimetableGrid(rows, weekExams, days, today, open) { selectedExams = it }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekAgenda(
    rows: List<Course>, exams: List<ExamEntry>, days: List<LocalDate>, today: Int,
    open: (Course) -> Unit, openExam: (ExamEntry) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        days.forEachIndexed { i, day ->
            val lessons = agendaFor(day, rows, exams)
            if (lessons.isNotEmpty()) {
                item {
                    Text((if (today == i + 1) "今天  " else "") + "${weekdayName(i + 1)}   ${day.monthValue} 月 ${day.dayOfMonth} 日",
                        Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge, color = colors.primary)
                }
                items(lessons) { item ->
                    if (item is AgendaItem.Test) {
                        ExamAgendaRow(item.entry) { openExam(item.entry) }
                        return@items
                    }
                    val course = (item as AgendaItem.Lesson).course
                    Surface(onClick = { open(course) }, shape = RoundedCornerShape(16.dp)) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Column {
                                Text(PeriodTimes.ALL.getOrNull(course.startPeriod - 1)?.start ?: "第${course.startPeriod}节",
                                    style = MaterialTheme.typography.titleMedium)
                                Text(PeriodTimes.ALL.getOrNull(course.endPeriod - 1)?.end ?: "第${course.endPeriod}节",
                                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(course.name, style = MaterialTheme.typography.titleMedium)
                                Text(listOf(course.location, course.teacher, sourceLabel(course.source))
                                    .filter(String::isNotBlank).joinToString(" · "),
                                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimetableGrid(
    courses: List<Course>, exams: List<ExamEntry>, days: List<LocalDate>, today: Int,
    onCourseClick: (Course) -> Unit, onExamClick: (List<ExamEntry>) -> Unit
) {
    var overlap by remember(courses, exams) { mutableStateOf<ScheduleSlot?>(null) }
    overlap?.let { slot ->
        AlertDialog(onDismissRequest = { overlap = null }, title = { Text("同一时段的安排") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    slot.exams.forEach { entry ->
                        ExamAgendaRow(entry) { overlap = null; onExamClick(listOf(entry)) }
                    }
                    slot.courses.forEach { item ->
                        TextButton(onClick = { overlap = null; onCourseClick(item) }) {
                            Text("${item.name} · 第${item.startPeriod}–${item.endPeriod}节\n${item.location} · ${sourceLabel(item.source)}")
                        }
                    }
                }
            }, confirmButton = { TextButton(onClick = { overlap = null }) { Text("关闭") } })
    }
    val colors = MaterialTheme.colorScheme
    val axis = 42.dp
    val dark = colors.surface.luminance() < 0.5f
    Row(Modifier.fillMaxWidth().padding(end = 3.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${days.first().monthValue}月", Modifier.width(axis), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        days.forEachIndexed { index, day ->
            val active = today == index + 1
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(weekdayName(index + 1), style = MaterialTheme.typography.labelMedium,
                    color = if (active) colors.primary else colors.onSurfaceVariant)
                Box(Modifier.size(28.dp).background(if (active) colors.primary else Color.Transparent, CircleShape),
                    contentAlignment = Alignment.Center) {
                    Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.titleMedium,
                        color = if (active) colors.onPrimary else colors.onSurface)
                }
            }
        }
    }
    val outside = exams.filter { it.periods == null }
    if (outside.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().padding(end = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("考试", Modifier.width(axis), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)
            days.forEach { day ->
                val entries = outside.filter { it.exam.date == day }
                if (entries.isEmpty()) Spacer(Modifier.weight(1f)) else {
                    Surface(onClick = { onExamClick(entries) }, color = colors.tertiaryContainer,
                        modifier = Modifier.weight(1f).padding(1.dp), shape = RoundedCornerShape(8.dp)) {
                        Column(Modifier.heightIn(min = 48.dp), verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (entries.size > 1) "${entries.size} 场" else entries.first().exam.startTime?.toString() ?: "待定",
                                style = MaterialTheme.typography.labelSmall)
                            Text(entries.first().exam.name, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(end = 3.dp)) {
        val cell = (maxWidth - axis) / 7f
        val row = maxOf(maxHeight / PeriodTimes.COUNT, 55.dp * LocalDensity.current.fontScale, 55.dp)
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().height(row * PeriodTimes.COUNT)) {
                if (today > 0) Box(Modifier.offset(x = axis + cell * (today - 1)).width(cell).fillMaxHeight()
                    .background(colors.primary.copy(alpha = 0.05f), RoundedCornerShape(8.dp)))
                PeriodTimes.ALL.forEachIndexed { index, period ->
                    Box(Modifier.offset(y = row * index).height(row).fillMaxWidth()) {
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.65f))
                        Column(Modifier.width(axis).align(Alignment.CenterStart), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text((index + 1).toString(), fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold)
                            Text(period.start + "\n" + period.end, color = colors.onSurfaceVariant,
                                fontSize = 10.sp, lineHeight = 13.sp, textAlign = TextAlign.Center)
                        }
                    }
                }
                remember(courses, exams) { scheduleSlots(courses, exams) }.forEach { slot ->
                    val lesson = slot.courses.firstOrNull()
                    val test = slot.exams.firstOrNull()
                    val multiple = slot.courses.size + slot.exams.size > 1
                    val name = when {
                        test != null && multiple -> "考试等${slot.exams.size + slot.courses.size}项"
                        test != null -> "考试\n${test.exam.name}"
                        multiple -> "${slot.courses.size}门同堂"
                        else -> requireNotNull(lesson).name
                    }
                    val room = when {
                        multiple -> "查看"
                        test != null -> listOfNotNull(test.exam.startTime?.toString(), test.place).joinToString("\n")
                        else -> lesson?.location.orEmpty()
                    }
                    val hue = ((lesson?.name.hashCode() and Int.MAX_VALUE) % 12) * 30f + 12f
                    val pastel = Color.hsl(hue, if (dark) .34f else .69f, if (dark) .23f else .9f)
                    val ink = Color.hsl(hue, .55f, if (dark) .89f else .2f)
                    Surface(onClick = {
                        when {
                            multiple -> overlap = slot
                            test != null -> onExamClick(slot.exams)
                            lesson != null -> onCourseClick(lesson)
                        }
                    },
                        modifier = Modifier.offset(x = axis + cell * (slot.day - 1), y = row * (slot.start - 1))
                            .width(cell).height(row * (slot.end - slot.start + 1)).padding(1.5.dp)
                            .semantics { contentDescription = "${weekdayName(slot.day)}第${slot.start}至${slot.end}节" },
                        shape = RoundedCornerShape(9.dp),
                        color = when {
                            test != null -> colors.tertiaryContainer
                            lesson?.type == CourseType.SELF_STUDY -> colors.surfaceVariant
                            else -> pastel
                        },
                        contentColor = when {
                            test != null -> colors.onTertiaryContainer
                            lesson?.type == CourseType.SELF_STUDY -> colors.onSurface
                            else -> ink
                        }
                    ) {
                        Column(Modifier.padding(horizontal = 2.dp, vertical = 3.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(name, Modifier.weight(1f, fill = false), fontWeight = FontWeight.SemiBold, fontSize = 11.sp,
                                lineHeight = 14.sp, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                            if (room.isNotBlank() && slot.end > slot.start) Text(room, Modifier.padding(top = 3.dp),
                                fontSize = 10.sp, lineHeight = 12.sp, maxLines = 3, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** 课程详情弹窗：名称/时间/地点/教师/周次/来源 */
@Composable
private fun CourseDetailDialog(
    course: Course,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp
        ) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                Text(
                    course.name,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))

                DetailRow("时间", "${weekdayName(course.dayOfWeek)} 第${course.startPeriod}-${course.endPeriod}节")
                if (course.location.isNotBlank()) {
                    DetailRow("地点", course.location)
                }
                if (course.teacher.isNotBlank()) {
                    DetailRow("教师", course.teacher)
                }
                DetailRow("周次", formatWeeks(course.weeks))
                DetailRow("来源", sourceLabel(course.source))

                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("确定") }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.padding(vertical = 5.dp)) {
        Text(
            label,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(52.dp)
        )
        Text(
            value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
    }
}

/** 星期名：1=周一 */
internal fun weekdayName(day: Int): String =
    listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日").getOrElse(day - 1) { "" }

/** 周次格式化：{1,2,3,4,7,8,9} -> "1-4周、7-9周" */
internal fun formatWeeks(weeks: Set<Int>): String {
    val sorted = weeks.sorted()
    if (sorted.isEmpty()) return ""
    val parts = mutableListOf<String>()
    var start = sorted[0]
    var prev = sorted[0]
    for (i in 1..sorted.size) {
        val cur = sorted.getOrNull(i)
        if (cur == null || cur != prev + 1) {
            parts.add(if (start == prev) "$start" else "$start-$prev")
            start = cur ?: return parts.joinToString("、") + "周"
            prev = start
        } else {
            prev = cur
        }
    }
    return parts.joinToString("、") + "周"
}

private fun sourceLabel(source: CourseSource): String = when (source) {
    CourseSource.ZHENG_FANG -> "教务系统同步"
    CourseSource.OULU_IMPORT -> "奥卢课表导入"
    CourseSource.IMPORT -> "文件导入"
    CourseSource.MANUAL -> "手动添加"
}
