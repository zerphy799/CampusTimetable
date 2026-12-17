package com.njit.timetable.ui.timetable

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Event
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime

@Composable
internal fun ExamNotice(label: String, entry: ExamEntry, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp), color = colors.tertiaryContainer,
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
        Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Event, null, Modifier.size(20.dp))
            Column(Modifier.weight(1f)) {
                Text("$label  ·  ${entry.exam.name}", style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(entry.exam.time.ifBlank { "时间待定" }, style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
    }
}

@Composable
internal fun ExamAgendaRow(entry: ExamEntry, click: () -> Unit) {
    val exam = entry.exam
    Surface(onClick = click, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column {
                Text(exam.startTime?.toString() ?: "待定", style = MaterialTheme.typography.titleMedium)
                exam.endTime?.let { Text(it.toString(), style = MaterialTheme.typography.bodySmall) }
            }
            Column(Modifier.weight(1f)) {
                Text("考试 · ${exam.name}", style = MaterialTheme.typography.titleMedium)
                Text(entry.place + if (exam.seat.isBlank()) "" else " · 座位 ${exam.seat}",
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
internal fun ExamDetails(
    entries: List<ExamEntry>, now: LocalDateTime, close: () -> Unit, openExams: () -> Unit
) {
    AlertDialog(onDismissRequest = close, title = { Text(if (entries.size == 1) "考试详情" else "考试安排") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                entries.forEachIndexed { index, entry ->
                    val exam = entry.exam
                    if (index > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Text(exam.name, style = MaterialTheme.typography.titleMedium)
                    Text(exam.status(now), color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)
                    Text("考试时间  " + exam.time.ifBlank { "待定" })
                    Text("考场  " + entry.place)
                    if (exam.seat.isNotBlank()) Text("座位号  " + exam.seat)
                    if (exam.type.isNotBlank()) Text("考试类型  " + exam.type)
                }
            }
        },
        dismissButton = { TextButton(onClick = { close(); openExams() }) { Text("全部考试") } },
        confirmButton = { TextButton(onClick = close) { Text("关闭") } })
}
