package com.teacher.gradebook

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.teacher.gradebook.data.Classroom
import com.teacher.gradebook.data.Gradebook
import com.teacher.gradebook.data.GradebookStore
import com.teacher.gradebook.data.Kind
import com.teacher.gradebook.data.LessonStatus
import com.teacher.gradebook.data.Plans
import com.teacher.gradebook.data.Student
import com.teacher.gradebook.data.guessPlan
import com.teacher.gradebook.ui.GradebookViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** A save started by an earlier test can still be running: let it finish before writing this test's data. */
private fun settle() = freshStart()

private fun dataFile() = File(ApplicationProvider.getApplicationContext<android.app.Application>().filesDir, "gradebook.json")

class PlanTest {
    @Test fun plansMatchTheBooks() {
        assertEquals(10, Plans.bac1.units.size)
        assertEquals(10, Plans.bac2.units.size)
        for (p in Plans.all) {
            val ids = p.lessons.map { it.id }
            assertEquals(ids.size, ids.toSet().size)
            p.units.forEach { u ->
                assertTrue(u.lessons.isNotEmpty())
                assertEquals(u.lessons.map { it.page }.sorted(), u.lessons.map { it.page })
            }
            assertTrue(p.lessons.any { it.kind == Kind.TEST })
        }
    }

    @Test fun planIsGuessedFromTheName() {
        assertEquals("bac1", guessPlan("1BAC SH 2"))
        assertEquals("bac1", guessPlan("1ère Bac Sciences"))
        assertEquals("bac1", guessPlan("1st bac"))
        assertEquals("bac2", guessPlan("2 BAC PC 1"))
        assertEquals("bac2", guessPlan("2nd Bac"))
        assertNull(guessPlan("TC 3"))
        assertNull(guessPlan("Class 12bac"))
        assertNull(Classroom(name = "1BAC 1", plan = "none").planId)
        assertEquals("bac2", Classroom(name = "Class 1", plan = "bac2").planId)
    }

