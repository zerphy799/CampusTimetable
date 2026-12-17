package com.njit.timetable.ui.login

import android.annotation.SuppressLint
import com.njit.timetable.domain.engine.LoginNavigationPolicy
import android.net.Uri
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.njit.timetable.TimetableApplication
import com.njit.timetable.data.remote.Config
import com.njit.timetable.data.remote.AccessMode
import com.njit.timetable.data.remote.WebVpnCodec

@Composable
fun LoginScreen(
    app: TimetableApplication,
    onBack: () -> Unit,
    onLoginSuccess: () -> Unit,
    sync: Boolean=false
) {
    val viewModel: LoginViewModel = androidx.lifecycle.viewmodel.compose.viewModel {
        LoginViewModel(app,sync)
    }
    val loginState by viewModel.uiState.collectAsState()
    if(loginState.preview!=null || loginState.finishMessage!=null) {
        loginState.preview?.let { plan ->
            com.njit.timetable.ui.timetable.ScheduleDialog(plan,loginState.committing,loginState.saveError,
                {viewModel.commit(onLoginSuccess)},onLoginSuccess)
        }
        loginState.finishMessage?.let { message ->
            androidx.compose.material3.AlertDialog(onDismissRequest=onLoginSuccess,
                title={Text("已登录，未更新课表")},text={Text(message)},
                confirmButton={TextButton(onClick=onLoginSuccess){Text("知道了")}})
        }
        return
    }
    var attempt by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.key(attempt) {
        LoginPage(app, viewModel, onBack, onLoginSuccess) { attempt++ }
    }
}

