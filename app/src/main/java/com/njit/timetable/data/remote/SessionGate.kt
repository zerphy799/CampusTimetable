package com.njit.timetable.data.remote

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** CookieManager 是全局会话。只有本次进程验证过身份的账号才能在线请求。 */
class SessionGate {
    data class Token(val userId: Long, val generation: Long)
    private val _active = MutableStateFlow<Token?>(null)
    val active = _active.asStateFlow()
    @Volatile var generation: Long = 0
        private set
    @Synchronized fun invalidate(): Long {
        generation++
        _active.value = null
        return generation
    }
    @Synchronized fun activate(userId: Long, expected: Long) {
        check(generation == expected) { "登录已取消，请重新登录" }
        _active.value = Token(userId, expected)
    }
    fun requireUser(userId: Long): Token = _active.value?.takeIf { it.userId == userId }
        ?: throw SessionExpiredException("该账号尚未验证在线会话，请重新登录；本地缓存仍可查看")
    fun isCurrent(token: Token): Boolean = _active.value == token && generation == token.generation
}

class SessionExpiredException(message: String) : IllegalStateException(message)
