package com.teacher.gradebook.data

import kotlinx.serialization.Serializable
import java.util.Locale
import java.util.UUID

/** The six exams of the year: three tests in each semester. Indexes 0–5. */
object Exams {
    const val COUNT = 6
    const val PER_SEMESTER = 3
    fun semester(index: Int) = index / PER_SEMESTER + 1
    fun test(index: Int) = index % PER_SEMESTER + 1
    fun label(index: Int) = "Semester ${semester(index)} · Test ${test(index)}"
    fun short(index: Int) = "S${semester(index)} T${test(index)}"
    fun ofSemester(semester: Int) = ((semester - 1) * PER_SEMESTER) until (semester * PER_SEMESTER)
}

const val MAX_MARK = 20.0
const val PASS_MARK = 10.0

@Serializable
data class Student(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    /** One entry per exam (see [Exams]); null means "no mark yet". */
    val marks: List<Double?> = List(Exams.COUNT) { null },
) {
    fun mark(exam: Int): Double? = marks.getOrNull(exam)
    fun semesterAverage(semester: Int): Double? = average(Exams.ofSemester(semester).map { mark(it) })
    /** Average of the two semester averages (or the only one there is). */
    fun yearAverage(): Double? = average(listOf(semesterAverage(1), semesterAverage(2)))
}

@Serializable
data class Classroom(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val colorIndex: Int = 0,
    val students: List<Student> = emptyList(),
) {
    fun marksFor(exam: Int) = students.mapNotNull { it.mark(exam) }
    fun average(exam: Int) = average(marksFor(exam))
    fun semesterAverage(semester: Int) = average(students.map { it.semesterAverage(semester) })
}

@Serializable
data class Gradebook(val classes: List<Classroom> = emptyList()) {
    companion object {
        fun default() = Gradebook(List(4) { Classroom(name = "Class ${it + 1}", colorIndex = it) })
    }

    /** Makes sure every student has exactly one slot per exam (older or hand-edited files). */
    fun normalized() = copy(classes = classes.map { c ->
        c.copy(students = c.students.map { s ->
            if (s.marks.size == Exams.COUNT) s else s.copy(marks = List(Exams.COUNT) { s.marks.getOrNull(it) })
        })
    })
}

fun average(values: List<Double?>): Double? {
    val v = values.filterNotNull()
    return if (v.isEmpty()) null else v.sum() / v.size
}

/** 15.0 → "15", 12.5 → "12.5", 13.333 → "13.33". */
fun formatMark(mark: Double?): String {
    if (mark == null) return ""
    val rounded = Math.round(mark * 100) / 100.0
    return if (rounded % 1.0 == 0.0) rounded.toLong().toString()
    else String.format(Locale.US, "%.2f", rounded).trimEnd('0').trimEnd('.')
}

sealed interface MarkInput {
    data object Blank : MarkInput
    data class Valid(val value: Double) : MarkInput
    data object Invalid : MarkInput
}

/** Accepts "15", "15.5" or "15,5" between 0 and 20. */
fun parseMark(text: String): MarkInput {
    val t = text.trim().replace(',', '.')
    if (t.isEmpty()) return MarkInput.Blank
    val v = t.toDoubleOrNull() ?: return MarkInput.Invalid
    return if (v in 0.0..MAX_MARK && !t.startsWith("+")) MarkInput.Valid(v) else MarkInput.Invalid
}

/** A class as CSV (opens in Excel / Google Sheets). */
fun Classroom.toCsv(): String {
    fun cell(s: String) = if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    val header = listOf("Student") +
        Exams.ofSemester(1).map { Exams.short(it) } + "S1 average" +
        Exams.ofSemester(2).map { Exams.short(it) } + "S2 average" + "Year average"
    val rows = students.map { s ->
        listOf(cell(s.name)) +
            Exams.ofSemester(1).map { formatMark(s.mark(it)) } + formatMark(s.semesterAverage(1)) +
            Exams.ofSemester(2).map { formatMark(s.mark(it)) } + formatMark(s.semesterAverage(2)) +
            formatMark(s.yearAverage())
    }
    return (listOf(header) + rows).joinToString("\n") { it.joinToString(",") }
}
