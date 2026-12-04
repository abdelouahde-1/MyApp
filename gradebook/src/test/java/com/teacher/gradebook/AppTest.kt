package com.teacher.gradebook

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.lifecycle.ViewModelProvider
import com.teacher.gradebook.ui.GradebookViewModel
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.teacher.gradebook.data.Classroom
import com.teacher.gradebook.data.Exams
import com.teacher.gradebook.data.Import
import com.teacher.gradebook.data.Gradebook
import com.teacher.gradebook.data.GradebookStore
import com.teacher.gradebook.data.Student
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

private fun dataFile() = File(ApplicationProvider.getApplicationContext<android.app.Application>().filesDir, "gradebook.json")

/** The main flow: classes, marks, the exam list, saving. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class AppTest {
    @get:Rule(order = 0) val clean = object : ExternalResource() { override fun before() { freshStart(); dataFile().delete() } }
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()

    @Test fun teacherFlow() {
        // Typing inside a dialog never goes idle under Robolectric (the cursor blinks on the dialog's own clock),
        // so names typed in dialogs go straight to the ViewModel; everything else goes through the screen.
        val vm = ViewModelProvider(rule.activity)[GradebookViewModel::class.java]
        val firstId = vm.book.value.classes.first().id
        rule.runOnUiThread {
            vm.renameClass(firstId, "2BAC SH 1")
            vm.addStudents(firstId, "Amine Alaoui\nHiba Bennani\n\nYoussef El Idrissi\nSara Tazi\nOmar Chraibi\n")
        }

        rule.onNodeWithText("2BAC SH 1").performClick()
        rule.onNodeWithText("Semester 1 · Test 1").assertExists()

        // Marks for Semester 1 · Test 1.
        listOf("Amine Alaoui" to "15.5", "Hiba Bennani" to "18", "Youssef El Idrissi" to "9", "Sara Tazi" to "12,25")
            .forEach { (n, m) -> rule.onNodeWithTag("mark-$n").performTextInput(m) }
        rule.onNodeWithText("3/4").assertExists() // passed

        // Another exam from the drop-down list.
        rule.onNodeWithTag("examPicker").performClick()
        rule.onAllNodesWithText("Test 2")[0].performClick()
        rule.onNodeWithText("Semester 1 · Test 2").assertExists()
        rule.onNodeWithTag("mark-Amine Alaoui").performTextInput("17")
        rule.onNodeWithTag("mark-Hiba Bennani").performTextInput("2")
        rule.onNodeWithTag("mark-Hiba Bennani").performTextInput("5") // 25 is over 20: nothing is kept
        rule.onNodeWithText("0/1").assertDoesNotExist()
        rule.onNodeWithText("1/1").assertExists()

        // Dialog actions (Robolectric can't drive dialogs reliably).
        val sara = vm.book.value.classes.first().students.first { it.name == "Sara Tazi" }
        val amine = vm.book.value.classes.first().students.first { it.name == "Amine Alaoui" }
        assertEquals(16.25, amine.semesterAverage(vm.book.value.exams, 1)!!, 1e-9)
        rule.runOnUiThread { vm.deleteStudent(firstId, sara.id) }
        rule.onNodeWithText("Sara Tazi").assertDoesNotExist()

        // Sort by best mark.
        rule.onNodeWithText("Best marks").performClick()

        // A fourth test in semester 1, from the drop-down list; it becomes the chosen exam.
        rule.onNodeWithTag("examPicker").performClick()
        rule.onNodeWithTag("addTest1").performClick()
        rule.onNodeWithText("Semester 1 · Test 4").assertExists()
        rule.onNodeWithTag("mark-Amine Alaoui").performTextInput("19")
        val test4 = vm.book.value.exams.first { it.label == "Semester 1 · Test 4" }
        assertEquals(listOf("Test 1", "Test 2", "Test 3", "Test 4"), vm.book.value.examsOf(1).map { it.name })
        assertEquals(17.17, vm.book.value.classes.first().students.first { it.name == "Amine Alaoui" }.semesterAverage(vm.book.value.exams, 1)!!, 0.01)
        // Rename and delete (in the tests dialog).
        rule.runOnUiThread { vm.renameExam(test4.id, "Project") }
        rule.onNodeWithText("Semester 1 · Project").assertExists()
        rule.runOnUiThread { vm.deleteExam(test4.id) }
        rule.onNodeWithText("Semester 1 · Test 1").assertExists() // falls back to the first test
        assertTrue(vm.book.value.classes.first().students.none { test4.id in it.scores })

        // Import: a known student gets marks added, a new one is added, a new test is created.
        val imported = Import.read(
            "Student,S1 T1,S2 Oral\nAmine Alaoui,,16\nNadia Kettani,12,\n".toByteArray(), vm.book.value.exams.first(),
        )
        val summary = vm.importStudents(firstId, imported)
        assertEquals(1, summary.added); assertEquals(1, summary.updated); assertEquals(2, summary.marks)
        assertEquals(listOf("S2 · Oral"), summary.newTests.map { it.short })
        rule.onNodeWithText("Nadia Kettani").assertExists()
        val amineNow = vm.book.value.classes.first().students.first { it.name == "Amine Alaoui" }
        assertEquals(15.5, amineNow.mark("s1t1")!!, 0.0) // kept
        assertEquals(16.0, amineNow.mark(summary.newTests.single().id)!!, 0.0)
        rule.onNodeWithContentDescription("More").performClick()
        rule.onNodeWithText("Import from Excel or text file").assertExists()
        rule.onNodeWithText("Export to Excel").assertExists()
        rule.onNodeWithText("Export to Excel").performClick() // opens the export dialog (no typing)
        rule.onNodeWithText("All tests (one file)").assertExists()
        rule.onNodeWithText("Close").performClick()

        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("4 classes · 5 students").assertExists()

        // Press and hold a class: move it down, change its style, delete another class.
        rule.onNodeWithTag("class-2BAC SH 1").performTouchInput { longClick() }
        rule.onNodeWithText("Move up").assertIsNotEnabled()
        rule.onNodeWithText("Move down").performClick()
        assertEquals(listOf("Class 2", "2BAC SH 1", "Class 3", "Class 4"), vm.book.value.classes.map { it.name })
        rule.onNodeWithTag("class-2BAC SH 1").performTouchInput { longClick() }
        rule.onNodeWithText("Change style").performClick()
        rule.onNodeWithTag("colour-5").performClick()
        rule.onNodeWithTag("pattern-waves").performClick()
        rule.onNodeWithText("Save").performClick()
        vm.book.value.classes[1].let { assertEquals(5, it.colorIndex); assertEquals("waves", it.pattern) }
        rule.onNodeWithTag("class-Class 4").performTouchInput { longClick() }
        rule.onNodeWithText("Move down").assertIsNotEnabled()
        rule.onNodeWithText("Delete class").performClick()
        rule.onNodeWithText("Delete").performClick()
        assertEquals(listOf("Class 2", "2BAC SH 1", "Class 3"), vm.book.value.classes.map { it.name })

        rule.waitForIdle()
        GradebookViewModel.flush()
        val saved = dataFile().readText()
        assertTrue(saved, saved.contains("2BAC SH 1") && saved.contains("15.5") && saved.contains("17.0") && !saved.contains("19.0"))
        assertTrue(saved, !saved.contains("25.0") && !saved.contains("Sara"))
    }
}

/** Screenshots with sample data, for the README. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class ScreenshotTest {
    @get:Rule(order = 0) val sample = object : ExternalResource() {
        override fun before() {
            freshStart()
            val names = listOf("Amine Alaoui", "Hiba Bennani", "Youssef El Idrissi", "Sara Tazi", "Omar Chraibi", "Salma Berrada", "Mehdi Fassi", "Imane Ouazzani")
            val marks = listOf(
                listOf(15.5, 14.0, 16.0, 17.0), listOf(18.0, 17.5, 19.0, 18.0),
                listOf(9.0, 11.0, 8.5, 10.0), listOf(12.25, 13.0, 12.0, 14.0),
                listOf(7.5, 9.0, 10.5, 11.0), listOf(16.0, 15.0, 17.25, 15.5),
                listOf(11.0, 10.0, 9.5, 12.0), listOf(13.5, 14.5, 15.0, 16.0),
            )
            val ids = Exams.defaults().map { it.id }
            val first = Classroom(name = "2BAC SH 1", colorIndex = 0, students = names.mapIndexed { i, n ->
                Student(name = n, scores = ids.zip(marks[i]).toMap())
            })
            GradebookStore(dataFile()).save(Gradebook(listOf(
                first,
                Classroom(name = "2BAC SH 2", colorIndex = 1, pattern = "doodles", students = first.students.map { s -> s.copy(id = s.id + "b", scores = s.scores.mapValues { minOf(20.0, it.value + 1.5) }) }),
                Classroom(name = "2BAC SE 1", colorIndex = 2, pattern = "mountains", students = first.students.take(6).map { s -> s.copy(id = s.id + "c", scores = s.scores.mapValues { maxOf(0.0, it.value - 2) }) }),
                Classroom(name = "1BAC L 3", colorIndex = 3, pattern = "night"),
            )))
        }
    }
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        rule.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test fun screens() {
        shot("1-classes")
        rule.onNodeWithText("2BAC SH 1").performClick()
        shot("2-class")
        rule.onNodeWithTag("examPicker").performClick()
        shot("3-exam-list")
        rule.onAllNodesWithText("Test 2")[0].performClick()
        rule.onNodeWithText("Best marks").performClick()
        shot("4-class-test2-sorted")
    }

    @Test fun styles() {
        rule.onNodeWithTag("class-2BAC SH 1").performTouchInput { longClick() }
        shot("7-long-press")
        rule.onNodeWithText("Change style").performClick()
        rule.onNodeWithTag("pattern-math").performClick()
        shot("8-style-dialog")
    }

    @Config(qualifiers = "+night")
    @Test fun screensDark() {
        shot("5-classes-dark")
        rule.onNodeWithText("2BAC SH 1").performClick()
        shot("6-class-dark")
    }
}
