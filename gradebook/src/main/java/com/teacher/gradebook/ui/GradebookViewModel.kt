package com.teacher.gradebook.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.teacher.gradebook.data.Classroom
import com.teacher.gradebook.data.Exams
import com.teacher.gradebook.data.Gradebook
import com.teacher.gradebook.data.GradebookStore
import com.teacher.gradebook.data.Student
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

class GradebookViewModel(app: Application) : AndroidViewModel(app) {
    private val store = GradebookStore(File(app.filesDir, "gradebook.json"))
    private val _book = MutableStateFlow(store.load())
    val book: StateFlow<Gradebook> = _book.asStateFlow()

    private fun change(f: (Gradebook) -> Gradebook) {
        _book.update(f)
        val snapshot = _book.value
        viewModelScope.launch(Dispatchers.IO) { store.save(snapshot) }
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

    fun deleteClass(classId: String) = change { b -> b.copy(classes = b.classes.filterNot { it.id == classId }) }

    /** Adds one student per non-empty line. */
    fun addStudents(classId: String, names: String) = changeClass(classId) { c ->
        c.copy(students = c.students + names.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { Student(name = it) })
    }

    fun setMark(classId: String, studentId: String, exam: Int, mark: Double?) =
        changeStudent(classId, studentId) { s -> s.copy(marks = s.marks.toMutableList().also { it[exam] = mark }) }

    fun updateStudent(classId: String, studentId: String, name: String, marks: List<Double?>) =
        changeStudent(classId, studentId) { it.copy(name = name.trim(), marks = marks.take(Exams.COUNT)) }

    fun deleteStudent(classId: String, studentId: String) =
        changeClass(classId) { c -> c.copy(students = c.students.filterNot { it.id == studentId }) }
}
