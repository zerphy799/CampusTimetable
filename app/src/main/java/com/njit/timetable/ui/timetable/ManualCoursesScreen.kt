package com.njit.timetable.ui.timetable

import androidx.activity.compose.BackHandler
import com.njit.timetable.data.local.entity.AcademicRecord
import org.json.JSONObject
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.njit.timetable.TimetableApplication
import com.njit.timetable.domain.model.Course
import com.njit.timetable.domain.model.ManualCourseDraft
import com.njit.timetable.domain.model.WeekPattern
import com.njit.timetable.ui.query.PickerRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualCoursesScreen(app: TimetableApplication, onBack: () -> Unit) {
    val viewModel: ManualCoursesViewModel = androidx.lifecycle.viewmodel.compose.viewModel {
        ManualCoursesViewModel(app)
    }
    val courses by viewModel.courses.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val error by viewModel.error.collectAsState()
    val current by app.semesters.active.collectAsState(initial=null)
    val term=current ?: return
    val uid=term.userId
    val pending by remember(term) { app.database.cacheDao().observe(uid,"pending:${term.id}") }.collectAsState(initial = emptyList())
    val report by remember(term) { app.database.cacheDao().observe(uid,"sync:${term.id}") }.collectAsState(initial = emptyList())
    var editing by remember(term) { mutableStateOf<AcademicRecord?>(null) }
    var adding by remember(term) { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Course?>(null) }
    val back = { if (!busy) { if (adding) { adding = false; viewModel.clearError() } else onBack() } }
    BackHandler(enabled = adding || busy, onBack = back)

    deleting?.let { course ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除手动课程？") },
            text = { Text("将删除「${course.name}」的全部周次。") },
            confirmButton = {
                TextButton(onClick = { viewModel.delete(term,course); deleting = null }, enabled = !busy) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (adding) "添加课程" else "手动课程") },
                navigationIcon = {
                    IconButton(onClick = back, enabled = !busy) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        },
        floatingActionButton = {
            if (!adding) ExtendedFloatingActionButton(
                onClick = { if (!busy) { viewModel.clearError(); editing = null; adding = true } },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("添加课程") }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            error?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
            if (adding) {
                ManualCourseForm(maxWeeks=TimetableViewModel.MAX_WEEK, fields = JSONObject(editing?.content ?: "{}"), busy = busy, onSave = { draft ->
                    viewModel.save(term,draft, editing) { adding = false }
                })
            } else if (courses.isEmpty() && pending.isEmpty() && report.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text("还没有手动课程\n点击「添加课程」补充课表，教务同步会保留手动课程。")
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 100.dp)) {
                    item {
                        Text("这里显示本学期的全部手动课程，包括已在课表设置中隐藏的课程。",
                            Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                    report.firstOrNull { it.userId == uid }?.let { row ->
                        item {
                            val info = JSONObject(row.content)
                            Text("上次同步 ${info.optInt("count")} 条 · 兼容解析 ${info.optInt("compatible")} 条 · 待确认 ${pending.size} 条",
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    items(pending.filter { it.userId == uid }) { row ->
                        val data = JSONObject(row.content)
                        ListItem(headlineContent = { Text(data.optString("reason")) },
                            supportingContent = { Text(rawSchedule(data)) },
                            trailingContent = { TextButton(onClick = { editing = row; adding = true }) { Text("修正") } })
                    }
                    items(courses, key = { it.id }) { course ->
                        ListItem(
                            headlineContent = { Text(course.name) },
                            supportingContent = {
                                Text("${weekdayName(course.dayOfWeek)} 第${course.startPeriod}-${course.endPeriod}节\n" +
                                    formatWeeks(course.weeks) + if (course.location.isBlank()) "" else " · ${course.location}")
                            },
                            trailingContent = {
                                IconButton(onClick = { deleting = course }, enabled = !busy) {
                                    Icon(Icons.Filled.Delete, contentDescription = "删除${course.name}")
                                }
                            }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualCourseForm(maxWeeks:Int, fields: JSONObject, busy: Boolean, onSave: (ManualCourseDraft) -> Unit) {
    var name by rememberSaveable { mutableStateOf(fields.optString("kcmc")) }
    var teacher by rememberSaveable { mutableStateOf(fields.optString("xm")) }
    var location by rememberSaveable { mutableStateOf(fields.optString("cdmc")) }
    var day by rememberSaveable { mutableIntStateOf(fields.optInt("xqj", 1).coerceIn(1,7)) }
    var start by rememberSaveable { mutableIntStateOf(1) }
    var end by rememberSaveable { mutableIntStateOf(2) }
    var weeks by rememberSaveable { mutableStateOf(fields.optString("zcd", if (fields.has("reason")) "" else "1-${minOf(16,maxWeeks)}")) }
    var pattern by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (fields.has("reason")) Text("原记录 " + rawSchedule(fields) + "\n请核对星期、节次和周次后保存。")
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("课程名称（必填）") },
            singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = location, onValueChange = { location = it }, label = { Text("上课地点（选填）") },
            singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = teacher, onValueChange = { teacher = it }, label = { Text("教师（选填）") },
            singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
        PickerRow("星期", weekdayName(day), (1..7).map { weekdayName(it) }) { day = it + 1 }
        PickerRow("开始节次", "第${start}节", (1..11).map { "第${it}节" }) {
            start = it + 1
            if (end < start) end = start
        }
        PickerRow("结束节次", "第${end}节", (start..11).map { "第${it}节" }) { end = start + it }
        OutlinedTextField(value = weeks, onValueChange = { weeks = it }, label = { Text("上课周次（必填）") },
            supportingText = { Text("范围1至${maxWeeks}周，例如1-16或1-8,10-16") },
            singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
        val patterns = listOf("每周", "单周", "双周")
        PickerRow("周次模式", patterns[pattern], patterns) { pattern = it }
        Text("保存后将显示手动课程；可在设置中关闭显示。", style = MaterialTheme.typography.bodySmall)
        Button(onClick = { onSave(ManualCourseDraft(name, teacher, location, day, start, end, weeks,
            WeekPattern.entries[pattern])) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "正在保存…" else "保存课程")
        }
    }
}

private fun rawSchedule(data: JSONObject): String =
    listOf("xqj" to "星期", "xqjmc" to "", "jcor" to "节次", "jcs" to "节次", "ksjc" to "开始", "jsjc" to "结束", "zcd" to "周次")
        .mapNotNull { (key, label) -> data.optString(key).takeIf { it.isNotBlank() }?.let { label + it } }
        .joinToString(" · ").ifEmpty { "教务未给出时间" }
