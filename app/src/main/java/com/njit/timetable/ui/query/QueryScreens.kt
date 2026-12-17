package com.njit.timetable.ui.query

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.njit.timetable.data.remote.AcademicTerm
import com.njit.timetable.data.remote.SessionExpiredException
import java.time.LocalDate
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.njit.timetable.TimetableApplication
import com.njit.timetable.data.remote.JwglxtApi
import com.njit.timetable.data.GradeSnapshot
import com.njit.timetable.domain.engine.GpaCalculator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QueryScaffold(
    title: String,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    content: @Composable (Modifier) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                    }
                }
            )
        }
    ) { pad ->
        content(Modifier.padding(pad).fillMaxSize())
    }
}

@Composable
private fun CenterHint(text: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(24.dp))
    }
}

/** 成绩查询（原生界面，数据来自正方接口） */
@Composable
fun GradeScreen(app: TimetableApplication, onBack: () -> Unit, login: () -> Unit, web: () -> Unit) {
    val userId by app.settingsStore.currentUserId.collectAsState(initial = -1L)
    if (userId >= 0) key(userId) { GradeContent(app, userId, onBack, login, web) }
    else Box(Modifier.fillMaxSize())
}

@Composable
private fun GradeContent(app: TimetableApplication, userId: Long, onBack: () -> Unit, login: () -> Unit, web: () -> Unit) {
    val base by app.settingsStore.jwglxtBase.collectAsState(initial = null)
    val active by app.sessionGate.active.collectAsState()
    val online = userId > 0 && active?.userId == userId && base != null
    val configured by app.semesters.active.collectAsState(initial=null)
    val nowTerm = configured?.takeIf { it.userId==userId }?.term ?: return
    val today = remember { LocalDate.now() }
    val yearOptions = remember { AcademicTerm.yearLabels(today) }
    val termOptions = listOf("第一学期", "第二学期")
    var yearIdx by rememberSaveable { mutableIntStateOf((nowTerm.year - AcademicTerm.FIRST_YEAR).coerceIn(yearOptions.indices)) }
    var termIdx by rememberSaveable { mutableIntStateOf(nowTerm.term - 1) }
    val term = AcademicTerm(AcademicTerm.FIRST_YEAR + yearIdx, termIdx + 1)
    var selected by rememberSaveable(term.key) { mutableIntStateOf(-1) }
    val vm: GradeViewModel=androidx.lifecycle.viewmodel.compose.viewModel(key="grades_$userId") { GradeViewModel(app,userId) }
    val request by vm.load.collectAsState()
    val loading=request.busy
    val error=request.error.takeIf { request.term==term.key }
    val snapshotFlow = remember(app, userId) { app.grades.observe(userId) }
    val snapshot by snapshotFlow.collectAsState(initial = GradeSnapshot())
    val rows = snapshot.terms[term.key].orEmpty()
    fun load() {
        if (loading) return
        if (!online) { login(); return }
        val b = base ?: return
        vm.update(b,term)
    }
    QueryScaffold("成绩查询", onBack, { load() }) { m ->
        val colors = MaterialTheme.colorScheme
        LazyColumn(m, contentPadding = PaddingValues(16.dp)) {
            item {
                Surface(shape = RoundedCornerShape(18.dp)) {
                    Column {
                        PickerRow("学年", yearOptions[yearIdx], yearOptions) { yearIdx = it }
                        PickerRow("学期", termOptions[termIdx], termOptions) { termIdx = it }
                    }
                }
                Button(onClick = { load() }, enabled = !loading,
                    modifier = Modifier.padding(vertical = 12.dp).fillMaxWidth()) {
                    Text(if (loading) "正在同步成绩和分项…" else if (online) "更新本学期成绩" else "登录教务")
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = colors.error) }
                if (!online) CenterHint("可离线查看已保存的成绩。登录后可更新成绩和分项。")
                else if (rows.isEmpty() && !loading && error == null)
                    CenterHint(if (term.key in snapshot.terms) "该学期暂无成绩" else "暂无本地成绩，请点击更新")
            }
            if (rows.isNotEmpty()) {
                item {
                    val summary = remember(rows) { GpaCalculator.summarize(rows.map { it.score to it.credit }) }
                    val bands = remember(rows) { scoreBands(rows.map { it.score }) }
                    Surface(shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text("学期绩点 / 5", style = MaterialTheme.typography.labelLarge)
                                    Text(summary.average?.let { "%.2f".format(it) } ?: "—",
                                        style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = colors.primary)
                                }
                                Column(Modifier.weight(1f)) {
                                    Text("已计入学分", style = MaterialTheme.typography.labelLarge)
                                    Text("%.1f".format(summary.credits),
                                        style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                                }
                            }
                            HorizontalDivider(Modifier.padding(vertical = 12.dp))
                            Text("分数分布（门）", style = MaterialTheme.typography.labelLarge)
                            val max = bands.take(5).maxOrNull() ?: 0
                            if (max > 0) Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                                listOf("<60", "60–69", "70–79", "80–89", "90+").forEachIndexed { i, label ->
                                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(bands[i].toString(), style = MaterialTheme.typography.labelLarge)
                                        Box(Modifier.width(24.dp).height((52f * bands[i] / max).dp)
                                            .background(if (i == 0) colors.error else colors.primary, RoundedCornerShape(5.dp)))
                                        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                    }
                                }
                            }
                            if (bands.last() > 0) Text("其他成绩 ${bands.last()} 门，未纳入分数分布", Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
                    Text("课程明细 · ${rows.size} 门", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleMedium)
                    val count = rows.count { it.parts.isNotEmpty() && !it.detailStale }
                    Text("已获取分项 $count / ${rows.size} 门", Modifier.padding(top = 4.dp, bottom = 10.dp),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                itemsIndexed(rows) { index, r ->
                    Surface(onClick = { selected = index }, enabled = !loading, shape = RoundedCornerShape(
                        topStart = if (index == 0) 16.dp else 0.dp, topEnd = if (index == 0) 16.dp else 0.dp,
                        bottomStart = if (index == rows.lastIndex) 16.dp else 0.dp, bottomEnd = if (index == rows.lastIndex) 16.dp else 0.dp)) {
                        Column {
                            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                val g = GpaCalculator.scoreToPoint(r.score)
                                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text(r.course, style = MaterialTheme.typography.titleMedium)
                                    Text("${r.credit} 学分  ·  绩点 ${g?.let { "%.1f".format(it) } ?: r.gpa}",
                                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                }
                                Text(r.score, style = MaterialTheme.typography.titleLarge,
                                    color = if (g == 0.0) colors.error else colors.primary, modifier = Modifier.widthIn(max = 100.dp))
                            }
                            GradeBreakdown(r, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp))
                            if (index != rows.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }
        }
        rows.getOrNull(selected)?.let { row ->
            key(term.key, selected, row.classId, row.course, row.score) {
                GradeDialog(term, row, close = { selected = -1 },
                    web = if (online) ({ selected = -1; web() }) else null)
            }
        }
    }
}

@Composable
private fun GradeBreakdown(row: JwglxtApi.GradeRow, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (row.parts.isEmpty() || row.detailStale) {
            val hint = when {
                row.detailStale -> "本次未取得明细，以下为上次保存的分项"
                row.detail.isNotBlank() -> "请更新本学期成绩以同步分项"
                else -> "暂无可用分项"
            }
            Text(hint, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        row.parts.forEach { part ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(part.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                if (part.weight.isNotBlank()) Text(part.weight, Modifier.padding(end = 12.dp),
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Text(part.score, Modifier.widthIn(min = 56.dp, max = 110.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun GradeDialog(
    term: AcademicTerm, row: JwglxtApi.GradeRow, close: () -> Unit, web: (() -> Unit)?
) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(onDismissRequest = close,
        title = { Text(row.course, style = MaterialTheme.typography.titleLarge, maxLines = 3,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = RoundedCornerShape(16.dp), color = colors.primaryContainer) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("总评成绩", style = MaterialTheme.typography.titleSmall)
                            Text("${row.credit.ifBlank { "—" }} 学分", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(row.score.ifBlank { "—" }, style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold, modifier = Modifier.widthIn(max = 130.dp))
                    }
                }
                Text("成绩构成", style = MaterialTheme.typography.titleSmall)
                GradeBreakdown(row)
                if (row.detailsAt > 0L) {
                    val stamp = java.time.Instant.ofEpochMilli(row.detailsAt).atZone(java.time.ZoneId.systemDefault())
                        .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                    Text("明细更新于 $stamp", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                if (web != null) TextButton(onClick = web) { Text("教务原页") }
                HorizontalDivider()
                Text("${term.year}-${term.year + 1} 学年 · 第 ${term.term} 学期", style = MaterialTheme.typography.bodySmall)
                if (row.teacher.isNotBlank()) Text("教师  ${row.teacher}", style = MaterialTheme.typography.bodySmall)
                if (row.type.isNotBlank()) Text("性质  ${row.type}", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("关闭") } })
}
