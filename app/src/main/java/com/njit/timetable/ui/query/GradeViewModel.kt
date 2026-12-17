package com.njit.timetable.ui.query

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.njit.timetable.TimetableApplication
import com.njit.timetable.data.remote.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal data class GradeLoad(val term:String="",val busy:Boolean=false,val error:String?=null)

internal class GradeViewModel(private val app:TimetableApplication, private val uid:Long):ViewModel() {
    private val state=MutableStateFlow(GradeLoad())
    val load=state.asStateFlow()

    fun update(base:String,term:AcademicTerm) {
        if(state.value.busy) return
        val original=app.sessionGate.active.value
        state.value=GradeLoad(term.key,true)
        viewModelScope.launch {
            val error=try {
                app.grades.refreshTerm(uid,base,term.year.toString(),term.term.toString())
                null
            } catch(e:CancellationException) { throw e }
            catch(_:SessionExpiredException) {
                if(original!=null && original==app.sessionGate.active.value) app.sessionGate.invalidate()
                "登录已过期，请重新登录。"
            } catch(_:java.io.IOException) { "网络连接失败，已保留本地成绩。" }
            catch(e:QueryUnavailable) { e.message }
            catch(_:Exception) { "无法确认成绩数据，已保留本地记录。" }
            state.value=GradeLoad(term.key,error=error)
        }
    }
}
