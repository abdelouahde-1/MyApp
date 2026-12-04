package com.teacher.lessons.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.teacher.lessons.data.LessonsBook
import com.teacher.lessons.data.PlanUnit
import com.teacher.lessons.data.ProgressStore
import com.teacher.lessons.data.SchoolClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

class LessonsViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ProgressStore(File(app.filesDir, "lessons.json"))
    private val _book = MutableStateFlow(store.load())
    val book: StateFlow<LessonsBook> = _book.asStateFlow()

    /** Today, as days since 1 Jan 1970. Can be changed in tests. */
    var today: () -> Long = { LocalDate.now().toEpochDay() }

    private fun change(classId: String, f: (SchoolClass) -> SchoolClass) {
        _book.update { b -> b.copy(classes = b.classes.map { if (it.id == classId) f(it) else it }) }
        val snapshot = _book.value
        viewModelScope.launch(Dispatchers.IO) { store.save(snapshot) }
    }

    fun toggle(classId: String, lessonId: String) = change(classId) { c ->
        c.copy(done = if (lessonId in c.done) c.done - lessonId else c.done + (lessonId to today()))
    }

    fun setUnit(classId: String, unit: PlanUnit, done: Boolean) = change(classId) { c ->
        val ids = unit.lessons.map { it.id }
        c.copy(done = if (done) c.done + ids.filter { it !in c.done }.associateWith { today() } else c.done - ids.toSet())
    }

    /** Marks every lesson before [lessonId] and the lesson itself as done (to catch up in one go). */
    fun doneUpTo(classId: String, lessonId: String) = change(classId) { c ->
        val lessons = c.plan.lessons
        val upTo = lessons.indexOfFirst { it.id == lessonId }
        c.copy(done = c.done + lessons.take(upTo + 1).filter { it.id !in c.done }.associate { it.id to today() })
    }

    fun rename(classId: String, name: String) = change(classId) { it.copy(name = name.trim()) }

    fun reset(classId: String) = change(classId) { it.copy(done = emptyMap()) }
}
