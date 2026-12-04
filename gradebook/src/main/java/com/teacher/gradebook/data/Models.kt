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
    /** Year plan: "bac1", "bac2", "none", or "" to guess it from the class name. */
    val plan: String = "",
    /** Lesson id → day it was taught (days since 1 Jan 1970). */
    val taught: Map<String, Long> = emptyMap(),
    /** Lesson id → day it was started, for lessons in progress. */
    val ongoing: Map<String, Long> = emptyMap(),
    /** Lesson id → hours spent on it. */
    val hours: Map<String, Double> = emptyMap(),
) {
    /** The year plan this class follows, if any. */
    val planId: String? get() = when (plan) {
        "" -> guessPlan(name)
        "none" -> null
        else -> plan
    }
    val yearPlan: Plan? get() = planId?.let { Plans.byId(it) }

    fun status(lessonId: String) = when (lessonId) {
        in taught -> LessonStatus.TAUGHT
        in ongoing -> LessonStatus.IN_PROGRESS
        else -> LessonStatus.NOT_STARTED
    }
    fun taughtCount(lessons: List<Lesson>) = lessons.count { it.id in taught }
    fun ongoingCount(lessons: List<Lesson>) = lessons.count { it.id in ongoing && it.id !in taught }
    /** The first lesson of the plan not taught yet. */
    val nextLesson: Lesson? get() = yearPlan?.lessons?.firstOrNull { it.id !in taught }
    val currentUnit: PlanUnit? get() = nextLesson?.let { yearPlan?.unitOf(it.id) }
    val lessonFraction: Float get() = yearPlan?.lessons?.let { if (it.isEmpty()) 0f else taughtCount(it).toFloat() / it.size } ?: 0f

    fun withStatus(lessonIds: Collection<String>, status: LessonStatus, today: Long): Classroom = when (status) {
        LessonStatus.NOT_STARTED -> copy(taught = taught - lessonIds.toSet(), ongoing = ongoing - lessonIds.toSet())
        LessonStatus.IN_PROGRESS -> copy(
            taught = taught - lessonIds.toSet(),
            ongoing = ongoing + lessonIds.filter { it !in ongoing }.associateWith { taught[it] ?: today },
        )
        LessonStatus.TAUGHT -> copy(
            ongoing = ongoing - lessonIds.toSet(),
            taught = taught + lessonIds.filter { it !in taught }.associateWith { today },
        )
    }

    fun hoursOf(lessons: List<Lesson>) = lessons.sumOf { hours[it.id] ?: 0.0 }

    /** The day a lesson was taught, or started if it is in progress. */
    fun dayOf(lessonId: String): Long? = taught[lessonId] ?: ongoing[lessonId]

    /**
     * Sets the status of lessons, with the day it was taught (or started), and the hours spent on each
     * (null keeps the hours as they are; 0 clears them).
     */
    fun withDetails(lessonIds: Collection<String>, status: LessonStatus, day: Long, hoursEach: Double?): Classroom {
        val set = lessonIds.toSet()
        val c = when (status) {
            LessonStatus.NOT_STARTED -> copy(taught = taught - set, ongoing = ongoing - set)
            LessonStatus.IN_PROGRESS -> copy(taught = taught - set, ongoing = ongoing + set.associateWith { day })
            LessonStatus.TAUGHT -> copy(ongoing = ongoing - set, taught = taught + set.associateWith { day })
        }
        return when {
            hoursEach == null -> c
            hoursEach <= 0.0 -> c.copy(hours = c.hours - set)
            else -> c.copy(hours = c.hours + set.associateWith { hoursEach })
        }
    }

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

enum class LessonStatus(val label: String) { NOT_STARTED("Not started"), IN_PROGRESS("In progress"), TAUGHT("Taught") }

/** "1BAC SH 2", "1 bac", "1ère Bac", "1st Bac" → bac1; the same with 2 → bac2. */
fun guessPlan(name: String): String? {
    val m = Regex("""(?i)(?<![0-9])([12])\s*(?:st|nd|ère|ere|er|re|e|è)?\s*\.?\s*bac""").find(name) ?: return null
    return "bac" + m.groupValues[1]
}

/** 2.0 → "2 h", 1.5 → "1.5 h". */
fun formatHours(h: Double): String =
    (if (h % 1.0 == 0.0) h.toLong().toString() else String.format(Locale.US, "%.2f", h).trimEnd('0').trimEnd('.')) + " h"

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
