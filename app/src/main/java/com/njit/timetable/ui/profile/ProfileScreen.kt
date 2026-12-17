package com.njit.timetable.ui.profile

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.njit.timetable.TimetableApplication
import com.njit.timetable.BuildConfig
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    app: TimetableApplication,
    onOpenLogin: () -> Unit,
    onOpenUserManage: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGpa: () -> Unit,
    onOpenGrade: () -> Unit,
    onOpenExam: () -> Unit,
    onOpenRoom: () -> Unit
) {
    val viewModel: ProfileViewModel = androidx.lifecycle.viewmodel.compose.viewModel {
        ProfileViewModel(app)
    }
    val currentUser by viewModel.currentUser.collectAsState()
    val snapshot by viewModel.grades.collectAsState()
    val updating by viewModel.updating.collectAsState()
    val updateError by viewModel.updateError.collectAsState()
    val gpaText = snapshot.summary.average?.let { "%.2f".format(it) } ?: "—"
    val gpaCredit = snapshot.summary.credits

    val colors = MaterialTheme.colorScheme
    val name = currentUser?.name?.ifBlank { "已登录" } ?: "访客"
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("个人中心", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = onOpenSettings) { Icon(Icons.Filled.Settings, "设置") }
        }
        Row(Modifier.fillMaxWidth().clickable(onClick = onOpenUserManage).padding(vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = CircleShape, color = colors.secondaryContainer) {
                Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Person, null, Modifier.size(30.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleLarge)
                Text(currentUser?.studentId?.takeIf { it.isNotBlank() } ?: "登录后可同步课表与成绩",
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Text("用户管理", style = MaterialTheme.typography.labelLarge, color = colors.primary)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.primary)
        }
        Surface(color = colors.primaryContainer, shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 6.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("平均绩点 / 5", style = MaterialTheme.typography.labelLarge)
                        Text(gpaText, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("已计入学分", style = MaterialTheme.typography.labelLarge)
                        Text(if (snapshot.updatedAt > 0L) "%.1f".format(gpaCredit) else "—",
                            style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    }
                }
                HorizontalDivider(Modifier.padding(top = 14.dp), color = colors.onPrimaryContainer.copy(alpha = .16f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (snapshot.updatedAt > 0L) java.time.Instant.ofEpochMilli(snapshot.updatedAt)
                        .atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm 更新"))
                        else "暂无本地成绩", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { if (currentUser==null || app.sessionGate.active.value?.userId!=currentUser?.id) onOpenLogin() else viewModel.refreshGrades() }, enabled = !updating) {
                        Text(if (updating) "同步成绩和分项…" else "更新成绩与绩点", color = colors.onPrimaryContainer)
                    }
                }
                if (updating) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        updateError?.let { Text(it, Modifier.padding(top = 8.dp), color = colors.error) }
        Text("教务服务", Modifier.padding(top = 24.dp, bottom = 10.dp), style = MaterialTheme.typography.titleMedium)
        Surface(shape = RoundedCornerShape(20.dp)) {
            Column {
                ProfileItem(Icons.Filled.School, "成绩查询", onOpenGrade)
                HorizontalDivider(Modifier.padding(start = 58.dp))
                ProfileItem(Icons.Filled.BarChart, "绩点分析", onOpenGpa)
                HorizontalDivider(Modifier.padding(start = 58.dp))
                ProfileItem(Icons.Filled.CalendarMonth, "考试安排", onOpenExam)
                HorizontalDivider(Modifier.padding(start = 58.dp))
                ProfileItem(Icons.Filled.MeetingRoom, "空教室查询", onOpenRoom)
            }
        }
        Spacer(Modifier.height(14.dp))
        Surface(shape = RoundedCornerShape(20.dp)) {
            ProfileItem(Icons.Filled.PersonAdd, "登录 / 添加教务账号", onOpenLogin)
        }
    }
}

@Composable
private fun ProfileItem(icon: ImageVector, label: String, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = action).heightIn(min = 62.dp).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
