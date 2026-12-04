package com.teacher.gradebook

import com.teacher.gradebook.data.Classroom
import com.teacher.gradebook.data.Exam
import com.teacher.gradebook.data.Exams
import com.teacher.gradebook.data.Gradebook
import com.teacher.gradebook.data.GradebookStore
import com.teacher.gradebook.data.MarkInput
import com.teacher.gradebook.data.Student
import com.teacher.gradebook.data.formatMark
import com.teacher.gradebook.data.parseMark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ModelTest {
    private val exams = Exams.defaults()
    private fun scores(vararg m: Double?) = exams.zip(m.toList()).mapNotNull { (e, v) -> v?.let { e.id to it } }.toMap()

    @Test fun threeTestsPerSemesterToStart() {
        assertEquals(listOf("Semester 1 · Test 1", "Semester 1 · Test 2", "Semester 1 · Test 3",
            "Semester 2 · Test 1", "Semester 2 · Test 2", "Semester 2 · Test 3"), exams.map { it.label })
    }

    @Test fun parsesMarks() {
        assertEquals(MarkInput.Valid(15.5), parseMark("15,5"))
        assertEquals(MarkInput.Valid(20.0), parseMark(" 20 "))
        assertEquals(MarkInput.Blank, parseMark(""))
        assertEquals(MarkInput.Invalid, parseMark("21"))
        assertEquals(MarkInput.Invalid, parseMark("-1"))
        assertEquals(MarkInput.Invalid, parseMark("abc"))
        assertEquals("12.5", formatMark(12.5))
        assertEquals("14", formatMark(14.0))
        assertEquals("13.33", formatMark(40.0 / 3))
    }

    @Test fun averages() {
        val s = Student(name = "Sara", scores = scores(12.0, 14.0, null, 16.0, null, null))
        assertEquals(13.0, s.semesterAverage(exams, 1)!!, 1e-9)
        assertEquals(16.0, s.semesterAverage(exams, 2)!!, 1e-9)
        assertEquals(14.5, s.yearAverage(exams)!!, 1e-9)
        assertNull(Student(name = "New").yearAverage(exams))
        // A fourth test counts in its semester.
        val more = exams + Exam("extra", 1, "Test 4")
        assertEquals(14.0, s.copy(scores = s.scores + ("extra" to 16.0)).semesterAverage(more, 1)!!, 1e-9)
    }

    @Test fun savesAndLoads() {
        val dir = Files.createTempDirectory("gb").toFile()
        val store = GradebookStore(File(dir, "g.json"))
        assertEquals(4, store.load().classes.size)
        val book = Gradebook(
            listOf(Classroom(name = "2BAC SH 1", students = listOf(Student(name = "Amine", scores = scores(10.5, null, null, null, null, 18.0))))),
            exams + Exam("x", 2, "Test 4"),
        )
        store.save(book)
        assertEquals(book, store.load())
    }

    /** Files saved by the first version had six fixed slots. */
    @Test fun readsFirstVersionFiles() {
        val dir = Files.createTempDirectory("gb").toFile()
        File(dir, "g.json").writeText("""{"classes":[{"id":"c","name":"2BAC SH 1","colorIndex":0,"students":[
            {"id":"a","name":"Amine","marks":[15.5,null,12.0,null,null,18.0]}]}]}""")
        val book = GradebookStore(File(dir, "g.json")).load()
        assertEquals(6, book.exams.size)
        val amine = book.classes[0].students[0]
        assertEquals(mapOf("s1t1" to 15.5, "s1t3" to 12.0, "s2t3" to 18.0), amine.scores)
        assertEquals(13.75, amine.semesterAverage(book.exams, 1)!!, 1e-9)
        assertTrue(amine.marks.isEmpty())
    }
}
