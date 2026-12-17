package com.njit.timetable.data.remote

import java.net.URLEncoder

/**
 * 全局配置。
 *
 * 教务系统接入结论（2026-09-27 实测，2026-10-03 复核校外链路）：
 *  - 正方新系统 V9（jwglxt），校外走 ensdp webvpn。
 *  - 未登录（GUEST）会话不能直接访问 /http/<hash>（网关返回 404），必须走网关认可
 *    的入口 302 链来建立后端连接。
 *  - 正确登录入口 [LOGIN_ENTRY_URL]：信息门户的 CAS client 端点
 *    （webvpn 包装的 .../new/login），其 service 参数必须给「真实内网门户地址」
 *    [REAL_PORTAL_INDEX_URL]。该入口服务端 302 到 webvpn 包装的移动端 CAS 表单，
 *    全程在 ensdp 域（手机校外可达，不白屏）；登录成功后 CAS 经门户 /login 验票，
 *    302 回真实门户首页（已登录）。
 *  - 注意：service 若误填「webvpn 地址」，回跳路径会被拼成 /new/index.html/login
 *    这种不存在的路径，后端 404（即此前版本的故障）。
 */
object Config {
    /** 信息门户真实内网首页地址（作为 CAS service / 登录成功回跳目标） */
    const val REAL_PORTAL_INDEX_URL = "http://ehall.njit.edu.cn/new/index.html"

    /**
     * 门户自己的登录端点（含内层 service）。
     * CAS 的 service 必须指向它：门户 /login 负责消费 ticket 并种下门户会话；
     * 若 service 直接给 /new/index.html，ticket 不被消费，会出现「登录成功→又回登录页」
     * 或回跳路径被拼坏导致 404。
     */
    const val REAL_PORTAL_LOGIN_URL =
        "http://ehall.njit.edu.cn/login?service=http://ehall.njit.edu.cn/new/index.html"

    /** 信息门户（ehall）首页的 webvpn 地址（已登录落地页 / 应用列表回跳用） */
    const val PORTAL_INDEX_URL =
        "https://ensdp.njit.edu.cn/http/webvpn0ce64a2014465dfe87dac723232b20edd0da6675d44948234864a5c4ff77b278/new/index.html"

    /**
     * 登录入口：webvpn 包装的门户 CAS client 登录端点。
     * service 为「真实内网门户首页」并做 URL 编码；该地址服务端直接 302 到 webvpn
     * 包装的移动端 CAS 登录表单，无前端渲染、全程 ensdp 域。
     */
    /**
     * 登录入口：**直接用门户首页的 webvpn 地址**（实测最稳）。
     * 未登录时网关会自己 302 到它认可的 CAS 移动端表单（service 为 EnLink 回调），
     * 登录成功后回跳并落在「已登录的门户首页」，再由此进入教务系统。
     * 之前那版把入口写成 `.../new/login?service=...`，网关会再套一层 service，
     * 回跳路径被拼坏 → 后端 404（即用户看到的现象）。
     */
    val LOGIN_ENTRY_URL: String = PORTAL_INDEX_URL

    /** 信息门户（ehall）首页地址（应用列表中转页回跳用） */
    const val INFO_PORTAL_URL = PORTAL_INDEX_URL

    /** 请求超时（秒） */
    const val CONNECT_TIMEOUT_SEC = 15L
    const val READ_TIMEOUT_SEC = 30L

    /** 缓存有效期：24小时 */
    const val CACHE_TTL_MS = 24L * 60 * 60 * 1000

    /** 单用户课表颜色盘 */
    val COURSE_COLORS = listOf(
        0xFF1E88E5, 0xFF43A047, 0xFFF4511E, 0xFF8E24AA,
        0xFF00ACC1, 0xFF6D4C41, 0xFFD81B60, 0xFF3949AB,
        0xFF7CB342, 0xFFF9A825
    )
}
