package com.teacher.gradebook

import com.teacher.gradebook.data.Classroom
import com.teacher.gradebook.data.Exams
import com.teacher.gradebook.data.Gradebook
import com.teacher.gradebook.data.GradebookStore
import com.teacher.gradebook.data.MarkInput
import com.teacher.gradebook.data.Student
import com.teacher.gradebook.data.formatMark
import com.teacher.gradebook.data.parseMark
import com.teacher.gradebook.data.toCsv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ModelTest {
    @Test fun examsAreThreePerSemester() {
        assertEquals("Semester 1 · Test 1", Exams.label(0))
        assertEquals("Semester 2 · Test 3", Exams.label(5))
        assertEquals(listOf(3, 4, 5), Exams.ofSemester(2).toList())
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
        val s = Student(name = "Sara", marks = listOf(12.0, 14.0, null, 16.0, null, null))
        assertEquals(13.0, s.semesterAverage(1)!!, 1e-9)
        assertEquals(16.0, s.semesterAverage(2)!!, 1e-9)
        assertEquals(14.5, s.yearAverage()!!, 1e-9)
        assertNull(Student(name = "New").yearAverage())
    }

    @Test fun savesAndLoads() {
        val dir = Files.createTempDirectory("gb").toFile()
        val store = GradebookStore(File(dir, "g.json"))
        assertEquals(4, store.load().classes.size)
        val book = Gradebook(listOf(Classroom(name = "2BAC SH 1", students = listOf(Student(name = "Amine", marks = listOf(10.5, null, null, null, null, 18.0))))))
        store.save(book)
        assertEquals(book, store.load())
    }

    @Test fun csv() {
        val c = Classroom(name = "A", students = listOf(Student(name = "Doe, Jane", marks = listOf(10.0, 12.0, 14.0, null, null, null))))
        val lines = c.toCsv().lines()
        assertEquals("Student,S1 T1,S1 T2,S1 T3,S1 average,S2 T1,S2 T2,S2 T3,S2 average,Year average", lines[0])
        assertEquals("\"Doe, Jane\",10,12,14,12,,,,,12", lines[1])
    }
}
