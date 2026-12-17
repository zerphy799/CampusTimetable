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
fun UserManageScreen(
    app: TimetableApplication,
    onBack: () -> Unit,
    onAddAccount: () -> Unit
) {
    val users by app.database.userDao().observeAll().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    var pending by remember { mutableStateOf<Long?>(null) }
    users.firstOrNull { it.id == pending }?.let { user ->
        AlertDialog(onDismissRequest = { pending = null }, title = { Text("删除用户？") },
            text = { Text("将移除 ${user.name} 及其本地课表和缓存。此操作无法撤销。") },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("取消") } },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    scope.launch { app.accounts.deleteUser(user.id) }
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            })
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("用户管理") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
        })
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("点击账号即可切换课表与成绩，各账号的数据独立保存。", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                Button(onClick = onAddAccount, modifier = Modifier.fillMaxWidth()) { Text("添加教务账号") }
                TextButton(onClick = { scope.launch { app.accounts.switchUser(0) } }) { Text("切换到访客课表（未登录导入）") }
            }
            if (users.isEmpty()) item { Text("暂无用户，请先登录教务系统") }
            items(users) { u ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (u.isDefault) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surface
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                scope.launch {
                                    app.accounts.switchUser(u.id)
                                }
                            }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(u.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("学号: ${u.studentId}", style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (u.isDefault) {
                            Icon(Icons.Filled.Check, contentDescription = "当前", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = {
                            pending = u.id
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = "删除", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}
