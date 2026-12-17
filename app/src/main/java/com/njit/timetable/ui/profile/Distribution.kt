package com.njit.timetable.ui.profile

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.njit.timetable.BuildConfig
internal object Distribution {
    // 只允许本项目的公开下载短码。这里不得填写 API Key、口令或管理地址。
    private const val SHORTCUT = "xykbzs-android"
    val link = requireNotNull(downloadUrl(SHORTCUT))
    const val repository = "https://github.com/zerphy799/CampusTimetable"

    val shareMessage = """
        📚 还在教务系统和 Excel 之间反复横跳？

        给你发现了一个好东西——校园课表助手！

        📅 中外方课表合二为一
        🇫🇮 奥卢外方课表一键导入
        📊 成绩明细与绩点分析
        📝 考试安排与考前提醒
        🏫 空教室随时查询

        独立开发，免费使用，简洁无广告。

        再也不用每天睡前研究明天去哪上课了！

        👇 点击下载安装（Android）
        $link
    """.trimIndent()

    fun downloadUrl(code: String): String? =
        code.takeIf { it.matches(Regex("[A-Za-z0-9_-]{4,32}")) }?.let { "https://www.pgyer.com/$it" }

    fun qrPixels(url: String, size: Int): IntArray {
        val matrix = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, size, size)
        return IntArray(size * size) { if (matrix[it % size, it / size]) 0xff000000.toInt() else -1 }
    }

    val history = """
        ${BuildConfig.VERSION_NAME}  ·  开源与分享
        「关于」新增 GitHub 仓库入口。分享时附上功能介绍，扫码或打开链接即可访问公开下载页。

        2.15.2  ·  成绩分布
        绩点分析新增分数段、课程明细与学期筛选。优化页面切换，保留考试提醒。

        2.15.1  ·  学期管理
        手动选择学年、学期和开学日期，周数随课表自动调整。更新前查看变化，支持撤销上次更新。教务服务新增绩点分析，考试提醒可按账号开启。

        2.14.2  ·  成绩明细与缓存
        空教室每个账号最多保留最近 32 次不同查询，24 小时后清理。教务更新保留奥卢和手动课程。
        更新成绩时同步分项和占比，直接在列表展示，支持离线查看。学年可选至 2029-2030。

        2.13.1  ·  应用下载
        支持复制下载链接、扫码安装与手动查看新版。

        2.13.0  ·  隐私与协议
        首次启动可查阅三份协议，设置中可撤回同意。新增意见反馈、版本信息和安装包分享。切换账号时清理网页会话。

        2.12.2  ·  考试周
        仅在有考试的周显示考试提示，支持查看考试时间和冲突课程。

        2.12.0  ·  课表视图
        优化周课表、列表切换和窄屏显示。

        2.11 系列  ·  教务查询
        支持考试安排与空教室查询，自动选择校园网或门户入口。
    """.trimIndent()
}
