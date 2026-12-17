package com.njit.timetable.data.remote

import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 直接复用 WebView 里已经建立的 WebVPN + 教务会话（Cookie）去请求正方接口，
 * 用于「成绩查询 / 空教室查询」原生界面 —— 不再把教务网页塞给用户。
 */
object JwglxtApi {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(Config.CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
        .readTimeout(Config.READ_TIMEOUT_SEC, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    data class GradeRow(
        val course: String,
        val credit: String,
        val score: String,
        val gpa: String,
        val type: String,
        val term: String,
        val teacher: String,
        val detail: String, // 兼容 2.13 及以前的本地快照
        val classId: String = "",
        val parts: List<GradePart> = emptyList(),
        val detailsAt: Long = 0L,
        val courseCode: String = "",
        val attempt: String = "",
        val detailStale: Boolean = false
    )

    private fun cookieFor(url: String): String =
        CookieManager.getInstance().getCookie(url).orEmpty()

    private suspend fun post(
        url: String, form: Map<String, String>, referer: String = url,
        verify: () -> Unit = {}, detail: Boolean = false
    ): String =
        withContext(Dispatchers.IO) {
            val body = FormBody.Builder().apply {
                form.forEach { (k, v) -> add(k, v) }
            }.build()
            verify()
            val request = Request.Builder()
                .url(url)
                .post(body)
                .header("Cookie", cookieFor(url))
                .header("Referer", referer)
                .header("X-Requested-With", "XMLHttpRequest")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36")
                .build()
            verify()
            val call = client.newCall(request)
            if (detail) call.timeout().timeout(10, TimeUnit.SECONDS)
            call.execute().use { resp ->
                verify()
                val text = resp.body?.string().orEmpty()
                if (resp.isRedirect || resp.code == 401) throw SessionExpiredException("登录已失效，请重新登录")
                if (resp.code == 403 || resp.code == 404) throw QueryUnavailable("学校未开放该入口，请从教务原页查询")
                if (!resp.isSuccessful) throw java.io.IOException("HTTP ${resp.code}")
                text
            }
        }

    suspend fun grades(
        base: String, xnm: String, xqm: String, verify: () -> Unit
    ): List<GradeRow> {
        require(AccessMode.academicBase("$base/") == base)
        val term = AcademicTerm(xnm.toInt(), xqm.toInt())
        return withContext(Dispatchers.IO) {
            GradeSync.fetch(term, verify) { path, form ->
                post("$base/$path", form, "$base/${GradeSync.PAGE}", verify, path == GradeSync.DETAIL)
            }
        }
    }

    suspend fun query(base: String, menu: String, request: Map<String,String>, verify: () -> Unit): List<JSONObject> {
        require(AccessMode.academicBase("$base/") == base)
        return AcademicQuery.pages { page ->
            verify()
            val body = request + mapOf("queryModel.currentPage" to page.toString(),
                "queryModel.showCount" to "200", "queryModel.sortName" to "",
                "queryModel.sortOrder" to "asc", "time" to page.toString(),
                "_search" to "false", "nd" to System.currentTimeMillis().toString())
            post("$base/$menu&doType=query", body).also { verify() }
        }
    }
}
