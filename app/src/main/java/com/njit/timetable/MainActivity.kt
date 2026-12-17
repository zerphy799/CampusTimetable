package com.njit.timetable

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.njit.timetable.ui.navigation.AppNavHost
import com.njit.timetable.ui.profile.*
import com.njit.timetable.ui.theme.CampusTimetableTheme
import com.njit.timetable.data.local.CacheMaintenance
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val app = application as TimetableApplication
            val settings = app.settingsStore
            val darkMode by settings.darkMode.collectAsStateWithLifecycle(initialValue = "SYSTEM")
            val revision by settings.acceptedRevision.collectAsStateWithLifecycle(initialValue = null)
            CampusTimetableTheme(darkMode = darkMode) {
                Surface(Modifier.fillMaxSize()) {
                    when {
                        revision == null -> Loading()
                        needsConsent(revision.orEmpty()) -> ConsentDialog(app) { finishAndRemoveTask() }
                        else -> AcceptedApp(app)
                    }
                }
            }
        }
    }
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
private fun AcceptedApp(app: TimetableApplication) {
    var ready by remember { mutableStateOf(false) }
    var crashed by remember { mutableStateOf(false) }
    LaunchedEffect(app) {
        crashed = withContext(Dispatchers.IO) {
            DiagLog.init(app)
            runCatching { CrashReporter.clearLegacyDetails(app) }
            app.accounts.recoverCurrentAccount()
            CrashReporter.readLast(app) != null
        }
        ready = true
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            runCatching { app.settingsStore.clearObsoleteOptions() }
            runCatching { CacheMaintenance.pruneShares(app.cacheDir, BuildConfig.VERSION_NAME, now) }
            try {
                CacheMaintenance.pruneQueries(app.database, now)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 后台清理失败时留待下次启动，不能阻塞离线课表。
            }
        }
    }
    if (!ready) { Loading(); return }
    LaunchedEffect(app) { app.localSchedule.observe() }
    AppNavHost(app = app)
    if (crashed) {
        val dismiss = { CrashReporter.clear(app); crashed = false }
        AlertDialog(onDismissRequest = dismiss, title = { Text("上次运行意外结束") },
            text = { Text("请重试刚才的操作。如问题重复出现，可在设置中反馈。") },
            confirmButton = { TextButton(onClick = dismiss) { Text("知道了") } })
    }
}
