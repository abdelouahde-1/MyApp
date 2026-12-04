package com.teacher.gradebook

import com.teacher.gradebook.data.Classroom
import com.teacher.gradebook.data.Exam
import com.teacher.gradebook.data.ExamRef
import com.teacher.gradebook.data.Exams
import com.teacher.gradebook.data.Export
import com.teacher.gradebook.data.Import
import com.teacher.gradebook.data.ImportException
import com.teacher.gradebook.data.Student
import com.teacher.gradebook.data.Xlsx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ImportTest {
    private val s1t1 = Exams.defaults()[0]
    private fun resource(name: String) = javaClass.classLoader!!.getResource("import/$name")!!.readBytes()

    /** The CSV ("text file") exported by the first version of the app. */
    @Test fun firstVersionCsv() {
        val csv = """
            Student,S1 T1,S1 T2,S1 T3,S1 average,S2 T1,S2 T2,S2 T3,S2 average,Year average
            Amine Alaoui,15.5,14,,14.75,17,,,17,15.88
            "Doe, Jane",10,12,14,12,,,,,12
            العلوي أمين,8,,,8,,,,,8
        """.trimIndent()
        val r = Import.read(csv.toByteArray(), s1t1)
        assertEquals(listOf("Amine Alaoui", "Doe, Jane", "العلوي أمين"), r.students.map { it.name })
        assertEquals(listOf(ExamRef(1, "Test 1"), ExamRef(1, "Test 2"), ExamRef(1, "Test 3"),
            ExamRef(2, "Test 1"), ExamRef(2, "Test 2"), ExamRef(2, "Test 3")), r.exams)
        assertEquals(mapOf(ExamRef(1, "Test 1") to 15.5, ExamRef(1, "Test 2") to 14.0, ExamRef(2, "Test 1") to 17.0), r.students[0].marks)
        assertEquals(0, r.skipped)
    }

    /** What "All tests" exports comes back the same, without the averages and the class-average row. */
    @Test fun allTestsExportRoundTrip() {
        val exams = Exams.defaults() + Exam("p", 1, "Project")
        val cls = Classroom(name = "2BAC SH 1", students = listOf(
            Student(name = "العلوي أمين", scores = mapOf("s1t1" to 15.5, "p" to 18.0, "s2t3" to 9.75)),
            Student(name = "Sara Tazi", scores = mapOf("s1t2" to 12.0)),
        ))
        val r = Import.read(Export.allTests(cls, exams), s1t1)
        assertEquals(listOf("العلوي أمين", "Sara Tazi"), r.students.map { it.name })
        assertTrue(r.exams.toString(), ExamRef(1, "Project") in r.exams && r.exams.size == 7)
        assertEquals(mapOf(ExamRef(1, "Test 1") to 15.5, ExamRef(1, "Project") to 18.0, ExamRef(2, "Test 3") to 9.75), r.students[0].marks)
        assertEquals(mapOf(ExamRef(1, "Test 2") to 12.0), r.students[1].marks)
    }

    /** A one-test export says in its title which test it is. */
    @Test fun oneTestExportRoundTrip() {
        val cls = Classroom(name = "A", students = listOf(Student(name = "Omar", scores = mapOf("s2t2" to 11.0)), Student(name = "Hiba")))
        val r = Import.read(Export.oneTest(cls, Exams.defaults()[4]), s1t1)
        assertEquals(listOf(ExamRef(2, "Test 2")), r.exams)
        assertEquals(listOf("Omar", "Hiba"), r.students.map { it.name })
        assertEquals(mapOf(ExamRef(2, "Test 2") to 11.0), r.students[0].marks)
    }

    @Test fun frenchSemicolonCsv() {
        val csv = "Liste de la classe\n\nN°;Nom;Prénom;Devoir 1;Devoir 2;Moyenne\n1;ALAOUI;Amine;15,5;abs;15,5\n2;BENNANI;Hiba;8;9,25;8,63\n"
        val r = Import.read(csv.toByteArray(), Exams.defaults()[3]) // chosen exam in semester 2
        assertEquals(listOf("ALAOUI Amine", "BENNANI Hiba"), r.students.map { it.name })
        assertEquals(listOf(ExamRef(2, "Test 1"), ExamRef(2, "Test 2")), r.exams)
        assertEquals(mapOf(ExamRef(2, "Test 1") to 8.0, ExamRef(2, "Test 2") to 9.25), r.students[1].marks)
        assertEquals(1, r.skipped) // "abs"
    }

    @Test fun namesOnly() {
        val r = Import.read("Amine Alaoui\nHiba Bennani\n\nسارة التازي\n".toByteArray(), s1t1)
        assertEquals(listOf("Amine Alaoui", "Hiba Bennani", "سارة التازي"), r.students.map { it.name })
        assertTrue(r.exams.isEmpty())
    }

    /** Massar-style Arabic lists saved by other programs (shared strings, title rows, other sheets). */
    @Test fun excelFilesFromOtherPrograms() {
        for (file in listOf("massar-openpyxl.xlsx", "massar-libreoffice.xlsx")) {
            val r = Import.read(resource(file), s1t1)
            assertEquals(file, listOf("العلوي أمين", "بناني هبة", "الإدريسي يوسف"), r.students.map { it.name })
            assertEquals(file, listOf(ExamRef(1, "Test 1"), ExamRef(1, "Test 2")), r.exams)
            assertEquals(file, mapOf(ExamRef(1, "Test 1") to 15.5, ExamRef(1, "Test 2") to 14.0), r.students[0].marks)
            assertEquals(file, mapOf(ExamRef(1, "Test 2") to 12.25), r.students[2].marks)
            assertEquals(file, 1, r.skipped) // "غ" (absent)
        }
    }

    @Test fun refusesOtherFiles() {
        try { Import.read(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0, 0), s1t1); fail() }
        catch (e: ImportException) { assertTrue(e.message!!.contains(".xls")) }
        try { Import.read("12;14\n15;16\n".toByteArray(), s1t1); fail() }
        catch (e: ImportException) { assertTrue(e.message!!.contains("No student names")) }
        // An .xlsx written by this app's writer, any headings.
        val sheet = Xlsx.Sheet("x").apply { row(Xlsx.Text("النسب"), Xlsx.Text("الإسم"), Xlsx.Text("فرض 2")); row(Xlsx.Text("التازي"), Xlsx.Text("سارة"), Xlsx.Num(13.0)) }
        val r = Import.read(Xlsx.write(listOf(sheet)), s1t1)
        assertEquals("التازي سارة", r.students.single().name)
        assertEquals(mapOf(ExamRef(1, "Test 2") to 13.0), r.students.single().marks)
    }
}
