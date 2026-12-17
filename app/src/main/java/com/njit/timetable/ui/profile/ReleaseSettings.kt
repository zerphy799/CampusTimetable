package com.njit.timetable.ui.profile

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.njit.timetable.BuildConfig
import com.njit.timetable.TimetableApplication
import kotlinx.coroutines.*
import java.io.File

private enum class Panel(val label: String) {
    UPDATE("检查更新"), LOG("更新日志"), SHARE("分享应用"), FEEDBACK("意见反馈"), REVOKE("撤回同意")
}

private fun Context.tip(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
private fun Context.openPage(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        .onFailure { tip("无法打开浏览器，请复制链接后手动打开") }
}
private fun Context.copyText(value: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("校园课表助手", value))
    if (android.os.Build.VERSION.SDK_INT < 33) tip("已复制")
}
private fun Context.shareText(value: String) {
    runCatching {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, value)
        startActivity(Intent.createChooser(send, "选择接收应用"))
    }.onFailure { tip("没有可用的分享应用") }
}
private suspend fun Context.sharePackage() {
    try {
        val uri = withContext(Dispatchers.IO) {
            check(!BuildConfig.DEBUG && applicationInfo.splitSourceDirs.isNullOrEmpty())
            val dir = File(cacheDir, "distribution").apply { mkdirs() }
            val apk = File(dir, "CampusTimetable-${BuildConfig.VERSION_NAME}.apk")
            val source = File(applicationInfo.sourceDir)
            val tmp = File.createTempFile("share", ".tmp", cacheDir)
            try {
                source.copyTo(tmp, overwrite = true)
                check(tmp.length() == source.length() && tmp.renameTo(apk))
            } finally { tmp.delete() }
            FileProvider.getUriForFile(this@sharePackage, "$packageName.packages", apk)
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("APK", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, "仅分享安装包"))
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { tip("无法分享安装包，请检查存储空间或使用完整正式版") }
}

@Composable
private fun Entry(label: String, detail: String? = null, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = click).heightIn(min = 54.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Group(title: String, body: @Composable ColumnScope.() -> Unit) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(8.dp))
    Surface(shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), content = body)
    }
}

@Composable
internal fun ReleaseSettings(app: TimetableApplication) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val url = Distribution.link
    var panel by remember { mutableStateOf<Panel?>(null) }
    var doc by remember { mutableStateOf<Policy?>(null) }
    Group("版本与反馈") {
        Entry(Panel.UPDATE.label, "v${BuildConfig.VERSION_NAME}") { panel = Panel.UPDATE }
        Entry(Panel.LOG.label) { panel = Panel.LOG }
        Entry(Panel.SHARE.label, "链接、二维码、安装包") { panel = Panel.SHARE }
        Entry(Panel.FEEDBACK.label) { panel = Panel.FEEDBACK }
    }
    Spacer(Modifier.height(24.dp))
    Group("隐私与协议") {
        Policy.values().forEach { p -> Entry(p.title) { doc = p } }
        Entry(Panel.REVOKE.label) { panel = Panel.REVOKE }
    }
    doc?.let { PolicyDialog(it) { doc = null } }
    panel?.let { current ->
        val close = { panel = null }
        var busy by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { if (!busy) close() },
            title = { Text(current.label) },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (current) {
                        Panel.LOG -> Text(Distribution.history)
                        Panel.UPDATE -> CheckVersion(url)
                        Panel.SHARE -> {
                            val qr = remember(url) {
                                Bitmap.createBitmap(Distribution.qrPixels(url, 512), 512, 512,
                                    Bitmap.Config.ARGB_8888).asImageBitmap()
                            }
                            Image(qr, "公开下载二维码", Modifier.size(192.dp).align(Alignment.CenterHorizontally))
                            Text(url)
                            Row {
                                TextButton(onClick = { ctx.copyText(url) }) { Text("复制链接") }
                                TextButton(onClick = { ctx.shareText(Distribution.shareMessage) }) { Text("分享链接") }
                            }
                            Text("任何人都可以扫码或打开链接下载。分享链接会附上应用介绍，不含账号、成绩或课表。")
                            OutlinedButton(enabled = !busy, onClick = {
                                busy = true
                                scope.launch { try { ctx.sharePackage() } finally { busy = false } }
                            }) { Text(if (busy) "正在准备…" else "分享安装包") }
                        }
                        Panel.FEEDBACK -> {
                            var draft by remember { mutableStateOf("") }
                            Text("请描述操作步骤、预期和实际结果。请勿填写学号、密码或验证码。内容仅在你选择发送后交给接收方。")
                            OutlinedTextField(value = draft, onValueChange = { draft = it.take(1500) },
                                modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 6,
                                label = { Text("问题或建议") })
                            Row {
                                TextButton(enabled = draft.isNotBlank(), onClick = { ctx.copyText(draft.trim()) }) { Text("复制内容") }
                                TextButton(enabled = draft.isNotBlank(), onClick = { ctx.shareText(draft.trim()) }) { Text("分享反馈") }
                            }
                        }
                        Panel.REVOKE -> Text("撤回后会结束应用登录会话，并返回首次使用提示。本机课表等数据将保留。如需删除，请先在用户管理中删除账号。")
                    }
                }
            },
            confirmButton = {
                if (current == Panel.REVOKE) TextButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        try { app.accounts.withdrawConsent() }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { busy = false; ctx.tip("撤回失败，请重试") }
                    }
                }) { Text("确认撤回", color = MaterialTheme.colorScheme.error) }
                else TextButton(enabled = !busy, onClick = close) { Text("关闭") }
            },
            dismissButton = {
                if (current == Panel.REVOKE) TextButton(enabled = !busy, onClick = close) { Text("取消") }
            })
    }
}

@Composable
internal fun AboutProject() {
    val ctx = LocalContext.current
    val colors = MaterialTheme.colorScheme
    Group("关于") {
        Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("校园课表助手 v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
            Text("由无数个 Bug 和一点点灵感组成。")
            Text("开发初衷很简单，既然教务系统和奥卢课表不能自己合并，那就写个软件让它们合并。")
            Text("没有广告，没有会员，也没有充钱变强。")
            HorizontalDivider()
            Text("⭐ 开源计划", style = MaterialTheme.typography.titleMedium)
            Text("本项目已在 GitHub 公开。")
            Text("听说每增加一颗 Star，开发者修复 Bug 的概率就会提高 0.01%。")
            Text("虽然这个结论未经科学验证，但你可以试试。")
            Text(Distribution.repository, style = MaterialTheme.typography.bodyMedium, color = colors.primary)
            Button(modifier = Modifier.fillMaxWidth(), onClick = { ctx.openPage(Distribution.repository) }) {
                Text("GitHub · 投喂一颗 Star")
            }
            TextButton(onClick = { ctx.copyText(Distribution.repository) }) { Text("复制仓库地址") }
            Text("独立开发的非官方工具，请以学校教务系统及正式通知为准。",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun CheckVersion(url: String) {
    val ctx = LocalContext.current
    Text("当前版本 v${BuildConfig.VERSION_NAME}")
    Text("打开蒲公英公开下载页，核对版本号。如有新版，可直接下载并覆盖安装。")
    OutlinedButton(onClick = { ctx.openPage(url) }) { Text("打开下载页") }
}
