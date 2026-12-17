package com.njit.timetable.ui.login

import org.json.JSONObject
import com.njit.timetable.data.remote.ZhengFangParser

internal data class LoginPayload(val student: String, val name: String, val menu: String,
    val parsed: ZhengFangParser.ParseResult?) {
    companion object {
        fun read(raw:String, sync:Boolean):LoginPayload {
            val root=JSONObject(raw)
            val person=requireNotNull(root.optJSONObject("xsxx")) { "缺少身份信息" }
            fun field(key:String)=listOf(key,key.lowercase()).firstNotNullOfOrNull {
                person.optString(it).trim().takeIf { value -> value.isNotEmpty() && value!="null" }
            }.orEmpty()
            val no=field("XH")
            require(no.isNotEmpty()) { "未返回学号" }
            val parsed=if(sync && root.optJSONArray("kbList")!=null) ZhengFangParser.parseJsonResult(raw,0) else null
            return LoginPayload(no,field("XM"),JSONObject().put("menu",root.optJSONArray("_menu")).toString(),parsed)
        }
    }
}

internal enum class LoginStep { START, WEB, FETCH, CHECK, PREVIEW, SAVE, DONE, CANCELLED }
internal class LoginFlow {
    var step=LoginStep.START
        private set
    fun move(next:LoginStep): Boolean {
        val legal=when(next) {
            LoginStep.START,LoginStep.CANCELLED -> true
            LoginStep.WEB -> step in listOf(LoginStep.START,LoginStep.FETCH,LoginStep.CHECK)
            LoginStep.FETCH -> step==LoginStep.WEB || step==LoginStep.FETCH
            LoginStep.CHECK -> step==LoginStep.FETCH
            LoginStep.PREVIEW -> step==LoginStep.CHECK || step==LoginStep.SAVE
            LoginStep.SAVE -> step==LoginStep.PREVIEW
            LoginStep.DONE -> step==LoginStep.CHECK || step==LoginStep.SAVE
        }
        if(legal) step=next
        return legal
    }
}
