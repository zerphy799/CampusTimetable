package com.njit.timetable

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 诊断日志：把 WebView console / URL 跳转 / 抓取回传 / 接口报文写到外部私有目录，便于用 adb 取证。 */
object DiagLog {
    private const val TAG = "CampusTimetable"
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.CHINA)
    @Volatile
    private var file: File? = null

    fun init(context: Context) {
        if (!BuildConfig.DEBUG) return
        runCatching {
            val dir = context.getExternalFilesDir(null) ?: context.filesDir
            val f = File(dir, "diag.txt")
            if (f.exists() && f.length() > 2_000_000) f.delete()
            file = f
            log("app", "=== start v${BuildConfig.VERSION_NAME} ===")
        }
    }

    fun log(tag: String, msg: String) {
        if (!BuildConfig.DEBUG) return
        val line = "${fmt.format(Date())} [$tag] ${msg.replace('\n', ' ').take(600)}"
        Log.i(TAG, line)
        runCatching {
            val f = file ?: return
            synchronized(this) {
                f.appendText(line + "\n")
            }
        }
    }
}
