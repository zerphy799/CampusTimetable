package com.njit.timetable.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import java.time.LocalDate

private val Context.settingsStore by preferencesDataStore(name = "app_settings")

/** 全局设置（DataStore，与用户无关的偏好） */
class SettingsStore(private val context: Context) {

    private object Keys {
        val CONSENT = stringPreferencesKey("policy_revision")

        val SEMESTER_START = stringPreferencesKey("semester_start_date") // yyyy-MM-dd
        val DARK_MODE = stringPreferencesKey("dark_mode") // SYSTEM / ON / OFF
        val SHOW_SELF_STUDY = booleanPreferencesKey("show_self_study")
        val SHOW_IMPORTED = booleanPreferencesKey("show_imported")
        val SHOW_MANUAL = booleanPreferencesKey("show_manual")
        val CURRENT_USER_ID = longPreferencesKey("current_user_id")
        val JWGLXT_BASE = stringPreferencesKey("jwglxt_base_url")
        val USER_NAME = stringPreferencesKey("login_user_name")
        val USER_NO = stringPreferencesKey("login_user_no")
        val DIAGNOSTICS = booleanPreferencesKey("diagnostics")
    }

    suspend fun clearObsoleteOptions() {
        if (context.settingsStore.data.first().asMap().keys.none { it.name.startsWith("widget_") }) return
        context.settingsStore.edit { prefs ->
            prefs.asMap().keys.map { it.name }.filter { it.startsWith("widget_") }
                .forEach { prefs.remove(booleanPreferencesKey(it)) }
        }
    }

    val acceptedRevision = context.settingsStore.data.map { it[Keys.CONSENT].orEmpty() }

    suspend fun accept(revision: String) {
        context.settingsStore.edit {
            it[Keys.CONSENT] = revision
        }
    }

    suspend fun withdraw() {
        context.settingsStore.edit {
            it.remove(Keys.CONSENT)
            it.asMap().keys.map { key -> key.name }.filter { key -> key.startsWith("exams_") }
                .forEach { key -> it.remove(booleanPreferencesKey(key)) }
            it.remove(Keys.JWGLXT_BASE)
        }
    }


    val semesterStart: Flow<String?> = context.settingsStore.data.map { it[Keys.SEMESTER_START] }
    private fun option(uid:Long, name:String)=booleanPreferencesKey("${name}_$uid")
    fun reminders(uid:Long)=context.settingsStore.data.map { it[option(uid,"exams")] ?: false }
    suspend fun reminders(uid:Long, enabled:Boolean) {
        context.settingsStore.edit { it[option(uid,"exams")]=enabled }
    }
    suspend fun clearOptions(uid:Long) {
        context.settingsStore.edit { it.remove(option(uid,"exams")) }
    }
    val darkMode: Flow<String> = context.settingsStore.data.map { it[Keys.DARK_MODE] ?: "SYSTEM" }
    val showSelfStudy: Flow<Boolean> = context.settingsStore.data.map { it[Keys.SHOW_SELF_STUDY] ?: false }
    val showImported: Flow<Boolean> = context.settingsStore.data.map { it[Keys.SHOW_IMPORTED] ?: true }
    val showManual: Flow<Boolean> = context.settingsStore.data.map { it[Keys.SHOW_MANUAL] ?: true }
    val currentUserId: Flow<Long> = context.settingsStore.data.map { (it[Keys.CURRENT_USER_ID] ?: 0L).coerceAtLeast(0) }
    val jwglxtBase: Flow<String?> = context.settingsStore.data.map { it[Keys.JWGLXT_BASE] }
    /** 当前登录用户的真实姓名 / 学号（来自教务返回的 xsxx.XM / xsxx.XH） */
    val userName: Flow<String?> = context.settingsStore.data.map { it[Keys.USER_NAME] }
    val userNo: Flow<String?> = context.settingsStore.data.map { it[Keys.USER_NO] }
    val diagnostics: Flow<Boolean> = context.settingsStore.data.map { it[Keys.DIAGNOSTICS] ?: false }

    suspend fun setDarkMode(mode: String) {
        context.settingsStore.edit { it[Keys.DARK_MODE] = mode }
    }

    suspend fun setShowSelfStudy(show: Boolean) {
        context.settingsStore.edit { it[Keys.SHOW_SELF_STUDY] = show }
    }

    suspend fun setShowImported(show: Boolean) {
        context.settingsStore.edit { it[Keys.SHOW_IMPORTED] = show }
    }

    suspend fun setShowManual(show: Boolean) {
        context.settingsStore.edit { it[Keys.SHOW_MANUAL] = show }
    }

    suspend fun setCurrentUser(id: Long, base: String? = null) {
        context.settingsStore.edit {
            it[Keys.CURRENT_USER_ID] = id
            it.remove(Keys.USER_NAME)
            it.remove(Keys.USER_NO)
            if (base == null) it.remove(Keys.JWGLXT_BASE) else it[Keys.JWGLXT_BASE] = base
        }
    }

    suspend fun setDiagnostics(enabled: Boolean) { context.settingsStore.edit { it[Keys.DIAGNOSTICS] = enabled } }



    suspend fun setLoginUser(name: String, no: String) {
        context.settingsStore.edit {
            if (name.isNotBlank()) it[Keys.USER_NAME] = name
            if (no.isNotBlank()) it[Keys.USER_NO] = no
        }
    }
}
