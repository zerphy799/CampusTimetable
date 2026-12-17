package com.njit.timetable.data.remote

import com.njit.timetable.data.remote.JwglxtApi.GradeRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import java.io.IOException

/** 对应学校“学生成绩查询”表格与“查看”弹窗。仅向当前教务站点回传本次列表的行参数。 */
internal object GradeSync {
    const val PAGE = "cjcx/cjcx_cxDgXscj.html?gnmkdm=N305005&layout=default"
    const val LIST = "cjcx/cjcx_cxXsgrcj.html?doType=query&gnmkdm=N305005"
    const val DETAIL = "cjcx/cjcx_cxCjxqGjh.html?gnmkdm=N305005"

    private fun JSONObject.value(key: String): String {
        val v = opt(key) ?: opt(key.uppercase())
        return if (v is Number || v is String) v.toString().trim().takeUnless { it == "null" }.orEmpty() else ""
    }

    suspend fun fetch(
        term: AcademicTerm,
        verify: () -> Unit,
        post: suspend (String, Map<String,String>) -> String
    ): List<GradeRow> = coroutineScope {
        val items = AcademicQuery.pages { page ->
            verify()
            val form = term.form + mapOf(
                "sfzgcj" to "", "cxbkjgcj" to "", "kcbj" to "", "pkey" to "",
                "queryModel.showCount" to "200", "queryModel.currentPage" to page.toString(),
                "queryModel.sortName" to "", "queryModel.sortOrder" to "asc",
                "_search" to "false", "time" to (page - 1).toString(), "nd" to System.currentTimeMillis().toString()
            )
            post(LIST, form).also { verify() }
        }
        val permits = Semaphore(2)
        items.map { item ->
            async {
                val row = GradeDetails.row(item)
                val year = item.value("xnm").ifEmpty { term.form.getValue("xnm") }
                val semester = item.value("xqm").ifEmpty { term.form.getValue("xqm") }
                // 不尝试没有“查看”权限的记录，也不根据课程代码拼造教学班或用户标识。
                if (row.classId.isBlank() || row.course.isBlank() || item.value("sfcxkkxq") == "0" ||
                    year != term.year.toString() || semester !in listOf(term.form["xqm"],term.term.toString()))
                    return@async row
                val args = mapOf("jxb_id" to row.classId, "xnm" to year, "xqm" to semester,
                    "xh_id" to item.value("xh_id"), "kcmc" to row.course)
                permits.withPermit {
                    currentCoroutineContext().ensureActive()
                    verify()
                    val parts = try {
                        val response = post(DETAIL, args)
                        GradeDetails.parse(response, row.classId)
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (expired: SessionExpiredException) {
                        throw expired
                    } catch (_: IOException) {
                        emptyList()
                    } catch (_: QueryUnavailable) {
                        emptyList()
                    } catch (_: org.json.JSONException) {
                        emptyList()
                    } catch (_: IllegalArgumentException) {
                        emptyList()
                    }
                    verify()
                    if (parts.isEmpty()) row else row.copy(parts = parts, detailsAt = System.currentTimeMillis())
                }
            }
        }.awaitAll().also { verify() }
    }
}
