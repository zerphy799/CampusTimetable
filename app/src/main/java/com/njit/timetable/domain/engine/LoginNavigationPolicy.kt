package com.njit.timetable.domain.engine

import java.net.URI

/** 一次性认证回调或登录POST不能直接reload，必须重新从认证入口取得票据。 */
object LoginNavigationPolicy {
    fun requiresFreshLogin(url: String, method: String = "GET"): Boolean {
        if (!method.equals("GET", true)) return true
        val uri = runCatching { URI(url) }.getOrNull() ?: return true
        val path = uri.path.orEmpty().lowercase()
        val keys = uri.rawQuery.orEmpty().split('&').map { it.substringBefore('=').lowercase() }
        return keys.any { it in setOf("ticket", "code", "samlresponse") } ||
            path.contains("/authserver/") || path.contains("/enlink/sso/") ||
            listOf("ticketlogin", "jziotlogin", "login_slogin").any { path.contains(it) }
    }
}
