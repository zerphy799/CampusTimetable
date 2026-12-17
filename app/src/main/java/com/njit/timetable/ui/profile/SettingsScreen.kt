package com.njit.timetable.ui.profile

import androidx.compose.foundation.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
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
import com.njit.timetable.ui.timetable.observeSchedule
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    app: TimetableApplication,
    onBack: () -> Unit
) {
    val showSelfStudy by app.settingsStore.showSelfStudy.collectAsState(initial = false)
    val showImported by app.settingsStore.showImported.collectAsState(initial = true)
    val showManual by app.settingsStore.showManual.collectAsState(initial = true)
    val current by remember(app) { app.observeSchedule() }.collectAsState(initial=null)
    var manage by remember { mutableStateOf(false) }
    if(manage) com.njit.timetable.ui.timetable.SemesterDialog(app) { manage=false }
    val scope = rememberCoroutineScope()

    val mode by app.settingsStore.darkMode.collectAsState(initial = "SYSTEM")
    val colors = MaterialTheme.colorScheme
    Scaffold(topBar = {
        TopAppBar(title = { Text("设置") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
        })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text("外观", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("SYSTEM" to "跟随系统", "OFF" to "浅色", "ON" to "深色").forEach { (value, label) ->
                    FilterChip(selected = mode == value, onClick = { scope.launch { app.settingsStore.setDarkMode(value) } },
                        label = { Text(label) })
                }
            }
            Text("课表显示", Modifier.padding(top = 12.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
            Surface(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    SettingsSwitch("显示自习/独立学习课", showSelfStudy) { v ->
                        scope.launch { app.settingsStore.setShowSelfStudy(v) }
                    }
                    SettingsSwitch("显示导入的课程", showImported) { v ->
                        scope.launch { app.settingsStore.setShowImported(v) }
                    }
                    SettingsSwitch("显示手动添加的课程", showManual) { v ->
                        scope.launch { app.settingsStore.setShowManual(v) }
                    }
                }
            }
            Text("如果旧课表缺少自习课，请重新导入原 Excel 文件。", Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            Text("学期", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.primary)
            Spacer(Modifier.height(8.dp))
            Surface(onClick={manage=true},shape=RoundedCornerShape(18.dp)) {
                ListItem(headlineContent={Text("学期管理")},supportingContent={
                    Text(current?.let { schedule ->
                        "${schedule.term.label} · ${schedule.term.start} 开学" +
                            (schedule.lastWeek?.let { " · 共 $it 周" } ?: " · 待导入课表")
                    } ?: "请选择学年、学期和开学日期")
                },trailingContent={ Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,null) })
            }
            Spacer(Modifier.height(18.dp))
            Text("通知设置",style=MaterialTheme.typography.titleMedium)
            val uid by app.semesters.user.collectAsState(initial=-1L)
            if(uid>=0) key(uid) { ExamReminderSettings(app,uid) }
            Spacer(Modifier.height(24.dp))
            ReleaseSettings(app)
            Spacer(Modifier.height(24.dp))
            AboutProject()
        }
    }
}

@Composable
internal fun SettingsSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun ExamReminderSettings(app:TimetableApplication,uid:Long) {
    val alerts by remember(uid) { app.settingsStore.reminders(uid) }.collectAsState(initial=false)
    val scope=rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var allowed by remember { mutableStateOf(app.localSchedule.canNotify()) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        allowed=app.localSchedule.canNotify()
        scope.launch { app.localSchedule.refresh() }
    }
    val launcher=androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        allowed=granted && app.localSchedule.canNotify()
        scope.launch { app.settingsStore.reminders(uid,allowed);app.localSchedule.refresh() }
        message=if(allowed) "" else "通知未获允许，考试提醒未开启。"
    }
    Surface(shape=RoundedCornerShape(18.dp),modifier=Modifier.padding(top=8.dp)) {
        Column(Modifier.padding(horizontal=16.dp,vertical=6.dp)) {
            SettingsSwitch("考试提醒",alerts && allowed) { enabled ->
                message=""
                if(enabled && android.os.Build.VERSION.SDK_INT>=33 &&
                    androidx.core.content.ContextCompat.checkSelfPermission(app,android.Manifest.permission.POST_NOTIFICATIONS)
                    !=android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    allowed=app.localSchedule.canNotify()
                    if(enabled && !allowed) message="系统通知已关闭，请在应用通知设置中允许提醒。"
                    scope.launch { app.settingsStore.reminders(uid,enabled && allowed);app.localSchedule.refresh() }
                }
            }
            Text("仅提醒当前账号所选学期已同步且时间明确的考试。计划提前 1 小时通知，系统省电可能导致延迟。",style=MaterialTheme.typography.bodySmall)
            if(alerts && !allowed) TextButton(onClick={
                scope.launch { app.settingsStore.reminders(uid,false);app.localSchedule.refresh() }
            }) { Text("系统已拦截通知 · 关闭提醒") }
            if(message.isNotBlank()) Text(message,color=MaterialTheme.colorScheme.primary,modifier=Modifier.padding(vertical=8.dp))
            Spacer(Modifier.height(8.dp))
        }
    }
}
