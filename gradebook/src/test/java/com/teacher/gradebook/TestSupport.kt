package com.teacher.gradebook

import androidx.lifecycle.ViewModelProvider
import com.teacher.gradebook.ui.GradebookViewModel

/**
 * Call before writing a test's data. Waits for saves of the previous test, and clears the
 * ViewModel factory's static cache, which otherwise keeps the first test's Application
 * (and so its files folder) for every later test.
 */
fun freshStart() {
    GradebookViewModel.flush()
    val c = ViewModelProvider.AndroidViewModelFactory::class.java
    (c.declaredFields + c.declaredClasses.flatMap { it.declaredFields.toList() })
        .filter { (it.name == "_instance" || it.name == "sInstance") && java.lang.reflect.Modifier.isStatic(it.modifiers) }
        .forEach { it.isAccessible = true; it.set(null, null) }
}
