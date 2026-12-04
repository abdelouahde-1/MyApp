package com.teacher.lessons

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.teacher.lessons.data.Kind
import com.teacher.lessons.data.LessonsBook
import com.teacher.lessons.data.Plans
import com.teacher.lessons.data.ProgressStore
import com.teacher.lessons.ui.LessonsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

private fun dataFile() = File(ApplicationProvider.getApplicationContext<android.app.Application>().filesDir, "lessons.json")

class PlanTest {
    @Test fun plansMatchTheBooks() {
        assertEquals(10, Plans.bac1.units.size)
        assertEquals(10, Plans.bac2.units.size)
        for (p in Plans.all) {
            val ids = p.lessons.map { it.id }
            assertEquals("ids are unique in ${p.id}", ids.size, ids.toSet().size)
            p.units.forEach { u ->
                assertTrue("${p.id} unit ${u.number} has lessons", u.lessons.isNotEmpty())
                // Pages go up through the unit, as in the table of contents.
                assertEquals(u.lessons.map { it.page }.sorted(), u.lessons.map { it.page })
            }
            assertTrue(p.lessons.any { it.kind == Kind.TEST })
        }
        assertEquals("Education", Plans.bac1.units.first().title)
    }

    @Test fun progressIsSavedAndLoaded(): Unit {
        val f = File.createTempFile("lessons", ".json")
        f.delete()
        val store = ProgressStore(f)
        val book = LessonsBook.default()
        assertEquals(listOf("1BAC 1", "1BAC 2", "2BAC 1", "2BAC 2"), book.classes.map { it.name })
        val c = book.classes[2]
        val first = c.plan.lessons.first()
        store.save(book.copy(classes = book.classes.map { if (it.id == c.id) it.copy(done = mapOf(first.id to 20000L)) else it }))
        val again = store.load().classes[2]
        assertEquals(1, again.doneCount)
        assertEquals(c.plan.lessons[1], again.next)
        f.writeText("not json")
        assertEquals(LessonsBook.default().classes.map { it.name }, store.load().classes.map { it.name })
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class AppTest {
    @get:Rule(order = 0) val clean = object : ExternalResource() { override fun before() { dataFile().delete() } }
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()

    @Test fun teacherFlow() {
        val vm = ViewModelProvider(rule.activity)[LessonsViewModel::class.java]
        vm.today = { LocalDate.of(2026, 10, 5).toEpochDay() }
        val cls = { vm.book.value.classes.first { it.name == "2BAC 1" } }

        rule.onNodeWithTag("overview-2BAC 1").performClick()
        rule.onNodeWithText("0 of ${cls().total} lessons").assertExists()

        // "Done" on the next lesson.
        rule.onNodeWithTag("markNext").performClick()
        assertEquals(1, cls().doneCount)
        val first = Plans.bac2.lessons[0]
        assertEquals(LocalDate.of(2026, 10, 5).toEpochDay(), cls().done[first.id])
        rule.onNodeWithText("5 Oct").assertExists()

        // Tap a lesson to tick it, tap again to untick.
        val third = Plans.bac2.lessons[2]
        rule.onNodeWithTag("lesson-${third.id}").performClick()
        assertTrue(third.id in cls().done)
        rule.onNodeWithTag("lesson-${third.id}").performClick()
        assertTrue(third.id !in cls().done)

        // Long-press: everything up to here.
        val fifth = Plans.bac2.lessons[4]
        rule.onNodeWithTag("lesson-${fifth.id}").performTouchInput { longClick() }
        rule.onNodeWithText("Mark all up to here as done").performClick()
        assertEquals(5, cls().doneCount)

        // Whole unit 1, then reset with confirmation.
        val u1 = Plans.bac2.units[0]
        rule.onNodeWithTag("unit-1").performTouchInput { longClick() }
        rule.onNodeWithText("Mark the whole unit as done").performClick()
        assertEquals(u1.lessons.size, cls().doneCount)
        assertEquals(2, cls().currentUnit?.number)

        rule.onNodeWithTag("classMenu").performClick()
        rule.onNodeWithText("Reset progress").performClick()
        rule.onNodeWithText("Reset").performClick()
        assertEquals(0, cls().doneCount)

        // The other classes are untouched; the drawer reaches them.
        rule.onNodeWithContentDescription("Menu").performClick()
        rule.onNodeWithTag("drawer-1BAC 2").performClick()
        rule.onNodeWithText("0 / 9 lessons · from p. 1").assertExists()

        rule.runOnUiThread { vm.rename(cls().id, "2BAC PC 1") }
        rule.waitForIdle()
        assertTrue(vm.book.value.classes.any { it.name == "2BAC PC 1" })
        // Saved to disk.
        Thread.sleep(300)
        assertTrue(ProgressStore(dataFile()).load().classes.any { it.name == "2BAC PC 1" })
    }
}

private fun sample() {
    val day = LocalDate.of(2026, 11, 20).toEpochDay()
    fun upTo(plan: com.teacher.lessons.data.Plan, n: Int) = plan.lessons.take(n).mapIndexed { i, l -> l.id to day - (n - i) * 2 }.toMap()
    val b = LessonsBook.default()
    ProgressStore(dataFile()).save(b.copy(classes = listOf(
        b.classes[0].copy(done = upTo(Plans.bac1, 22)),
        b.classes[1].copy(done = upTo(Plans.bac1, 17)),
        b.classes[2].copy(done = upTo(Plans.bac2, 24)),
        b.classes[3].copy(done = upTo(Plans.bac2, 29)),
    )))
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class ScreenshotTest {
    @get:Rule(order = 0) val data = object : ExternalResource() { override fun before() = sample() }
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private fun shot(name: String) { rule.waitForIdle(); captureScreenRoboImage("build/outputs/roborazzi/$name.png") }

    @Test fun screens() {
        shot("1-overview")
        rule.onNodeWithContentDescription("Menu").performClick()
        shot("2-drawer")
        rule.onNodeWithTag("drawer-2BAC 1").performClick()
        shot("3-class")
        rule.onNodeWithTag("units").performScrollToNode(hasTestTag("unit-4"))
        shot("4-class-scrolled")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = RobolectricDeviceQualifiers.Pixel7 + " +night")
class DarkScreenshotTest {
    @get:Rule(order = 0) val data = object : ExternalResource() { override fun before() = sample() }
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private fun shot(name: String) { rule.waitForIdle(); captureScreenRoboImage("build/outputs/roborazzi/$name.png") }

    @Test fun screens() {
        shot("5-overview-dark")
        rule.onNodeWithTag("overview-1BAC 1").performClick()
        shot("6-class-dark")
    }
}
