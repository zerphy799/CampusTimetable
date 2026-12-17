package com.njit.timetable.ui.query

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import com.njit.timetable.domain.engine.GradeAnalysis
import com.njit.timetable.domain.engine.ScoreBand
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.njit.timetable.TimetableApplication
import com.njit.timetable.data.GradeSnapshot
import com.njit.timetable.domain.engine.GpaCalculator
import com.njit.timetable.domain.engine.GpaSummary

internal data class GpaPeriod(val key:String,val summary:GpaSummary,val counted:Int,val count:Int)

internal fun periods(snapshot:GradeSnapshot) = snapshot.terms.toSortedMap().mapNotNull { (key,rows) ->
    if(rows.isEmpty()) return@mapNotNull null
    val valid=rows.filter { row -> GpaCalculator.scoreToPoint(row.score)!=null &&
        row.credit.toDoubleOrNull()?.let { it.isFinite() && it>0 }==true }
    GpaPeriod(key,GpaCalculator.summarize(valid.map { it.score to it.credit }),valid.size,rows.size)
}

private fun termLabel(key:String):String {
    val year=key.substringBefore("-").toIntOrNull() ?: return key
    return "$year–${year+1} · 第${key.substringAfter("-")}学期"
}

private fun Double?.scoreText()=this?.let { "%.2f".format(it).trimEnd('0').trimEnd('.',',') } ?: "—"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GpaScreen(app:TimetableApplication, back:()->Unit) {
    val uid by app.semesters.user.collectAsState(initial=-1L)
    Scaffold(topBar={ TopAppBar(title={Text("绩点分析")},navigationIcon={
        IconButton(onClick=back) { Icon(Icons.AutoMirrored.Filled.ArrowBack,"返回") }
    }) }) { padding ->
        if(uid>=0) key(uid) {
            val data by remember(uid) { app.grades.observe(uid) }.collectAsState(initial=null)
            Box(Modifier.fillMaxSize().padding(padding)) {
                data?.let { GradeDashboard(it) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GradeDashboard(data:GradeSnapshot) {
    val list=remember(data) { periods(data) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val current=selected?.takeIf { key -> list.any { it.key==key } }
    var detail by remember(current) { mutableStateOf<ScoreBand?>(null) }
    val stats=remember(data,current) { GradeAnalysis(data,current) }
    val colors=MaterialTheme.colorScheme
    val total=stats.rows.size
    val summary=stats.summary
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        if(list.isNotEmpty()) item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                FilterChip(current==null,{selected=null},{Text("全部学期")})
                list.asReversed().forEach { p ->
                    FilterChip(current==p.key,{selected=p.key},{Text(termLabel(p.key))})
                }
            }
        }
        item {
            Surface(color=colors.primaryContainer,shape=MaterialTheme.shapes.extraLarge) {
                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                    Text(if(current==null) "累计加权绩点 / 5" else "学期加权绩点 / 5",style=MaterialTheme.typography.labelLarge)
                    Text(summary.average?.let { "%.2f".format(it) } ?: "—",
                        style=MaterialTheme.typography.displaySmall,fontWeight=FontWeight.Bold)
                    Text("计入 ${stats.counted}/$total 门 · ${summary.credits.scoreText()} 学分",style=MaterialTheme.typography.bodyMedium)
                    if(stats.numeric>0) {
                        HorizontalDivider(Modifier.padding(vertical=14.dp),color=colors.onPrimaryContainer.copy(alpha=.2f))
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            Metric("90 分及以上","${stats.count(ScoreBand.HIGH)} 门")
                            Metric("低于 60 分","${stats.count(ScoreBand.LOW)} 门")
                            Metric("及格率","%.1f%%".format(stats.passRate))
                        }
                    }
                }
            }
        }
        if(total==0) item { Text("请先在成绩查询中更新成绩。") }
        else {
            item {
                Surface(shape=MaterialTheme.shapes.large,color=colors.surfaceContainerLow) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("总评分布",style=MaterialTheme.typography.titleMedium)
                        Text("点击分数段查看课程 · 共 $total 条成绩",style=MaterialTheme.typography.bodySmall,
                            color=colors.onSurfaceVariant,modifier=Modifier.padding(top=4.dp,bottom=6.dp))
                        ScoreBand.entries.forEach { band ->
                            val count=stats.count(band)
                            if(count>0 || band!=ScoreBand.TEXT && band!=ScoreBand.OTHER) {
                                val tint=when(band) {
                                    ScoreBand.LOW -> colors.error
                                    ScoreBand.HIGH -> colors.primary
                                    else -> colors.secondary
                                }
                                Row(Modifier.fillMaxWidth().clickable(enabled=count>0) { detail=band }
                                    .heightIn(min=48.dp).padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically,
                                    horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    Text(band.label,Modifier.weight(1.35f),style=MaterialTheme.typography.bodyMedium)
                                    LinearProgressIndicator(progress={count.toFloat()/total},
                                        modifier=Modifier.weight(1f).height(7.dp),color=tint,trackColor=colors.surfaceContainerHighest)
                                    Text("$count 门",fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.labelLarge)
                                    if(count>0) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,null,Modifier.size(16.dp))
                                    else Spacer(Modifier.width(16.dp))
                                }
                            }
                        }
                        if(stats.numeric>0) {
                            HorizontalDivider(Modifier.padding(vertical=12.dp))
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                                Metric("平均分",stats.mean.scoreText())
                                Metric("中位数",stats.median.scoreText())
                                Metric("最高分",stats.maximum.scoreText())
                                Metric("最低分",stats.minimum.scoreText())
                            }
                            Text("以上分数和及格率仅统计 ${stats.numeric} 条百分制总评，按门数计算。",Modifier.padding(top=10.dp),
                                style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                        }
                    }
                }
            }
            if(current==null) {
                item { Text("各学期绩点",style=MaterialTheme.typography.titleMedium) }
                itemsIndexed(list) { i,period ->
                    val avg=period.summary.average
                    val last=list.getOrNull(i-1)?.summary?.average
                    Surface(shape=MaterialTheme.shapes.large,color=colors.surfaceContainerLow) {
                        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            Row {
                                Text(termLabel(period.key),Modifier.weight(1f))
                                Text(avg?.let { "%.2f".format(it) } ?: "—",fontWeight=FontWeight.Bold)
                            }
                            LinearProgressIndicator(progress={ ((avg ?: 0.0)/5).toFloat().coerceIn(0f,1f) },modifier=Modifier.fillMaxWidth())
                            Text("计入 ${period.counted}/${period.count} 门 · ${period.summary.credits.scoreText()} 学分"+
                                if(avg!=null && last!=null) " · 较上一学期记录 %+.2f".format(avg-last) else "",
                                style=MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            item { Text("按本机已更新的总评记录统计，补考、重修按教务返回的记录分别列出。绩点按学分加权，“通过”计 2.0。未识别成绩或无有效学分的记录不计入绩点。",
                style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant) }
        }
    }
    detail?.let { band ->
        val rows=remember(stats,band) { stats.byBand[band].orEmpty().sortedBy { it.number } }
        ModalBottomSheet(onDismissRequest={detail=null}) {
            Text("${band.label} · ${rows.size} 门",Modifier.padding(horizontal=20.dp),style=MaterialTheme.typography.titleLarge)
            LazyColumn(Modifier.fillMaxWidth().weight(1f,fill=false),contentPadding=PaddingValues(20.dp),
                verticalArrangement=Arrangement.spacedBy(14.dp)) {
                items(rows) { item ->
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(item.row.course.ifBlank { "未命名课程" },fontWeight=FontWeight.SemiBold)
                            Text(listOf(termLabel(item.term),item.row.attempt).filter { it.isNotBlank() }.joinToString(" · "),
                                style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                            Text(if(item.counted) "${item.credit.scoreText()} 学分 · 绩点 %.1f".format(item.point) else "未计入绩点",
                                style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                        }
                        Text(item.row.score.ifBlank { "—" }.take(12),style=MaterialTheme.typography.titleMedium,
                            modifier=Modifier.widthIn(max=100.dp),color=if(band==ScoreBand.LOW) colors.error else colors.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.Metric(label:String,value:String) {
    Column(Modifier.weight(1f)) {
        Text(label,style=MaterialTheme.typography.labelMedium)
        Text(value,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
    }
}
