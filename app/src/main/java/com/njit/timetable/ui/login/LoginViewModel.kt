package com.njit.timetable.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.njit.timetable.TimetableApplication
import com.njit.timetable.data.remote.ZhengFangParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class LoginUiState(val progress: Int = 0, val fetching: Boolean = false, val status: String = "", val canRetry: Boolean = false, val consoleError: String? = null, val fetchId: Long = 0, val preview: com.njit.timetable.data.local.SchedulePreview? = null,
    val committing:Boolean=false, val saveError:String?=null, val finishMessage:String?=null, val authenticationFailed: Boolean = false)

class LoginViewModel(private val app: TimetableApplication,private val sync:Boolean) : ViewModel() {
    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState = _uiState.asStateFlow()
    private var generation: Long? = null
    private var pendingBase: String? = null
    private var saving: Job? = null

    private val flow=LoginFlow()
    private var target:com.njit.timetable.data.local.Semester?=null

    fun script(token:String):String {
        val term=target?.term ?: return "void(0)"
        return buildAutoFetchJs(token,term,sync)
    }

    suspend fun prepareLogin() {
        flow.move(LoginStep.START)
        target=requireNotNull(app.semesters.current())

        _uiState.value = LoginUiState()
        pendingBase = null
        generation = app.accounts.beginLogin()
        flow.move(LoginStep.WEB)
        setStatus("请输入要添加或更新的教务账号；每个账号的数据独立保存")
    }
    fun cancelLogin() {
        flow.move(LoginStep.CANCELLED)
        saving?.cancel()
        if (generation == app.sessionGate.generation) app.sessionGate.invalidate()
        generation = null
    }
    fun onProgress(p: Int) = _uiState.update { it.copy(progress = p) }
    fun onPageLoaded(url: String) {
        if (_uiState.value.fetching || _uiState.value.authenticationFailed) return
        if (url.contains("authserver")) setStatus("请输入学号、密码和验证码登录")
    }
    fun onPageError(msg: String) = _uiState.update { it.copy(fetching = false, status = "页面加载失败：$msg", canRetry = true) }
    fun onAuthenticationError() = _uiState.update { it.copy(fetching = false, authenticationFailed = true,
        canRetry = true, status = "学校未通过票据验证，请重新认证。原账号和课表已保留。") }
    fun setStatus(s: String) = _uiState.update { it.copy(status = s) }
    fun saveJwglxtBase(url: String) {
        val base = com.njit.timetable.data.remote.AccessMode.academicBase(url) ?: return
        pendingBase = base
    }
    fun onConsoleError(msg: String) = _uiState.update { it.copy(consoleError = msg.take(150)) }
    fun onRetry() {
        if (!flow.move(LoginStep.FETCH)) return
        _uiState.update { it.copy(fetching=true,status=if(sync) "正在读取${target?.label}课表…" else "正在验证教务账号…",
            canRetry=false,consoleError=null,fetchId=it.fetchId+1) }
    }
    fun onTimeout() {
        if(flow.step==LoginStep.FETCH) {
            flow.move(LoginStep.WEB)
            _uiState.update { it.copy(fetching=false,status="验证超时，原课表保持不变",canRetry=true) }
        }
    }

    fun onTimetableRaw(raw: String, onSaved: () -> Unit) {
        val expected=generation ?: return
        val selected=target ?: return
        if(saving?.isActive==true || !flow.move(LoginStep.CHECK)) return
        if(raw.isBlank() || raw.startsWith("NOJSON")) {
            flow.move(LoginStep.WEB)
            _uiState.update { it.copy(fetching=false,status="未收到教务身份信息，原课表保持不变，可重试",canRetry=true) }
            return
        }
        _uiState.update { it.copy(fetching=false,status="正在核对账号和学期…",canRetry=false) }
        saving=viewModelScope.launch {
            try {
                val payload=withContext(Dispatchers.Default) { LoginPayload.read(raw,sync) }
                val base=requireNotNull(pendingBase)
                val uid=app.accounts.authenticate(payload.student,payload.name,expected,base,payload.menu,
                    if(sync || selected.userId==0L) selected else null)
                generation=null
                if(!sync) {
                    flow.move(LoginStep.DONE)
                    onSaved()
                    return@launch
                }
                val term=app.semesters.current()
                val result=payload.parsed
                if(term==null || term.userId!=uid || term.term!=selected.term || result==null || result.courses.isEmpty()) {
                    flow.move(LoginStep.DONE)
                    val reason=when {
                        term?.term!=selected.term -> "请先确认登录账号的当前学期，再从课表更新。"
                        result==null -> "教务返回的课表格式有变，原课表已保留。"
                        result.issues.isNotEmpty() -> "没有可识别的课程，原课表已保留。\n"+result.issues.take(3).joinToString("\n"){it.message}
                        else -> "教务没有返回本学期课程，原课表已保留。"
                    }
                    _uiState.update { it.copy(finishMessage=reason) }
                    return@launch
                }
                val plan=withContext(Dispatchers.Default) {
                    app.schedules.preview(term,com.njit.timetable.domain.model.CourseSource.ZHENG_FANG,
                        result.courses.map { it.copy(userId=uid) }, result.issues,result.compatible)
                }
                flow.move(LoginStep.PREVIEW)
                _uiState.update { it.copy(preview=plan,status="请确认更新内容") }
            } catch (e: CancellationException) { throw e }
            catch(e:Exception) {
                flow.move(LoginStep.WEB)
                _uiState.update { it.copy(status=if(e.message?.contains("登录账号与当前课表") == true) e.message.orEmpty()
                    else "无法确认账号或课表，原数据已保留。请重新登录。",canRetry=true,authenticationFailed=true) }
            }
        }
    }

    fun commit(done:()->Unit) {
        val plan=uiState.value.preview ?: return
        if(!flow.move(LoginStep.SAVE)) return
        _uiState.update { it.copy(committing=true) }
        viewModelScope.launch {
            try {
                app.accounts.commit(plan)
                flow.move(LoginStep.DONE)
                done()
            } catch (e:CancellationException) { throw e }
            catch(_:Exception) {
                flow.move(LoginStep.PREVIEW)
                _uiState.update { it.copy(committing=false,saveError="更新未完成，已保留原课表。请返回重试。") }
            }
        }
    }
}
