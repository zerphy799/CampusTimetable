package com.njit.timetable.data.parser

import com.njit.timetable.domain.engine.visibleCourses
import com.njit.timetable.domain.model.CourseSource
import com.njit.timetable.domain.model.CourseType
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OuluRegressionTest {
    @Test fun locationPreservesActualRoomsAndOnlineVenues() {
        val sheet = XlsxReader.SheetData("2nd year", listOf(
            listOf("Week 1"), listOf("8:00-8:45", "Algorithms\nLecture\nClassroom 经管C205", "Physics\nLecture\nLibrary图书馆A405", "Math\nLecture\nZoom", "English\nLecture")
        ), emptyList())
        val courses = OuluTimetableParser.parse(sheet, 1).courses.associateBy { it.name }
        assertEquals("Classroom 经管C205", courses.getValue("Algorithms").location)
        assertEquals("Library图书馆A405", courses.getValue("Physics").location)
        assertEquals("Zoom", courses.getValue("Math").location)
        assertEquals("", courses.getValue("English").location)
    }
    @Test fun exampleWorkbooksMatchEveryScheduledCellInAllGrades() {
        val expected = JSONObject(resource("expected.json").bufferedReader().readText())
        for (file in expected.keys()) {
            val sheets = XlsxReader.read(resource(file))
            val expectedSheets = expected.getJSONObject(file)
            for (name in expectedSheets.keys()) {
                val parsed = OuluTimetableParser.parse(sheets.single { it.name == name }, 42).courses
                assertTrue(parsed.all { it.userId == 42L && it.source == CourseSource.OULU_IMPORT })
                val cells = parsed.flatMap { course -> course.weeks.flatMap { week ->
                    (course.startPeriod..course.endPeriod).map { period ->
                        "$week|${course.dayOfWeek}|$period|${course.name}|${course.type}"
                    }
                } }.toSet()
                val oracle = expectedSheets.getJSONObject(name)
                val actualHash = MessageDigest.getInstance("SHA-256")
                    .digest(cells.sorted().joinToString("\n").toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it.toInt() and 255) }
                assertEquals("$file $name cell coverage", oracle.getString("sha256"), actualHash)
                assertEquals(oracle.getInt("selfStudy"), cells.count { it.endsWith("|SELF_STUDY") })
                assertEquals(oracle.getInt("normal"), cells.count { !it.endsWith("|SELF_STUDY") })
                val hidden = visibleCourses(parsed, false, true, true)
                assertFalse(hidden.any { it.type == CourseType.SELF_STUDY })
                assertEquals(parsed, visibleCourses(parsed, true, true, true))
                assertTrue(visibleCourses(parsed, true, false, true).isEmpty())
            }
        }
    }

    @Test fun horizontallyAndVerticallyMergedCoursesFillEveryDayAndPeriod() {
        val sheet = XlsxReader.SheetData("2nd year", listOf(
            listOf("Week 1"), listOf("08:00-08:45", "Algorithms\nLecture"), listOf("8:55-9:40")
        ), listOf("B2:F3"))
        val courses = OuluTimetableParser.parse(sheet, 1).courses
        assertEquals(5, courses.size)
        assertTrue(courses.all { it.startPeriod == 1 && it.endPeriod == 2 && it.weeks == setOf(1) })
    }

    @Test fun adjacentCellsRichTextAndAbsoluteWorksheetPathsAreRead() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            fun entry(path: String, value: String) { zip.putNextEntry(ZipEntry(path)); zip.write(value.toByteArray()); zip.closeEntry() }
            entry("xl/workbook.xml", """<workbook xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="2nd year" r:id="rId1"/></sheets></workbook>""")
            entry("xl/_rels/workbook.xml.rels", """<Relationships><Relationship Id="rId1" Target="/xl/worksheets/sheet1.xml"/></Relationships>""")
            entry("xl/worksheets/sheet1.xml", """<worksheet><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>Week 1</t></is></c><c r="B1" t="inlineStr"><is><r><t>Hello </t></r><r><t>World</t></r></is></c><c r="C1"><v>42</v></c></row></sheetData><mergeCells><mergeCell ref="B1:C1"/></mergeCells></worksheet>""")
        }
        val sheet = XlsxReader.read(bytes.toByteArray().inputStream()).single()
        assertEquals(listOf("Week 1", "Hello World", "42"), sheet.rows.single())
        assertEquals(listOf("B1:C1"), sheet.mergedRanges)
    }

    private fun resource(name: String) = requireNotNull(javaClass.getResourceAsStream("/oulu/$name"))
}
