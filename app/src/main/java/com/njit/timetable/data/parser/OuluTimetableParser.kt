package com.njit.timetable.data.parser

import com.njit.timetable.domain.model.Course
import com.njit.timetable.domain.model.CourseSource
import com.njit.timetable.domain.model.CourseType

/**
 * 奥卢课表 Excel 专用解析器。
 *
 * 奥卢模板结构（已实测 26-27-1 软工外方课表）：
 *  - 每个年级一个 sheet（如 "2nd year （SE, class 2025）"）
 *  - 每 16 行一个「周块」：周标题行(A列 "Week 1  31.08.2026-...") + 表头行(B~F=Mon..Fri) + 11个节次行(含 LUNCH/SUPPER BREAK 两行)
 *  - 时间行 A 列如 "8:00-8:45"、"8:55—9:40"，LUNCH/SUPPER BREAK 跳过
 *  - B~F 列为课程单元格（大量合并单元格跨行=同一课程跨节次），G 列后是统计区忽略
 *  - 自习课标记：Independent work / Independent Study / Independen Work(含拼写错误)
 *  - 地点关键词：经管 / 图书馆 / Zoom / Computer classroom
 */
object OuluTimetableParser {

    /** 时间前缀 -> 节次 */
    private val TIME_TO_PERIOD = listOf(
        "8:00" to 1, "8:55" to 2, "10:10" to 3, "11:05" to 4,
        "13:40" to 5, "14:35" to 6, "15:40" to 7, "16:35" to 8,
        "18:30" to 9, "19:25" to 10, "20:20" to 11
    )

    /** 表头列(0-based) -> 星期(1=周一) */
    private val HEADER_COL_TO_DAY = mapOf(
        1 to 1, // B = Monday
        2 to 2, // C = Tuesday
        3 to 3, // D = Wednesday
        4 to 4, // E = Thursday
        5 to 5  // F = Friday
    )

    private val WEEK_HEADER = Regex("^Week\\s+(\\d+)", RegexOption.IGNORE_CASE)
    private val TIME_HEADER = Regex("^(\\d{1,2}:\\d{2})")

    private val SELF_STUDY_KEYWORDS = listOf(
        "independent work", "independent study", "independen work", "self study", "self-study"
    )

    /** 非奥卢负责课程（holidays / 中方课）→ 不导入，中方课由正方教务抓取 */
    private val SKIP_KEYWORDS = listOf(
        "holidays", "njit courses", "njit english courses", "university physical education"
    )

    data class ParseResult(
        val courses: List<Course>,
        val selfStudyPeriods: Int
    )

    /** 所有课程均入库，自习课是否可见只由课表显示层决定。 */
    fun parse(sheet: XlsxReader.SheetData, userId: Long): ParseResult {
        val grid = expandMerged(sheet.rows, sheet.mergedRanges)

        // (day, start, end, name, teacher, location, type) -> weeks
        val agg = LinkedHashMap<CourseKey, MutableSet<Int>>()
        var selfStudyPeriods = 0
        var currentWeek = 0

        for (rowIndex in grid.indices) {
            val row = grid[rowIndex]
            val timeCell = row.getOrNull(0)?.trim().orEmpty()

            // 周标题行
            val weekMatch = WEEK_HEADER.find(timeCell)
            if (weekMatch != null) {
                currentWeek = weekMatch.groupValues[1].toIntOrNull()?.takeIf { it in 1..30 } ?: 0
                continue
            }

            // 表头行（含 Monday 等）：确认列映射，无需额外处理
            if (timeCell.isBlank() && row.getOrNull(1)?.contains("Monday", ignoreCase = true) == true) {
                continue
            }

            // 节次行：A 列是时间
            val period = TIME_HEADER.find(timeCell)?.groupValues?.get(1)
                ?.let { t -> TIME_TO_PERIOD.firstOrNull { (prefix, _) -> t.trimStart('0') == prefix }?.second }
                ?: continue
            if (currentWeek == 0) continue

            // 扫描周一~周五列（B~F）
            for ((col, day) in HEADER_COL_TO_DAY) {
                val cell = row.getOrNull(col)?.trim().orEmpty()
                if (cell.isBlank()) continue
                val parsed = parseCourseCell(cell) ?: continue
                if (parsed.type == CourseType.SELF_STUDY) selfStudyPeriods++
                val key = CourseKey(parsed.name, parsed.teacher, parsed.location, parsed.type, day, period, period)
                agg.getOrPut(key) { mutableSetOf() }.add(currentWeek)
            }
        }

        // 同一课程同一天跨连续节次（合并单元格展开后仍独立行）→ 合并 start..end
        val merged = mergeConsecutivePeriods(agg)

        val courses = merged.map { (key, weeks) ->
            Course(
                userId = userId,
                name = key.name,
                teacher = key.teacher,
                location = key.location,
                dayOfWeek = key.day,
                startPeriod = key.start,
                endPeriod = key.end,
                weeks = weeks,
                source = CourseSource.OULU_IMPORT,
                type = key.type,
                importBatch = null
            )
        }
        return ParseResult(courses, selfStudyPeriods)
    }

