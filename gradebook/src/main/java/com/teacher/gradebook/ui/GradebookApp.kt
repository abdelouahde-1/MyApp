package com.teacher.gradebook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.teacher.gradebook.R
import com.teacher.gradebook.data.Gradebook
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val MARKS = "marks"
private const val LESSONS = "lessons"

@Composable
fun GradebookApp(vm: GradebookViewModel = viewModel()) {
    val book by vm.book.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableStateOf(MARKS) }
    var openClassId by rememberSaveable { mutableStateOf<String?>(null) }
    var lessonClassId by rememberSaveable { mutableStateOf<String?>(null) }
    // The chosen exam stays the same when you move between classes.
    var examId by rememberSaveable { mutableStateOf("") }
    val exam = book.exams.firstOrNull { it.id == examId } ?: book.exams.first()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val openMenu: () -> Unit = { scope.launch { drawer.open() } }

    val open = book.classes.firstOrNull { it.id == openClassId }
    val lessonClass = book.classes.firstOrNull { it.id == lessonClassId && it.planId != null }

    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    BackHandler(enabled = !drawer.isOpen && section == MARKS && open != null) { openClassId = null }
    BackHandler(enabled = !drawer.isOpen && section == LESSONS) {
        if (lessonClass != null) lessonClassId = null else section = MARKS
    }

    fun go(newSection: String, classId: String?) {
        section = newSection
        if (newSection == MARKS) openClassId = classId else lessonClassId = classId
        scope.launch { drawer.close() }
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        // Swiping in the marks of a class would fight with the mark fields, so the drawer opens from the menu buttons there.
        gesturesEnabled = drawer.isOpen || section == LESSONS || open == null,
        drawerContent = {
            // While closed, keep the menu out of reach of screen readers (and tests).
            val hidden = drawer.currentValue == DrawerValue.Closed && !drawer.isAnimationRunning
            Drawer(book, section, open?.id, lessonClass?.id, ::go, if (hidden) Modifier.clearAndSetSemantics {} else Modifier)
        },
    ) {
        AppBackground {
            AnimatedContent(
                targetState = if (section == MARKS) "m:" + (open?.id ?: "") else "l:" + (lessonClass?.id ?: ""),
                transitionSpec = {
                    if (targetState.length > initialState.length && targetState[0] == initialState[0])
                        (slideInHorizontally { it / 3 } + fadeIn()) togetherWith fadeOut()
                    else fadeIn() togetherWith fadeOut()
                },
                label = "screen",
            ) { key ->
                val id = key.substring(2)
                val cls = book.classes.firstOrNull { it.id == id }
                when {
                    key.startsWith("l:") && cls != null -> LessonsClassScreen(cls, vm, onMenu = openMenu)
                    key.startsWith("l:") -> LessonsOverview(book, vm, onMenu = openMenu, onOpen = { lessonClassId = it })
                    cls != null -> ClassScreen(cls, book.exams, exam, onExamChange = { examId = it }, vm, onBack = { openClassId = null })
                    else -> ClassesScreen(book, exam, vm, onOpen = { openClassId = it }, onMenu = openMenu)
                }
            }
        }
    }
}

@Composable
private fun Drawer(book: Gradebook, section: String, marksClass: String?, lessonClass: String?, go: (String, String?) -> Unit, modifier: Modifier) {
    ModalDrawerSheet(modifier.width(304.dp)) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(Modifier.padding(start = 20.dp, top = 24.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(LogoBrush), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_launcher_foreground), null, tint = Color.Unspecified, modifier = Modifier.size(66.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Marks", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                    Text("Marks and lesson progress", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Heading("MARKS", MaterialTheme.colorScheme.primary)
            NavigationDrawerItem(
                label = { Text("All classes") },
                icon = { Icon(Icons.Default.Edit, null) },
                selected = section == MARKS && marksClass == null,
                onClick = { go(MARKS, null) },
                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding).testTag("drawer-marks"),
            )
            book.classes.forEach { c ->
                NavigationDrawerItem(
                    label = { Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    icon = { Box(Modifier.size(14.dp).clip(CircleShape).background(classBrush(c.colorIndex))) },
                    selected = section == MARKS && marksClass == c.id,
                    onClick = { go(MARKS, c.id) },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding).testTag("drawer-marks-${c.name}"),
                )
            }
            Heading("LESSONS", levelColor("bac1"))
            NavigationDrawerItem(
                label = { Text("Lesson progress") },
                icon = { Icon(Icons.Default.DateRange, null) },
                selected = section == LESSONS && lessonClass == null,
                onClick = { go(LESSONS, null) },
                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding).testTag("drawer-lessons"),
            )
            book.classes.filter { it.planId != null }.sortedBy { it.planId }.forEach { c ->
                NavigationDrawerItem(
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(levelName(c.planId), style = MaterialTheme.typography.labelSmall, color = levelColor(c.planId))
                            }
                            Text("${(c.lessonFraction * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    icon = { Box(Modifier.size(14.dp).clip(CircleShape).background(levelBrush(c.planId))) },
                    selected = section == LESSONS && lessonClass == c.id,
                    onClick = { go(LESSONS, c.id) },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding).testTag("drawer-lessons-${c.name}"),
                )
            }
            Spacer(Modifier.size(24.dp))
        }
    }
}

@Composable
private fun Heading(text: String, color: Color) = Text(
    text, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.Bold,
    modifier = Modifier.padding(start = 28.dp, top = 16.dp, bottom = 6.dp),
)
