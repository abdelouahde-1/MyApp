package com.teacher.gradebook

import com.teacher.gradebook.data.Classroom
import com.teacher.gradebook.data.Exam
import com.teacher.gradebook.data.Exams
import com.teacher.gradebook.data.Export
import com.teacher.gradebook.data.Student
import com.teacher.gradebook.data.Xlsx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream

class ExportTest {
    private val exams = Exams.defaults() + Exam("p1", 1, "Project")
    private val cls = Classroom(
        name = "2BAC SH 1",
        students = listOf(
            Student(name = "العلوي أمين", scores = mapOf("s1t1" to 15.5, "s1t2" to 14.0, "s1t3" to 16.0, "p1" to 18.0, "s2t1" to 17.0)),
            Student(name = "بناني هبة", scores = mapOf("s1t1" to 8.0, "s1t2" to 9.5)),
            Student(name = "Tazi \"Sara\" & <Co>", scores = emptyMap()),
        ),
    )

    private fun entries(bytes: ByteArray): Map<String, String> {
        val out = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) { val e = z.nextEntry ?: break; out[e.name] = z.readBytes().toString(Charsets.UTF_8) }
        }
        return out
    }

    @Test fun allTestsWorkbook() {
        val bytes = Export.allTests(cls, exams)
        File("build/export-all.xlsx").writeBytes(bytes)
        val files = entries(bytes)
        // Summary + one sheet per test.
        assertEquals(1 + exams.size, files.keys.count { it.startsWith("xl/worksheets/sheet") })
        val wb = files.getValue("xl/workbook.xml")
        assertTrue(wb, wb.contains("name=\"All tests\"") && wb.contains("name=\"S1 Project\"") && wb.contains("name=\"S2 Test 3\""))
        val summary = files.getValue("xl/worksheets/sheet1.xml")
        assertTrue(summary.contains("rightToLeft=\"1\""))
        assertTrue(summary.contains("العلوي أمين"))
        assertTrue(summary.contains("Tazi &quot;Sara&quot; &amp; &lt;Co&gt;"))
        // Header: S1 tests (4), S1 average, S2 tests (3), S2 average, year average → columns C..K.
        assertTrue(summary.contains("Semester 1\naverage") && summary.contains("Year\naverage"))
        // Amine: S1 average of C4:F4 = (15.5+14+16+18)/4 = 15.875, cached.
        assertTrue(summary, summary.contains("<f>IFERROR(AVERAGE(C4:F4),&quot;&quot;)</f><v>15.875</v>"))
        // Year average of the two semester averages (G and K): (15.875 + 17) / 2.
        assertTrue(summary, summary.contains("<f>IFERROR(AVERAGE(G4,K4),&quot;&quot;)</f><v>16.4375</v>"))
    }

    @Test fun oneTestWorkbook() {
        val bytes = Export.oneTest(cls, exams[0])
        File("build/export-one.xlsx").writeBytes(bytes)
        val files = entries(bytes)
        assertEquals(1, files.keys.count { it.startsWith("xl/worksheets/sheet") })
        val sheet = files.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheet.contains("Semester 1 · Test 1"))
        assertTrue(sheet, sheet.contains("<f>COUNTIF(C4:C6,&quot;&gt;=10&quot;)&amp;&quot;/&quot;&amp;COUNT(C4:C6)</f><v>1/2</v>"))
        assertEquals("2BAC SH 1 - Semester 1 Test 1.xlsx", Export.fileName(cls, exams[0]))
        assertEquals("2BAC SH 1 - All tests.xlsx", Export.fileName(cls, null))
    }

    @Test fun helpers() {
        assertEquals(listOf("A", "Z", "AA", "AZ", "BA"), listOf(0, 25, 26, 51, 52).map { Xlsx.col(it) })
        assertEquals("S1 Test 1 2", Xlsx.sheetName("S1 Test 1", setOf("s1 test 1")))
        assertEquals("a-b-c", Xlsx.sheetName("a/b:c", emptySet()))
    }
}