    private data class CourseKey(
        val name: String,
        val teacher: String,
        val location: String,
        val type: CourseType,
        val day: Int,
        val start: Int,
        val end: Int
    )

    private data class ParsedCell(
        val name: String,
        val teacher: String,
        val location: String,
        val type: CourseType
    )

    /** 把合并单元格的值展开到区域内所有格子（值为左上角值） */
    private fun expandMerged(
        rows: List<List<String?>>,
        mergedRanges: List<String>
    ): List<Array<String?>> {
        val grid = rows.map { it.toTypedArray() }.toMutableList()
        var area=0L
        for (range in mergedRanges) {
            val parts = range.split(":")
            if (parts.size != 2) continue
            val startCol = XlsxReader.columnFromRef(parts[0])
            val startRow = XlsxReader.rowFromRef(parts[0]) - 1
            val endCol = XlsxReader.columnFromRef(parts[1])
            val endRow = XlsxReader.rowFromRef(parts[1]) - 1

            require(startRow in 0..endRow && startCol in 0..endCol)
            area+=(endRow-startRow+1L)*(endCol-startCol+1)
            require(area<=524288L) { "合并区域过大" }
            val value = grid.getOrNull(startRow)?.getOrNull(startCol)
            if (value.isNullOrBlank()) continue

            for (r in startRow..endRow) {
                while (grid.size <= r) grid.add(arrayOfNulls(0))
                if (grid[r].size <= endCol) grid[r] = grid[r].copyOf(endCol + 1)
                for (c in startCol..endCol) {
                    grid[r][c] = value
                }
            }
        }
        return grid
    }

    private fun parseCourseCell(cell: String): ParsedCell? {
        val clean = cell.replace("\r\n", "\n")
        val lines = clean.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null

        val rawName = lines.first()
        val joined = lines.joinToString(" ")

        // 跳过假期/中方课程（holidays、NJIT 标记、体育课）
        val joinedLower = joined.lowercase()
        if (SKIP_KEYWORDS.any { joinedLower.contains(it) }) return null

        val type = when {
            // 含 independent（含拼写错误变体）即视为自习
            joinedLower.contains("independent") ||
                SELF_STUDY_KEYWORDS.any { joinedLower.contains(it) } -> CourseType.SELF_STUDY
            joinedLower.contains("lecture") -> CourseType.LECTURE
            joinedLower.contains("exercise") -> CourseType.EXERCISE
            else -> CourseType.OTHER
        }

        return ParsedCell(
            name = rawName.trim().trimEnd(':', '：', ' ', '\t'),
            teacher = extractTeacher(joined),
            location = extractLocation(clean),
            type = type
        )
    }

    private fun extractLocation(text: String): String {
        val lines = text.lines().map { it.trim() }.filter { it.isNotBlank() }
        val locations = lines.filter { Regex("(?i)经管|图书馆|zoom|classroom|\\broom\\b|教室|机房").containsMatchIn(it) }
        return locations.joinToString(" / ")
    }

    private fun extractTeacher(text: String): String {
        // 奥卢模板教师信息在周标题块，不做逐课提取；保留占位
        return ""
    }

    /** 合并同一课程同一天相邻节次 */
    private fun mergeConsecutivePeriods(
        agg: Map<CourseKey, MutableSet<Int>>
    ): Map<CourseKey, Set<Int>> {
        // 按 (name, teacher, location, type, day) 分组，检查 start 是否连续
        val byGroup = agg.entries.groupBy { (key, _) ->
            listOf(key.name, key.teacher, key.location, key.type, key.day)
        }
        val result = LinkedHashMap<CourseKey, MutableSet<Int>>()
        for ((_, entries) in byGroup) {
            val sorted = entries.sortedBy { it.key.start }
            var i = 0
            while (i < sorted.size) {
                var cur = sorted[i].key
                var weeks = sorted[i].value.toMutableSet()
                var j = i + 1
                while (j < sorted.size && sorted[j].key.start == cur.end + 1) {
                    // 仅当周次完全一致才合并（防止错并不同周次的相邻节次）
                    if (sorted[j].value != weeks) break
                    cur = cur.copy(end = sorted[j].key.end)
                    weeks.addAll(sorted[j].value)
                    j++
                }
                result.getOrPut(cur) { mutableSetOf() }.addAll(weeks)
                i = j
            }
        }
        return result
    }
}
