package com.teacher.gradebook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun GradebookApp(vm: GradebookViewModel = viewModel()) {
    val book by vm.book.collectAsStateWithLifecycle()
    var openClassId by rememberSaveable { mutableStateOf<String?>(null) }
    // The chosen exam stays the same when you move between classes.
    var examId by rememberSaveable { mutableStateOf("") }
    val exam = book.exams.firstOrNull { it.id == examId } ?: book.exams.first()

    val open = book.classes.firstOrNull { it.id == openClassId }
    BackHandler(enabled = open != null) { openClassId = null }

    AppBackground {
    AnimatedContent(
        targetState = open?.id,
        transitionSpec = {
            if (targetState != null) (slideInHorizontally { it / 3 } + fadeIn()) togetherWith fadeOut()
            else fadeIn() togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
        },
        label = "screen",
    ) { id ->
        val cls = book.classes.firstOrNull { it.id == id }
        if (cls == null) {
            ClassesScreen(book, exam, vm, onOpen = { openClassId = it })
        } else {
            ClassScreen(cls, book.exams, exam, onExamChange = { examId = it }, vm, onBack = { openClassId = null })
        }
    }
    }
}
