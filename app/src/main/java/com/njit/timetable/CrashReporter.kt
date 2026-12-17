package com.njit.timetable

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 正式包只写最近一次崩溃标记，不保留异常内容、设备型号或堆栈。 */
object CrashReporter {

    private const val TAG = "CampusTimetable"
    private const val FILE_NAME = "last-crash.txt"

    @Volatile
    var lastCrash: String? = null
        private set

    fun clearLegacyDetails(context: Context) {
        if (BuildConfig.DEBUG) return
        val dir = File(context.filesDir, "crash")
        dir.listFiles()?.filter { it.isFile && it.name.matches(Regex("crash-[0-9]+[.]txt")) }?.forEach { it.delete() }
        val last = File(dir, FILE_NAME)
        if (last.isFile && last.length() > 7) last.writeText("crashed")
    }

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val text = if (BuildConfig.DEBUG) buildText(thread.name, throwable) else "crashed"
                lastCrash = text
                if (BuildConfig.DEBUG) Log.e(TAG, "uncaught exception", throwable)
                writeInternal(appContext, text)
                if (BuildConfig.DEBUG) writeDownloads(appContext, text)
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    /** 读取上一次崩溃文本（若存在） */
    fun readLast(context: Context): String? {
        lastCrash?.let { return it }
        return runCatching {
            val f = File(File(context.filesDir, "crash"), FILE_NAME)
            if (f.exists()) { if (BuildConfig.DEBUG) f.readText() else "crashed" } else null
        }.getOrNull()
    }

    fun clear(context: Context) {
        lastCrash = null
        runCatching { File(File(context.filesDir, "crash"), FILE_NAME).delete() }
    }

    private fun buildText(threadName: String, throwable: Throwable): String {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date())
        return buildString {
            append("时间: ").append(time).append('\n')
            append("设备: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
            append("系统: Android ").append(Build.VERSION.RELEASE)
                .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
            append("App : ").append(BuildConfig.VERSION_NAME).append('\n')
            append("线程: ").append(threadName).append("\n\n")
            append(Log.getStackTraceString(throwable))
        }
    }

    private fun writeInternal(context: Context, text: String) {
        val dir = File(context.filesDir, "crash")
        if (!dir.exists()) dir.mkdirs()
        File(dir, FILE_NAME).writeText(text)
    }

    private fun writeDownloads(context: Context, text: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "课表助手崩溃日志-${System.currentTimeMillis()}.txt")
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        uri?.let {
            context.contentResolver.openOutputStream(it)?.use { os -> os.write(text.toByteArray()) }
        }
    }
}
