package com.njit.timetable.ui.imports

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.njit.timetable.TimetableApplication
import com.njit.timetable.data.local.entity.toEntity
import com.njit.timetable.data.parser.OuluTimetableParser
import com.njit.timetable.data.parser.XlsxReader
import com.njit.timetable.domain.model.Course
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

class ImportViewModel(app: TimetableApplication) : ViewModel() {

    /** 一个年级 sheet 的解析结果 */
    data class SheetResult(
        val sheetName: String,
        val courses: List<Course>,
        val selfStudyPeriods: Int
    ) {
        val courseCount: Int get() = courses.size
    }

    sealed interface UiState {
        data object Idle : UiState
        data object Loading : UiState
        data class Ready(val sheets: List<SheetResult>) : UiState
        data class Imported(val sheetName: String, val count: Int) : UiState
        data class Error(val message: String) : UiState
    }

    private val _uiState = MutableStateFlow<UiState>(UiState.Idle)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private var selected:com.njit.timetable.data.local.Semester?=null
    private val appRef = app
    private val _preview=MutableStateFlow<com.njit.timetable.data.local.SchedulePreview?>(null)
    val preview=_preview.asStateFlow()
    fun cancelPreview() { _preview.value=null }
    fun commit() {
        val plan=_preview.value ?: return
        if(_uiState.value==UiState.Loading) return
        _uiState.value=UiState.Loading
        viewModelScope.launch {
            try {
                appRef.accounts.commit(plan)
                _uiState.value=UiState.Imported(plan.semester.label,plan.rows.size)
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { _uiState.value=UiState.Error("学期已切换或导入失败，原课表保持不变") }
            finally { _preview.value=null }
        }
    }

    /** 读取并解析用户选择的课表文件 */
    fun loadFile(context: Context, uri: Uri) {
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            try {
                val term=requireNotNull(appRef.semesters.current()) { "请先确认学期" }
                selected=term
                val userId=term.userId
                val sheets=withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { XlsxReader.read(it) } ?: error("无法读取文件")
                }
                val results = sheets.mapNotNull { sheet ->
                    if (!isOuluSheet(sheet.name)) return@mapNotNull null
                    val parsed = withContext(Dispatchers.Default) { OuluTimetableParser.parse(sheet, userId) }
                    SheetResult(sheet.name, parsed.courses, parsed.selfStudyPeriods)
                }
                if (results.isEmpty()) {
                    _uiState.value = UiState.Error("未识别到奥卢课表年级页（4th/3rd/2nd/1st year）")
                } else {
                    _uiState.value = UiState.Ready(results)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = UiState.Error("解析失败：${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun importSheet(result: SheetResult) {
        val term=selected ?: return
        val ready=_uiState.value as? UiState.Ready ?: return
        _uiState.value=UiState.Loading
        viewModelScope.launch {
            try {
                _preview.value=withContext(Dispatchers.Default) {
                    appRef.schedules.preview(term,com.njit.timetable.domain.model.CourseSource.OULU_IMPORT,result.courses)
                }
                _uiState.value=ready
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { _uiState.value=UiState.Error("学期已切换，请重新选择文件") }
        }
    }

    fun reset() {
        _preview.value=null
        _uiState.value=UiState.Idle
    }

    private fun isOuluSheet(name: String): Boolean {
        val lower = name.lowercase()
        return lower.contains("year") || lower.contains("1st") || lower.contains("2nd") ||
            lower.contains("3rd") || lower.contains("4th")
    }
}
