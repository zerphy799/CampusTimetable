package com.njit.timetable.ui.web

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.njit.timetable.TimetableApplication
import com.njit.timetable.BuildConfig

/**
 * 教务系统功能页（成绩查询 / 空教室等）。
 * 复用登录时已建立的 Cookie（WebView CookieManager 进程内共享），
 * 在已保存的 jwglxt 基础地址上拼接子路径打开。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun JwglxtWebScreen(
    app: TimetableApplication,
    title: String,
    pathSuffix: String,
    onBack: () -> Unit
) {
    var progress by remember { mutableIntStateOf(0) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    val base by app.settingsStore.jwglxtBase.collectAsState(initial = null)

    val uid by app.settingsStore.currentUserId.collectAsState(initial = -1L)
    val token by app.sessionGate.active.collectAsState()
    if (token?.userId != uid || base == null) {
        Button(onClick = onBack) { Text("请返回并重新登录教务系统") }
        return
    }
    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 顶栏
            Surface(color = MaterialTheme.colorScheme.primary) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 8.dp)
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = MaterialTheme.colorScheme.onPrimary)
                    }
                    Text(
                        title,
                        modifier = Modifier.align(Alignment.Center),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    IconButton(
                        onClick = { webView?.reload() },
                        modifier = Modifier.align(Alignment.CenterEnd)
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "刷新", tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.cacheMode = WebSettings.LOAD_NO_CACHE
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.setSupportMultipleWindows(false)
                        settings.javaScriptCanOpenWindowsAutomatically = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.userAgentString =
                            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                        setBackgroundColor(0xFFFFFFFF.toInt())

                        // 第三方 Cookie 接受是 per-WebView 的，跨 webvpn 子服务 hash 时必须放开，
                        // 否则成绩/空教室页可能因取不到登录 Cookie 而被踢回登录或白屏。
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                !com.njit.timetable.data.remote.AccessMode.school(request.url.toString())

                            override fun onPageFinished(view: WebView?, url: String?) {
                                progress = 100
                                loadError = null
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                super.onReceivedError(view, request, error)
                                if (request != null && request.isForMainFrame) {
                                    progress = 100
                                    loadError = if (BuildConfig.DEBUG) error?.description?.toString() ?: "页面加载失败"
                                        else "请检查网络连接后重试"
                                }
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }
                    }.also { webView = it }
                },
                update = { wv ->
                    val b = base
                    if (!b.isNullOrBlank()) {
                        if (com.njit.timetable.data.remote.AccessMode.academicBase("$b/") != b ||
                            !pathSuffix.startsWith("/") || pathSuffix.startsWith("//")) return@AndroidView
                        val target = b + pathSuffix
                        if (wv.tag != target) { wv.tag = target; wv.loadUrl(target) }
                    }
                },
                onRelease = { it.stopLoading(); it.destroy(); app.sessionGate.invalidate() }
            )
        }
        if (base == null) {
            Text(
                "尚未登录教务系统，请到个人中心登录教务账号",
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // 主框架加载失败：错误提示 + 重试
        if (base != null && loadError != null) {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "页面加载失败：$loadError",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                Button(onClick = {
                    loadError = null
                    webView?.reload()
                }) {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Text("  重新加载")
                }
            }
        }
    }
}
