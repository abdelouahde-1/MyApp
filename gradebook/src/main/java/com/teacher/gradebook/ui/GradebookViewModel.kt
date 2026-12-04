package com.teacher.gradebook.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.teacher.gradebook.data.Classroom
import com.teacher.gradebook.data.Exam
import com.teacher.gradebook.data.Gradebook
import com.teacher.gradebook.data.GradebookStore
import com.teacher.gradebook.data.Import
import com.teacher.gradebook.data.ImportResult
import com.teacher.gradebook.data.LessonStatus
import com.teacher.gradebook.data.Student
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

class GradebookViewModel(app: Application) : AndroidViewModel(app) {
    private val store = GradebookStore(File(app.filesDir, "gradebook.json"))
    private val _book = MutableStateFlow(store.load())
    val book: StateFlow<Gradebook> = _book.asStateFlow()

    private fun change(f: (Gradebook) -> Gradebook) {
        _book.update(f)
        val snapshot = _book.value
        saver.execute { store.save(snapshot) }
    }

    companion object {
        /** One thread for every save, in order. It is not tied to the screen, so closing the app never drops a save. */
        private val saver = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "gradebook-save").apply { isDaemon = true } }

        /** Waits until every save started so far is written (used by tests). */
        fun flush() { saver.submit {}.get() }
    }

    private fun changeClass(classId: String, f: (Classroom) -> Classroom) =
        change { b -> b.copy(classes = b.classes.map { if (it.id == classId) f(it) else it }) }

    private fun changeStudent(classId: String, studentId: String, f: (Student) -> Student) =
        changeClass(classId) { c -> c.copy(students = c.students.map { if (it.id == studentId) f(it) else it }) }

    fun addClass(name: String) = change { b ->
        val color = (0 until 8).firstOrNull { i -> b.classes.none { it.colorIndex == i } } ?: b.classes.size
        b.copy(classes = b.classes + Classroom(name = name.trim(), colorIndex = color))
    }

    fun renameClass(classId: String, name: String) = changeClass(classId) { it.copy(name = name.trim()) }

    /** Moves a class one place up (-1) or down (+1) in the list. */
    fun moveClass(classId: String, by: Int) = change { b ->
        val i = b.classes.indexOfFirst { it.id == classId }
        val j = i + by
        if (i < 0 || j !in b.classes.indices) b
        else b.copy(classes = b.classes.toMutableList().apply { add(j, removeAt(i)) })
    }

    fun setClassStyle(classId: String, colorIndex: Int, pattern: String) =
        changeClass(classId) { it.copy(colorIndex = colorIndex, pattern = pattern) }

    /** Today, as days since 1 Jan 1970. Can be changed in tests. */
    var today: () -> Long = { java.time.LocalDate.now().toEpochDay() }

    /** "bac1", "bac2" or "none". */
    fun setPlan(classId: String, plan: String) = changeClass(classId) { it.copy(plan = plan) }

    fun setLessons(classId: String, lessonIds: Collection<String>, status: LessonStatus) =
        changeClass(classId) { it.withStatus(lessonIds, status, today()) }

    /** Status, day (taught or started) and hours spent for one or many lessons. [hoursEach] null keeps the hours. */
    fun setLessonDetails(classId: String, lessonIds: Collection<String>, status: LessonStatus, day: Long, hoursEach: Double?) =
        changeClass(classId) { it.withDetails(lessonIds, status, day, hoursEach) }

    fun resetLessons(classId: String) = changeClass(classId) { it.copy(taught = emptyMap(), ongoing = emptyMap(), hours = emptyMap()) }

    fun deleteClass(classId: String) = change { b -> b.copy(classes = b.classes.filterNot { it.id == classId }) }

    /** Adds one student per non-empty line. */
    fun addStudents(classId: String, names: String) = changeClass(classId) { c ->
        c.copy(students = c.students + names.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { Student(name = it) })
    }

    fun setMark(classId: String, studentId: String, examId: String, mark: Double?) =
        changeStudent(classId, studentId) { s -> s.copy(scores = if (mark == null) s.scores - examId else s.scores + (examId to mark)) }

    fun updateStudent(classId: String, studentId: String, name: String, scores: Map<String, Double>) =
        changeStudent(classId, studentId) { it.copy(name = name.trim(), scores = scores) }

    fun deleteStudent(classId: String, studentId: String) =
        changeClass(classId) { c -> c.copy(students = c.students.filterNot { it.id == studentId }) }

    /** Adds "Test N" (the next free number) to a semester, for every class. Returns its id. */
    fun addExam(semester: Int): String {
        val names = book.value.examsOf(semester).map { it.name }.toSet()
        val n = generateSequence(book.value.examsOf(semester).size + 1) { it + 1 }.first { "Test $it" !in names }
        val exam = Exam(semester = semester, name = "Test $n")
        change { b ->
            // Keep the tests of a semester together, in order.
            val last = b.exams.indexOfLast { it.semester <= semester }
            b.copy(exams = b.exams.toMutableList().apply { add(last + 1, exam) })
        }
        return exam.id
    }

    fun renameExam(examId: String, name: String) =
        change { b -> b.copy(exams = b.exams.map { if (it.id == examId) it.copy(name = name.trim()) else it }) }

    /** Removes a test and its marks in every class. The last remaining test can't be removed. */
    fun deleteExam(examId: String) = change { b ->
        if (b.exams.size <= 1) b
        else b.copy(
            exams = b.exams.filterNot { it.id == examId },
            classes = b.classes.map { c -> c.copy(students = c.students.map { s -> s.copy(scores = s.scores - examId) }) },
        )
    }

    /**
     * Adds the students of an imported file to a class. A student already in the class (same name) keeps their
     * marks, except where the file has one. Tests the app doesn't have yet are added. Returns what changed.
     */
    fun importStudents(classId: String, result: ImportResult): ImportSummary {
        var summary = ImportSummary(0, 0, 0, emptyList())
        change { b ->
            val exams = b.exams.toMutableList()
            val newTests = mutableListOf<Exam>()
            val idOf = result.exams.associateWith { ref ->
                exams.firstOrNull { ref.matches(it) }?.id ?: Exam(semester = ref.semester, name = ref.name).also { e ->
                    val last = exams.indexOfLast { it.semester <= ref.semester }
                    exams.add(last + 1, e)
                    newTests += e
                }.id
            }
            var added = 0; var updated = 0; var marks = 0
            val classes = b.classes.map { c ->
                if (c.id != classId) return@map c
                val students = c.students.toMutableList()
                for (imp in result.students) {
                    val scores = imp.marks.mapKeys { idOf.getValue(it.key) }
                    marks += scores.size
                    val i = students.indexOfFirst { Import.key(it.name) == Import.key(imp.name) }
                    if (i >= 0) { students[i] = students[i].copy(scores = students[i].scores + scores); updated++ }
                    else { students += Student(name = imp.name, scores = scores); added++ }
                }
                c.copy(students = students)
            }
            summary = ImportSummary(added, updated, marks, newTests)
            b.copy(exams = exams, classes = classes)
        }
        return summary
    }
}

data class ImportSummary(val added: Int, val updated: Int, val marks: Int, val newTests: List<Exam>)