@Composable
private fun LoginPage(app: TimetableApplication, viewModel: LoginViewModel, onBack: () -> Unit,
    onLoginSuccess: () -> Unit, restart: () -> Unit) {
    val state by viewModel.uiState.collectAsState()
    val diagnostics by app.settingsStore.diagnostics.collectAsState(initial = false)

    val bridgeToken = remember { java.util.UUID.randomUUID().toString() }
    var mode by remember { mutableStateOf(AccessMode.PORTAL) }
    var released by remember { mutableStateOf(false) }
    var autoFired by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf("") }
    var loadProgress by remember { mutableIntStateOf(0) }
    // 白屏 / 主框架加载失败的自动重载次数（有上限，避免死循环）
    var autoReloadCount by remember { mutableIntStateOf(0) }
    var automaticFetchRetries by remember { mutableIntStateOf(0) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // 全屏网页：启动直达服务端 302 登录端点 -> 移动端 CAS 表单，不加载极重的门户首页
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    released = false
                    @SuppressLint("SetJavaScriptEnabled")
                    settings.javaScriptEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.domStorageEnabled = true
                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    // 不允许多窗口：window.open() 直接在当前 WebView 跳转，避免临时 WebView 导致卡死
                    settings.setSupportMultipleWindows(false)
                    settings.javaScriptCanOpenWindowsAutomatically = true
                    settings.useWideViewPort = false
                    settings.loadWithOverviewMode = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    // 伪装标准 Chrome 移动 UA，避免 ensdp 识别 Android WebView 特征
                    settings.userAgentString =
                        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                    setBackgroundColor(0xFFFFFFFF.toInt())

                    // webvpn 各子服务同属 ensdp.njit.edu.cn 域，需放开 Cookie（含第三方）
                    // 才能让 CAS 登录态在 门户 / authserver / jwglxt 各 hash 间共享。
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                    // 不使用 addJavascriptInterface（会暴露 WebView 特征，ensdp 会隐藏页面主体）。
                    // 数据回传走 appbridge:// URL 拦截 + evaluateJavascript 返回值两种标准机制。

                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            super.onPageStarted(view, url, favicon)
                            // 离开教务页就重新武装自动抓取：否则"再次点登录"时 autoFired 仍是 true，
                            // 抓取脚本不会重新注入，界面会一直停在抓取遮罩上。
                            autoFired = false
                            if (released) return
                            if (Uri.parse(url.orEmpty()).path.orEmpty().contains("/authserver/")) {
                                viewModel.setStatus("请输入学号、密码和验证码登录")
                            }
                            currentUrl = url ?: currentUrl
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val url = request?.url?.toString() ?: return false
                            if (url.startsWith("appbridge://")) {
                                if (request?.isForMainFrame != true || request.url.getQueryParameter("token") != bridgeToken ||
                                    AccessMode.academicBase(view?.url.orEmpty()) == null) return true
                                val payload = request.url.getQueryParameter("payload").orEmpty()
                                com.njit.timetable.DiagLog.log("payload", "len=${payload.length}")
                                // NOJSON = 这次抓早了（会话还没建立）：重新武装，等下一跳再抓
                                if (payload == "NOJSON" || payload.isBlank()) autoFired = false
                                if (!released && viewModel.uiState.value.fetching) viewModel.onTimetableRaw(payload, onLoginSuccess)
                                return true
                            }
                            // 通用拦截：页面若跳出「真实内网地址」（手机校外直连必白屏），
                            // 实时改写回 webvpn 地址（已登录会话可直接访问 /http/<hash>）。
                            if (!AccessMode.school(url)) {
                                viewModel.onPageError("已拦截非学校页面")
                                return true
                            }
                            val wrapped = if (mode == AccessMode.CAMPUS) null else WebVpnCodec.toWebVpn(url)
                            if (wrapped != null) {
                                viewModel.setStatus("正在通过安全通道访问校内系统…")
                                view?.post { view.loadUrl(wrapped) }
                                return true
                            }
                            // 已在 ensdp 域（含 webvpn 302 链）一律放行，由内核自动加载
                            return false
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            if (released || view == null || view.url != url) return
                            currentUrl = url.orEmpty()
                            com.njit.timetable.DiagLog.log("page", "host=${Uri.parse(url.orEmpty()).host} jwglxt=${url.orEmpty().contains("/jwglxt/")}")
                            viewModel.onPageLoaded(url.orEmpty())
                            val u = url.orEmpty()
                            view?.evaluateJavascript("(document.body && (document.body.innerText || '').indexOf('票据验证') >= 0) ? 'TICKET_ERROR' : 'OK'") { result ->
                                if (!released && view.url == u && decodeJsValue(result) == "TICKET_ERROR") viewModel.onAuthenticationError()
                            }

                            // 进入教务系统（jwglxt）后保存基础地址并自动抓取课表
                            // 注意：必须匹配 /jwglxt/ 后面还有路径（如 /jwglxt/xtgl/），避免把 404 根路径误判
                            // 教务系统进主页前会先走内部 SSO（sso/jziotlogin → xtgl/login_slogin → ticketlogin），
                            // 在这些中间页抓取必然拿不到 kbList，必须跳过，否则 autoFired 白白用掉、之后不再抓。
                            val jwglxtTransient = u.contains("jziotlogin") ||
                                    u.contains("login_slogin") || u.contains("ticketlogin")
                            if (AccessMode.academicBase(u) != null && u.matches(Regex(".*/jwglxt/[a-zA-Z].*")) && !autoFired && !jwglxtTransient) {
                                autoFired = true
                                viewModel.saveJwglxtBase(u)
                                view?.postDelayed({
                                    if (released) return@postDelayed
                                    if (view.url != u) { autoFired = false; return@postDelayed }
                                    viewModel.onRetry()
                                    view.evaluateJavascript(viewModel.script(bridgeToken), null)
                                }, 1200)
                            }
                            // ensdp 登录页（兜底路径）：只保留 SSO 登录，隐藏账号表单并自动跳转统一身份认证
                            if (mode == AccessMode.PORTAL && Uri.parse(u).host == WebVpnCodec.GATEWAY_HOST && Uri.parse(u).path == "/enlink/sso/login") {
                                view?.postDelayed({
                                    if (released || view.url != u) return@postDelayed
                                    view.evaluateJavascript(SSO_ONLY_JS) { r ->
                                        val res = decodeJsValue(r)
                                        viewModel.setStatus(
                                            if (res.contains("CLICKED") || res.contains("DEFER"))
                                                "正在跳转到统一身份认证…"
                                            else "请点击下方 SSO 登录按钮"
                                        )
                                    }
                                }, 1200)
                            }
                            // ensdp 应用列表页（兜底路径）：自动跳转信息门户
                            if (mode == AccessMode.PORTAL && u.contains("enlink/#/client")) {
                                view?.postDelayed({
                                    if (released || view.url != u) return@postDelayed
                                    // 必须走网关认可的登录入口（会 302 建立后端会话）；
                                    // 直接跳 /http/<hash>/... 在未建立会话时会被网关 404。
                                    view.evaluateJavascript("location.href = '${Config.PORTAL_INDEX_URL}'; 'GO';", null)
                                }, 1000)
                            }
                            // 已登录的信息门户首页：自动搜索并进入教务系统
                            if (AccessMode.school(u) && Uri.parse(u).path.orEmpty().endsWith("/new/index.html")) {
                                viewModel.setStatus("登录成功，正在查找教务系统入口…")
                                view?.postDelayed({
                                    if (released || view.url != u) return@postDelayed
                                    view.evaluateJavascript(EHALL_AUTO_JS, null)
                                }, 1500)
                            }
                            // CAS 登录页（authserver）：不做任何 JS 注入，避免抢走密码框焦点，交给用户输入

                            // 白屏看门狗：页面加载完成后，若主体确实为空白（非预期），有限次自动重载
                            view?.postDelayed({
                                if (released || viewModel.uiState.value.fetching || view.url != u || LoginNavigationPolicy.requiresFreshLogin(u)) return@postDelayed
                                view.evaluateJavascript(BLANK_PROBE_JS) { r ->
                                    if (released || viewModel.uiState.value.fetching || view.url != u) return@evaluateJavascript
                                    val blank = decodeJsValue(r) == "BLANK"
                                    if (blank && autoReloadCount < MAX_AUTO_RELOAD) {
                                        autoReloadCount++
                                        autoFired = false
                                        viewModel.setStatus("页面空白，正在自动重载（$autoReloadCount/$MAX_AUTO_RELOAD）…")
                                        view.reload()
                                    }
                                }
                            }, 2000)
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            super.onReceivedError(view, request, error)
                            // 仅初始 GET 不可达时改走原门户，认证请求从不跨线路重放。
                            if (!released && request?.isForMainFrame == true && mode == AccessMode.CAMPUS &&
                                request.method == "GET" && request.url.toString() == mode.entry && view?.url == mode.entry) {
                                mode = AccessMode.PORTAL
                                view?.loadUrl(mode.entry)
                                return
                            }
                            // 只关心主框架错误（子资源失败不应触发整页重载）
                            if (request != null && request.isForMainFrame) {
                                if (LoginNavigationPolicy.requiresFreshLogin(request.url.toString(), request.method)) {
                                    viewModel.onAuthenticationError()
                                    return
                                }
                                val desc = error?.description?.toString() ?: "页面加载失败"
                                if (autoReloadCount < MAX_AUTO_RELOAD) {
                                    autoReloadCount++
                                    viewModel.setStatus("网络异常，正在自动重试（$autoReloadCount/$MAX_AUTO_RELOAD）…")
                                    view?.postDelayed({
                                        if (released || view.url != request.url.toString()) return@postDelayed
                                        autoFired = false
                                        view.reload()
                                    }, 800)
                                } else {
                                    viewModel.onPageError(desc)
                                }
                            }
                        }

                        override fun onReceivedHttpError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            errorResponse: WebResourceResponse?
                        ) {
                            super.onReceivedHttpError(view, request, errorResponse)
                            // 主框架 HTTP 错误（如门户/后端 404、5xx）：有限次自动重载，仍失败则提示
                            if (request != null && request.isForMainFrame) {
                                val code = errorResponse?.statusCode ?: 0
                                val badUrl = request.url?.toString().orEmpty()
                                if (LoginNavigationPolicy.requiresFreshLogin(badUrl, request.method)) {
                                    viewModel.onAuthenticationError()
                                    return
                                }
                                // 网关 /http/<hash> 直连在「未建立后端会话」时必 404：
                                // 这时不能反复 reload，而是回到网关认可的登录入口重新走 302 链
                                if (code == 404 && badUrl.contains("/http/webvpn") && autoReloadCount < MAX_AUTO_RELOAD) {
                                    autoReloadCount++
                                    viewModel.setStatus("入口会话未建立，正在重新进入登录入口（$autoReloadCount/$MAX_AUTO_RELOAD）…")
                                    view?.postDelayed({
                                        if (released || view.url != request.url.toString()) return@postDelayed
                                        autoFired = false
                                        view.loadUrl(mode.entry)
                                    }, 600)
                                    return
                                }
                                if (code == 404 || code >= 500) {
                                    if (autoReloadCount < MAX_AUTO_RELOAD) {
                                        autoReloadCount++
                                        viewModel.setStatus("服务器返回 $code，正在自动重试（$autoReloadCount/$MAX_AUTO_RELOAD）…")
                                        view?.postDelayed({
                                            if (released || view.url != badUrl) return@postDelayed
                                            autoFired = false
                                            view.reload()
                                        }, 800)
                                    } else {
                                        viewModel.onPageError("HTTP $code")
                                    }
                                }
                            }
                        }
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            loadProgress = newProgress
                            viewModel.onProgress(newProgress)
                        }

                        override fun onConsoleMessage(message: ConsoleMessage?): Boolean {
                            com.njit.timetable.DiagLog.log("console", "level=${message?.messageLevel()}")
                            if (com.njit.timetable.BuildConfig.DEBUG && message != null && message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                viewModel.onConsoleError(message.message())
                            }
                            return true
                        }
                    }

                    // 不在 factory 里加载 URL，等下面的 LaunchedEffect 决定加载哪个地址
                }
            },
            update = { wv -> webView = wv },
            onReset = null,
            onRelease = { wv ->
                released = true
                wv.stopLoading()
                wv.webViewClient = WebViewClient()
                wv.webChromeClient = WebChromeClient()
                wv.destroy()
                if(viewModel.uiState.value.preview==null && viewModel.uiState.value.finishMessage==null) viewModel.cancelLogin()
            }
        )

        // 启动时直达服务端登录端点（302 -> 移动端 CAS 表单），不渲染极重的门户首页
        androidx.compose.runtime.LaunchedEffect(webView) {
            val wv = webView ?: return@LaunchedEffect
            if (currentUrl.isBlank()) {
                try {
                    if (kotlinx.coroutines.withTimeoutOrNull(5000) { viewModel.prepareLogin() } == null) {
                        viewModel.setStatus("清理登录会话超时，请返回后重试")
                        return@LaunchedEffect
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    viewModel.setStatus("无法清理旧会话，请检查系统 WebView 后重试")
                    return@LaunchedEffect
                }
                mode = AccessMode.resolve()
                viewModel.setStatus("正在进入学校统一身份认证…")
                wv.loadUrl(mode.entry)
            }
        }


        // 顶部：返回按钮 + 加载进度
        // 抓取课表期间：整屏 loading 遮住教务网页（后台爬取，完成后自动返回课表）
        if (state.fetching) {
            androidx.compose.runtime.LaunchedEffect(state.fetchId) {
                kotlinx.coroutines.delay(115000)
                webView?.evaluateJavascript("window.__ctFetchRun=(window.__ctFetchRun||0)+1; if(window.__ctFetchController)window.__ctFetchController.abort(); clearTimeout(window.__ctFetchRetry);", null)
                val wv = webView
                if (automaticFetchRetries == 0 && AccessMode.academicBase(wv?.url.orEmpty()) != null) {
                    automaticFetchRetries++
                    viewModel.onRetry()
                    viewModel.setStatus("首次抓取未完成，正在自动重试…")
                    wv?.evaluateJavascript(viewModel.script(bridgeToken), null)
                } else viewModel.onTimeout()
            }
        }
        if (state.fetching) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = Color.Black.copy(alpha = 0.72f)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(color = Color.White)
                    Spacer(Modifier.size(16.dp))
                    Text(
                        text = state.status.ifBlank { "正在抓取课表…" },
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "验证账号后，仅在确认更新时替换课表",
                        color = Color.White.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.labelSmall
                    )
                    Spacer(Modifier.size(12.dp))
                    // 兜底出口：抓取迟迟不返回时，用户可以直接退出，不会被困住
                    TextButton(onClick = onBack) { Text("返回课表", color = Color.White) }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .shadow(4.dp, CircleShape)
                        .size(48.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (state.fetching || state.progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { state.progress / 100f },
                        modifier = Modifier
                            .width(120.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.White.copy(alpha = 0.6f)
                    )
                }
            }
        }

        // 底部：状态浮层
        AnimatedVisibility(
            visible = state.status.isNotBlank(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 6.dp)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(8.dp, RoundedCornerShape(16.dp)),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state.fetching) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.status,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 18.sp
                        )
                        if (loadProgress < 100) Text(
                            text = "页面加载 $loadProgress%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 14.sp
                        )
                        if (com.njit.timetable.BuildConfig.DEBUG && diagnostics && state.consoleError != null) {
                            Text(
                                text = "JS 诊断: ${state.consoleError}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                            )
                        }
                    }
                    if (state.canRetry) {
                        Button(
                            // 智能重试：已在教务系统则重新抓课表；在门户则重新找教务入口；
                            // 都不是（登录阶段失败）则重新走登录端点
                            onClick = {
                                automaticFetchRetries = 0
                                val wv = webView
                                when {
                                    state.authenticationFailed || LoginNavigationPolicy.requiresFreshLogin(currentUrl) -> restart()
                                    AccessMode.academicBase(currentUrl) != null -> {
                                        viewModel.onRetry()
                                        wv?.post { wv.evaluateJavascript(viewModel.script(bridgeToken), null) }
                                    }
                                    currentUrl.contains("/new/index.html") -> {
                                        viewModel.setStatus("正在重新查找教务系统入口…")
                                        wv?.post { wv.evaluateJavascript(EHALL_AUTO_JS, null) }
                                    }
                                    else -> {
                                        autoReloadCount = 0
                                        viewModel.setStatus("正在重新进入统一身份认证…")
                                        wv?.post { wv.loadUrl(mode.entry) }
                                    }
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(if (state.authenticationFailed) "重新认证" else "重试", fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        // 诊断模式只显示连接主机，避免暴露 URL 中的登录票据。
        if (com.njit.timetable.BuildConfig.DEBUG && diagnostics) Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(8.dp),
            color = Color.Black.copy(alpha = 0.75f),
            shape = RoundedCornerShape(8.dp)
        ) {
            Column(modifier = Modifier.padding(8.dp)) {
                Text(
                    text = "$loadProgress%",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall
                )
                Text(
                    text = Uri.parse(currentUrl).host ?: "加载中…",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2
                )
            }
        }
    }
}