    @Test fun statuses() {
        val ids = Plans.bac1.lessons.take(3).map { it.id }
        var c = Classroom(name = "1BAC 1")
        c = c.withStatus(ids.take(2), LessonStatus.IN_PROGRESS, 100)
        assertEquals(LessonStatus.IN_PROGRESS, c.status(ids[0]))
        c = c.withStatus(ids, LessonStatus.TAUGHT, 105)
        assertEquals(LessonStatus.TAUGHT, c.status(ids[0]))
        assertEquals(105L, c.taught[ids[1]])
        assertTrue(c.ongoing.isEmpty())
        c = c.withStatus(listOf(ids[2]), LessonStatus.IN_PROGRESS, 110)
        assertEquals(LessonStatus.IN_PROGRESS, c.status(ids[2]))
        assertEquals(ids[2], c.nextLesson?.id)
        c = c.withStatus(ids, LessonStatus.NOT_STARTED, 120)
        assertTrue(c.taught.isEmpty() && c.ongoing.isEmpty())
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class LessonsFlowTest {
    @get:Rule(order = 0) val data = object : ExternalResource() {
        override fun before() {
            settle()
            GradebookStore(dataFile()).save(Gradebook(listOf(
                Classroom(name = "1BAC 1", colorIndex = 0, students = listOf(Student(name = "Amine"))),
                Classroom(name = "2BAC 1", colorIndex = 1),
                Classroom(name = "Evening group", colorIndex = 2),
            )))
        }
    }
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()

    @Test fun teacherFlow() {
        val vm = ViewModelProvider(rule.activity)[GradebookViewModel::class.java]
        vm.today = { LocalDate.of(2026, 10, 5).toEpochDay() }
        val cls = { name: String -> vm.book.value.classes.first { it.name == name } }
        val l = Plans.bac2.lessons

        // From Marks to Lessons through the side menu.
        rule.onNodeWithContentDescription("Menu").performClick()
        rule.onNodeWithTag("drawer-lessons").performClick()
        rule.onNodeWithText("Classes without a year plan").assertExists()
        rule.onNodeWithTag("choosePlan-Evening group").performClick()
        rule.onNodeWithTag("plan-bac1").performClick()
        assertEquals("bac1", cls("Evening group").planId)

        rule.onNodeWithTag("overview-2BAC 1").performClick()

        // The next lesson: start it, then mark it taught.
        rule.onNodeWithTag("startNext").performClick()
        assertEquals(LessonStatus.IN_PROGRESS, cls("2BAC 1").status(l[0].id))
        rule.onNodeWithTag("markNext").performClick()
        assertEquals(LessonStatus.TAUGHT, cls("2BAC 1").status(l[0].id))
        rule.onNodeWithText("5 Oct").assertExists()

        // The circle moves a lesson on; the row opens a menu with the three statuses.
        rule.onNodeWithTag("status-${l[2].id}").performClick()
        assertEquals(LessonStatus.IN_PROGRESS, cls("2BAC 1").status(l[2].id))
        rule.onNodeWithTag("lesson-${l[3].id}").performClick()
        rule.onNodeWithTag("setStatus-TAUGHT").performClick()
        assertEquals(LessonStatus.TAUGHT, cls("2BAC 1").status(l[3].id))

        // Many at once: hold lesson 6, add everything before it, mark them all taught.
        rule.onNodeWithTag("lesson-${l[5].id}").performTouchInput { longClick() }
        rule.onNodeWithText("1 selected").assertExists()
        rule.onNodeWithTag("selectMenu").performClick()
        rule.onNodeWithText("Select everything before too").performClick()
        rule.onNodeWithText("6 selected").assertExists()
        rule.onNodeWithTag("lesson-${l[1].id}").performClick() // leave lesson 2 out
        rule.onNodeWithText("5 selected").assertExists()
        rule.onNodeWithTag("apply-TAUGHT").performClick()
        val c = cls("2BAC 1")
        assertEquals(listOf(0, 2, 3, 4, 5).map { l[it].id }.toSet(), c.taught.keys)
        assertEquals(LessonStatus.NOT_STARTED, c.status(l[1].id))
        assertTrue(c.ongoing.isEmpty())

        // A whole closed unit: hold it, then mark it in progress.
        rule.onNodeWithTag("units").performScrollToNode(hasTestTag("unit-3"))
        rule.onNodeWithTag("unit-3").performTouchInput { longClick() }
        val u3 = Plans.bac2.units[2].lessons
        rule.onNodeWithText("${u3.size} selected").assertExists()
        rule.onNodeWithTag("apply-IN_PROGRESS").performClick()
        assertTrue(u3.all { cls("2BAC 1").status(it.id) == LessonStatus.IN_PROGRESS })

        // Reset (asks first).
        rule.onNodeWithTag("lessonsMenu").performClick()
        rule.onNodeWithText("Reset progress").performClick()
        rule.onNodeWithText("Reset").performClick()
        assertTrue(cls("2BAC 1").taught.isEmpty() && cls("2BAC 1").ongoing.isEmpty())

        // Back to marks through the menu; the class menu shows the year plan.
        rule.onNodeWithContentDescription("Menu").performClick()
        rule.onNodeWithTag("drawer-marks").performClick()
        rule.onNodeWithTag("class-2BAC 1").performTouchInput { longClick() }
        rule.onNodeWithText("Year plan: 2nd Bac").performClick()
        rule.onNodeWithTag("plan-none").performClick()
        assertNull(cls("2BAC 1").planId)

        GradebookViewModel.flush()
        assertEquals("none", GradebookStore(dataFile()).load().classes.first { it.name == "2BAC 1" }.plan)
    }
}

private fun sample() {
    val day = LocalDate.of(2026, 11, 20).toEpochDay()
    fun progress(c: Classroom, taught: Int, ongoing: Int): Classroom {
        val ls = c.yearPlan!!.lessons
        return c.copy(
            taught = ls.take(taught).mapIndexed { i, l -> l.id to day - (taught - i) * 2 }.toMap(),
            ongoing = ls.drop(taught).take(ongoing).associate { it.id to day },
        )
    }
    GradebookStore(dataFile()).save(Gradebook(listOf(
        progress(Classroom(name = "1BAC SH 1", colorIndex = 0, pattern = "doodles"), 22, 1),
        progress(Classroom(name = "1BAC SH 2", colorIndex = 4, pattern = "waves"), 17, 2),
        progress(Classroom(name = "2BAC PC 1", colorIndex = 1, pattern = "mountains"), 24, 1),
        progress(Classroom(name = "2BAC PC 2", colorIndex = 2, pattern = "night"), 29, 0),
    )))
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class LessonsScreenshotTest {
    @get:Rule(order = 0) val data = object : ExternalResource() { override fun before() { settle(); sample() } }
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private fun shot(name: String) { rule.waitForIdle(); captureScreenRoboImage("build/outputs/roborazzi/$name.png") }

    @Test fun screens() {
        rule.onNodeWithContentDescription("Menu").performClick()
        shot("l1-drawer")
        rule.onNodeWithTag("drawer-lessons").performClick()
        shot("l2-overview")
        rule.onNodeWithTag("overview-2BAC PC 1").performClick()
        shot("l3-class")
        val l = Plans.bac2.lessons
        rule.onNodeWithTag("lesson-${l[24].id}").performTouchInput { longClick() }
        rule.onNodeWithTag("selectMenu").performClick()
        rule.onNodeWithText("Select everything before too").performClick()
        shot("l4-selecting")
        rule.onNodeWithTag("apply-TAUGHT").performClick()
        rule.onNodeWithTag("lesson-${l[26].id}").performClick()
        shot("l5-status-menu")
    }

    @Config(qualifiers = "+night")
    @Test fun dark() {
        rule.onNodeWithContentDescription("Menu").performClick()
        rule.onNodeWithTag("drawer-lessons-1BAC SH 1").performClick()
        shot("l6-class-dark")
    }
}
