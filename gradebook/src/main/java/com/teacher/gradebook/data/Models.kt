package com.teacher.gradebook.data

import kotlinx.serialization.Serializable
import java.util.Locale
import java.util.UUID

const val MAX_MARK = 20.0
const val PASS_MARK = 10.0

/** One test of a semester. The list of tests is the same for every class. */
@Serializable
data class Exam(
    val id: String = UUID.randomUUID().toString(),
    val semester: Int,
    val name: String,
) {
    val label get() = "Semester $semester · $name"
    val short get() = "S$semester · $name"
}

object Exams {
    /** Three tests per semester to start with. These ids are also the slots of the first app version. */
    fun defaults() = (1..2).flatMap { s -> (1..3).map { t -> Exam("s${s}t$t", s, "Test $t") } }
}

@Serializable
data class Student(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    /** Mark per exam id. A missing key means "no mark yet". */
    val scores: Map<String, Double> = emptyMap(),
    /** Only in files from the first version (six fixed slots); moved to [scores] on load. */
    val marks: List<Double?> = emptyList(),
) {
    fun mark(examId: String): Double? = scores[examId]
    fun semesterAverage(exams: List<Exam>, semester: Int): Double? =
        average(exams.filter { it.semester == semester }.map { mark(it.id) })
    /** Average of the two semester averages (or the only one there is). */
    fun yearAverage(exams: List<Exam>): Double? =
        average(listOf(semesterAverage(exams, 1), semesterAverage(exams, 2)))
}

@Serializable
data class Classroom(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val colorIndex: Int = 0,
    /** The card's pattern (see ui.Pattern): "plain", "doodles", "waves"… */
    val pattern: String = "plain",
    val students: List<Student> = emptyList(),
) {
    fun marksFor(examId: String) = students.mapNotNull { it.mark(examId) }
    fun average(examId: String) = average(marksFor(examId))
    fun semesterAverage(exams: List<Exam>, semester: Int) = average(students.map { it.semesterAverage(exams, semester) })
}

@Serializable
data class Gradebook(
    val classes: List<Classroom> = emptyList(),
    val exams: List<Exam> = Exams.defaults(),
) {
    companion object {
        fun default() = Gradebook(List(4) { Classroom(name = "Class ${it + 1}", colorIndex = it) })
    }

    fun examsOf(semester: Int) = exams.filter { it.semester == semester }

    /** Moves marks saved by the first version (a list of six) to [Student.scores]. */
    fun normalized(): Gradebook {
        val oldIds = Exams.defaults().map { it.id }
        return copy(
            exams = exams.ifEmpty { Exams.defaults() },
            classes = classes.map { c ->
                c.copy(students = c.students.map { s ->
                    if (s.marks.isEmpty()) s
                    else s.copy(
                        scores = s.scores + s.marks.withIndex()
                            .mapNotNull { (i, m) -> if (m != null && i < oldIds.size) oldIds[i] to m else null },
                        marks = emptyList(),
                    )
                })
            },
        )
    }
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
