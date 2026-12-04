package com.teacher.gradebook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.teacher.gradebook.data.Classroom
import com.teacher.gradebook.data.Gradebook
import com.teacher.gradebook.data.Lesson
import com.teacher.gradebook.data.LessonStatus
import com.teacher.gradebook.data.PlanUnit
import com.teacher.gradebook.data.Plans
import com.teacher.gradebook.data.formatHours
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val dayFormat = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
fun formatDay(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(dayFormat)

fun levelName(planId: String?) = when (planId) { "bac1" -> "1st Bac"; "bac2" -> "2nd Bac"; else -> "No year plan" }

// ---------------------------------------------------------------- Overview

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LessonsOverview(book: Gradebook, vm: GradebookViewModel, onMenu: () -> Unit, onOpen: (String) -> Unit) {
    var choosing by remember { mutableStateOf<Classroom?>(null) }
    val withPlan = book.classes.filter { it.planId != null }
    val without = book.classes.filter { it.planId == null }
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { IconButton(onClick = onMenu) { Icon(Icons.Default.Menu, "Menu") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(Modifier.padding(bottom = 4.dp)) {
                    Text("Lessons", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground)
                    val taught = withPlan.sumOf { c -> c.taughtCount(c.yearPlan!!.lessons) }
                    val total = withPlan.sumOf { it.yearPlan!!.lessons.size }
                    Text(
                        if (withPlan.isEmpty()) "Choose a year plan for your classes to follow their progress."
                        else "$taught of $total lessons taught",
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            withPlan.groupBy { it.planId }.toSortedMap(compareBy { it }).forEach { (planId, classes) ->
                item(key = "h-$planId") {
                    Text(levelName(planId), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                        color = levelColor(planId), modifier = Modifier.padding(top = 6.dp))
                }
                items(classes, key = { it.id }) { c -> OverviewCard(c, onClick = { onOpen(c.id) }) }
            }
            if (without.isNotEmpty()) {
                item(key = "h-none") {
                    Text("Classes without a year plan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
                items(without, key = { it.id }) { c ->
                    Card(
                        Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)),
                    ) {
                        Row(Modifier.padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(c.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            FilledTonalButton(onClick = { choosing = c }, Modifier.testTag("choosePlan-${c.name}")) { Text("Choose a plan") }
                        }
                    }
                }
            }
        }
    }
    choosing?.let { c -> PlanDialog(c, onDismiss = { choosing = null }) { vm.setPlan(c.id, it); choosing = null } }
}

@Composable
private fun OverviewCard(c: Classroom, onClick: () -> Unit) {
    val plan = c.yearPlan!!
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(levelBrush(c.planId))
            .clickable(onClick = onClick).testTag("overview-${c.name}").padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${(c.lessonFraction * 100).roundToInt()}%", style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold, color = Color.White)
        }
        Spacer(Modifier.height(10.dp))
        TwoPartBar(
            taught = c.lessonFraction,
            ongoing = c.ongoingCount(plan.lessons).toFloat() / plan.lessons.size,
            color = Color.White, ongoingColor = Color.White.copy(alpha = 0.55f), track = Color.White.copy(alpha = 0.25f),
            height = 8.dp,
        )
        Spacer(Modifier.height(10.dp))
        val next = c.nextLesson
        val unit = c.currentUnit
        Text(
            if (next == null || unit == null) "Year plan finished 🎉" else "Unit ${unit.number} · ${unit.title}",
            color = Color.White, fontWeight = FontWeight.SemiBold,
        )
        if (next != null) {
            Text("Next: ${next.tag} · ${next.title} (p. ${next.page})", color = Color.White.copy(alpha = 0.9f),
                style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val ongoing = c.ongoingCount(plan.lessons)
        Text(
            "${c.taughtCount(plan.lessons)} of ${plan.lessons.size} taught" + (if (ongoing > 0) " · $ongoing in progress" else "") +
                c.hoursOf(plan.lessons).let { if (it > 0) " · " + formatHours(it) else "" },
            color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** Pick 1st Bac, 2nd Bac or no year plan for a class. */
@Composable
fun PlanDialog(c: Classroom, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val current = c.planId ?: "none"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Year plan for ${c.name}") },
        text = {
            Column {
                listOf("bac1" to "1st Bac (yellow book)", "bac2" to "2nd Bac (blue book)", "none" to "No year plan").forEach { (id, label) ->
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                            .selectable(selected = current == id, role = Role.RadioButton) { onPick(id) }
                            .testTag("plan-$id").padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = current == id, onClick = null)
                        Spacer(Modifier.width(10.dp))
                        Text(label)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Changing the plan keeps the progress saved for each book.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

// ---------------------------------------------------------------- One class

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LessonsClassScreen(c: Classroom, vm: GradebookViewModel, onMenu: () -> Unit) {
    val plan = c.yearPlan ?: return
    var menu by remember { mutableStateOf(false) }
    var choosingPlan by remember { mutableStateOf(false) }
    var resetting by remember { mutableStateOf(false) }
    var selected by remember(c.id) { mutableStateOf(setOf<String>()) }
    var selectMenu by remember { mutableStateOf(false) }
    val selecting = selected.isNotEmpty()
    // Units the teacher opened or closed; the others follow "the current unit is open".
    var toggled by rememberSaveable(c.id) { mutableStateOf(listOf<Int>()) }
    val current = c.currentUnit?.number
    val haptics = LocalHapticFeedback.current

    BackHandler(enabled = selecting) { selected = emptySet() }

    var editing by remember { mutableStateOf<Lesson?>(null) }
    var bulk by remember { mutableStateOf<LessonStatus?>(null) }
    fun apply(status: LessonStatus) {
        if (status == LessonStatus.NOT_STARTED) { vm.setLessons(c.id, selected, status); selected = emptySet() }
        else bulk = status
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            if (selecting) {
                TopAppBar(
                    title = { Text("${selected.size} selected", fontWeight = FontWeight.Bold) },
                    navigationIcon = { IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Default.Close, "Cancel selection") } },
                    actions = {
                        Box {
                            IconButton(onClick = { selectMenu = true }, Modifier.testTag("selectMenu")) { Icon(Icons.Default.MoreVert, "Select more") }
                            DropdownMenu(expanded = selectMenu, onDismissRequest = { selectMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Select everything before too") },
                                    onClick = {
                                        selectMenu = false
                                        val last = plan.lessons.indexOfLast { it.id in selected }
                                        selected = selected + plan.lessons.take(last + 1).map { it.id }
                                    },
                                )
                                DropdownMenuItem(text = { Text("Select the whole year") },
                                    onClick = { selectMenu = false; selected = plan.lessons.map { it.id }.toSet() })
                                DropdownMenuItem(text = { Text("Select none") }, onClick = { selectMenu = false; selected = emptySet() })
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text(c.name, fontWeight = FontWeight.Bold)
                            Text(levelName(c.planId), style = MaterialTheme.typography.labelMedium, color = levelColor(c.planId))
                        }
                    },
                    navigationIcon = { IconButton(onClick = onMenu) { Icon(Icons.Default.Menu, "Menu") } },
                    actions = {
                        Box {
                            IconButton(onClick = { menu = true }, Modifier.testTag("lessonsMenu")) { Icon(Icons.Default.MoreVert, "More") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("Select lessons") },
                                    onClick = { menu = false; selected = setOfNotNull(c.nextLesson?.id ?: plan.lessons.last().id) })
                                DropdownMenuItem(text = { Text("Change year plan") }, onClick = { menu = false; choosingPlan = true })
                                HorizontalDivider()
                                DropdownMenuItem(text = { Text("Reset progress", color = MaterialTheme.colorScheme.error) },
                                    onClick = { menu = false; resetting = true })
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                )
            }
        },
        bottomBar = {
            AnimatedVisibility(selecting, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
                    Column(Modifier.padding(WindowInsets.navigationBars.asPaddingValues()).padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text("Mark the ${selected.size} selected lessons as:", style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { apply(LessonStatus.NOT_STARTED) }, Modifier.weight(1f).testTag("apply-NOT_STARTED"),
                                contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Not started", maxLines = 1) }
                            Button(onClick = { apply(LessonStatus.IN_PROGRESS) }, Modifier.weight(1f).testTag("apply-IN_PROGRESS"),
                                colors = ButtonDefaults.buttonColors(containerColor = OngoingColor),
                                contentPadding = PaddingValues(horizontal = 6.dp)) { Text("In progress", maxLines = 1) }
                            Button(onClick = { apply(LessonStatus.TAUGHT) }, Modifier.weight(1f).testTag("apply-TAUGHT"),
                                colors = ButtonDefaults.buttonColors(containerColor = levelColor(c.planId)),
                                contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Taught", maxLines = 1) }
                        }
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).testTag("units"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                if (selecting) SelectionHint() else Hero(c, onSet = { l, s -> vm.setLessons(c.id, listOf(l.id), s) })
            }
            items(plan.units, key = { it.number }) { u ->
                val open = (u.number == current) xor (u.number in toggled)
                UnitCard(
                    c, u, open, selected, selecting,
                    onToggleOpen = { toggled = if (u.number in toggled) toggled - u.number else toggled + u.number },
                    onSelect = { ids, on ->
                        if (!selecting) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        selected = if (on) selected + ids else selected - ids.toSet()
                    },
                    onSet = { l, s -> vm.setLessons(c.id, listOf(l.id), s) },
                    onOpen = { editing = it },
                )
            }
        }
    }

    editing?.let { l ->
        LessonDialog(c, l, vm.today(), onDismiss = { editing = null }) { status, day, hours ->
            vm.setLessonDetails(c.id, listOf(l.id), status, day, hours); editing = null
        }
    }
    bulk?.let { status ->
        BulkDialog(selected.size, status, vm.today(), onDismiss = { bulk = null }) { day, hours ->
            vm.setLessonDetails(c.id, selected, status, day, hours); bulk = null; selected = emptySet()
        }
    }
    if (choosingPlan) PlanDialog(c, onDismiss = { choosingPlan = false }) { vm.setPlan(c.id, it); choosingPlan = false }
    if (resetting) AlertDialog(
        onDismissRequest = { resetting = false },
        title = { Text("Reset ${c.name}?") },
        text = { Text("Every lesson goes back to \"Not started\". This can't be undone.") },
        confirmButton = {
            TextButton(onClick = { vm.resetLessons(c.id); resetting = false }) { Text("Reset", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { resetting = false }) { Text("Cancel") } },
    )
}

@Composable
private fun SelectionHint() {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)),
    ) {
        Text(
            "Tap lessons to add or remove them. Tap a unit's box to pick the whole unit. " +
                "⋮ → \"Select everything before too\" picks all the lessons since the start of the year.",
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(14.dp),
        )
    }
}

@Composable
private fun Hero(c: Classroom, onSet: (Lesson, LessonStatus) -> Unit) {
    val plan = c.yearPlan!!
    val progress by animateFloatAsState(c.lessonFraction, label = "progress")
    val taught = c.taughtCount(plan.lessons)
    val ongoing = plan.lessons.filter { c.status(it.id) == LessonStatus.IN_PROGRESS }
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(levelBrush(c.planId)).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { progress }, modifier = Modifier.size(84.dp), color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.28f), strokeWidth = 8.dp, strokeCap = StrokeCap.Round, gapSize = 0.dp,
                )
                Text("${(c.lessonFraction * 100).roundToInt()}%", color = Color.White, fontWeight = FontWeight.ExtraBold,
                    style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text("$taught of ${plan.lessons.size} lessons taught", color = Color.White, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium)
                val unit = c.currentUnit
                Text(if (unit == null) "The whole year plan is done!" else "Unit ${unit.number} · ${unit.title}",
                    color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium)
                val extra = listOfNotNull(
                    ongoing.size.takeIf { it > 0 }?.let { "$it in progress" },
                    c.hoursOf(plan.lessons).takeIf { it > 0 }?.let { formatHours(it) + " spent" },
                )
                if (extra.isNotEmpty()) Text(extra.joinToString(" · "), color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            }
        }
        val next = c.nextLesson
        if (next != null) {
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(Color.White.copy(alpha = 0.18f))
                    .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(if (c.status(next.id) == LessonStatus.IN_PROGRESS) "IN PROGRESS" else "NEXT LESSON",
                        color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    Text(next.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${next.tag} · p. ${next.page}", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                }
                if (c.status(next.id) == LessonStatus.NOT_STARTED) {
                    IconButton(onClick = { onSet(next, LessonStatus.IN_PROGRESS) }, Modifier.testTag("startNext")) {
                        Icon(Icons.Default.PlayArrow, "Start it", tint = Color.White)
                    }
                }
                Button(
                    onClick = { onSet(next, LessonStatus.TAUGHT) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = levelColor(c.planId)),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier.testTag("markNext"),
                ) {
                    Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Taught")
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UnitCard(
    c: Classroom, u: PlanUnit, open: Boolean, selected: Set<String>, selecting: Boolean,
    onToggleOpen: () -> Unit, onSelect: (List<String>, Boolean) -> Unit, onSet: (Lesson, LessonStatus) -> Unit,
    onOpen: (Lesson) -> Unit,
) {
    val taught = c.taughtCount(u.lessons)
    val ongoing = c.ongoingCount(u.lessons)
    val complete = taught == u.lessons.size
    val ids = u.lessons.map { it.id }
    val picked = ids.count { it in selected }
    val arrow by animateFloatAsState(if (open || selecting && picked > 0) 180f else 0f, label = "arrow")
    val showLessons = open || (selecting && picked > 0)
    Card(
        Modifier.fillMaxWidth().animateContentSize(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .combinedClickable(
                    onClick = { if (selecting) onSelect(ids, picked < ids.size) else onToggleOpen() },
                    onLongClick = { onSelect(ids, true) },
                    onLongClickLabel = "Select the whole unit",
                )
                .testTag("unit-${u.number}")
                .padding(start = if (selecting) 4.dp else 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selecting) {
                TriStateCheckbox(
                    state = when (picked) { 0 -> ToggleableState.Off; ids.size -> ToggleableState.On; else -> ToggleableState.Indeterminate },
                    onClick = { onSelect(ids, picked < ids.size) },
                    modifier = Modifier.testTag("selectUnit-${u.number}"),
                )
            } else {
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(
                        if (taught + ongoing > 0) levelBrush(c.planId) else SolidColor(MaterialTheme.colorScheme.surfaceVariant)
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (complete) Icon(Icons.Default.Check, "Unit finished", tint = Color.White)
                    else Text("${u.number}", fontWeight = FontWeight.ExtraBold,
                        color = if (taught + ongoing > 0) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("Unit ${u.number} · ${u.title}", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "$taught / ${u.lessons.size} taught" + (if (ongoing > 0) " · $ongoing in progress" else "") +
                        c.hoursOf(u.lessons).let { if (it > 0) " · " + formatHours(it) else "" } + " · p. ${u.page}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                TwoPartBar(
                    taught = taught.toFloat() / u.lessons.size, ongoing = ongoing.toFloat() / u.lessons.size,
                    color = levelColor(c.planId), ongoingColor = OngoingColor, track = MaterialTheme.colorScheme.surfaceVariant, height = 5.dp,
                )
            }
            IconButton(onClick = onToggleOpen) {
                Icon(Icons.Default.KeyboardArrowDown, if (showLessons) "Close unit" else "Open unit", Modifier.rotate(arrow))
            }
        }
        if (showLessons) {
            Column(Modifier.padding(bottom = 8.dp)) {
                u.lessons.forEach { l ->
                    LessonRow(c, l, selecting, l.id in selected,
                        onSelect = { on -> onSelect(listOf(l.id), on) }, onSet = { onSet(l, it) }, onOpen = { onOpen(l) })
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LessonRow(
    c: Classroom, l: Lesson, selecting: Boolean, isSelected: Boolean,
    onSelect: (Boolean) -> Unit, onSet: (LessonStatus) -> Unit, onOpen: () -> Unit,
) {
    val status = c.status(l.id)
    val isNext = c.nextLesson?.id == l.id
    val level = levelColor(c.planId)
    Box {
        Row(
            Modifier.fillMaxWidth()
                .background(
                    when {
                        isSelected -> MaterialTheme.colorScheme.secondaryContainer
                        isNext && !selecting -> level.copy(alpha = 0.10f)
                        else -> Color.Transparent
                    }
                )
                .combinedClickable(
                    onClick = { if (selecting) onSelect(!isSelected) else onOpen() },
                    onLongClick = { onSelect(true) },
                    onLongClickLabel = "Select",
                )
                .testTag("lesson-${l.id}")
                .padding(start = 4.dp, end = 14.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selecting) {
                Checkbox(checked = isSelected, onCheckedChange = { onSelect(it) })
            } else {
                // Tap the circle to move it on: Not started → In progress → Taught → Not started.
                val nextStatus = LessonStatus.entries[(status.ordinal + 1) % LessonStatus.entries.size]
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable { onSet(nextStatus) }
                        .semantics { contentDescription = "${status.label}. Tap for ${nextStatus.label}" }
                        .testTag("status-${l.id}"),
                    contentAlignment = Alignment.Center,
                ) { StatusIcon(status, level) }
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val k = kindColor(l.kind)
                    Text(
                        l.tag, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = k,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(k.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp).weight(1f, fill = false),
                    )
                    if (isNext && status == LessonStatus.NOT_STARTED) {
                        Spacer(Modifier.width(6.dp))
                        Text("NEXT", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = level)
                    }
                }
                Text(
                    l.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (status == LessonStatus.TAUGHT) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (status == LessonStatus.TAUGHT) TextDecoration.LineThrough else null,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text("p. ${l.page}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                when (status) {
                    LessonStatus.TAUGHT -> Text(formatDay(c.taught.getValue(l.id)), style = MaterialTheme.typography.labelSmall,
                        color = level, fontWeight = FontWeight.SemiBold)
                    LessonStatus.IN_PROGRESS -> Text("Since " + formatDay(c.ongoing.getValue(l.id)), style = MaterialTheme.typography.labelSmall,
                        color = OngoingColor, fontWeight = FontWeight.SemiBold)
                    LessonStatus.NOT_STARTED -> {}
                }
                c.hours[l.id]?.let { HoursPill(it, if (status == LessonStatus.IN_PROGRESS) OngoingColor else level) }
            }
        }
    }
}

/** Empty circle, half-filled orange circle, or a filled circle with a tick. */
@Composable
fun StatusIcon(status: LessonStatus, level: Color, size: Dp = 24.dp) {
    val ring = MaterialTheme.colorScheme.outline
    Box(contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = 2.2.dp.toPx()
            val r = this.size.minDimension / 2 - w / 2
            when (status) {
                LessonStatus.NOT_STARTED -> drawCircle(ring, r, style = Stroke(w))
                LessonStatus.IN_PROGRESS -> {
                    drawCircle(OngoingColor, r, style = Stroke(w))
                    drawArc(OngoingColor, -90f, 180f, useCenter = true,
                        topLeft = Offset(w * 1.6f, w * 1.6f), size = Size(this.size.width - w * 3.2f, this.size.height - w * 3.2f))
                }
                LessonStatus.TAUGHT -> drawCircle(level, this.size.minDimension / 2)
            }
        }
        if (status == LessonStatus.TAUGHT) Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(size * 0.7f))
    }
}

/** A progress bar with a second part (lessons in progress) after the first (lessons taught). */
@Composable
fun TwoPartBar(taught: Float, ongoing: Float, color: Color, ongoingColor: Color, track: Color, height: Dp) {
    Canvas(Modifier.fillMaxWidth().height(height).clip(CircleShape)) {
        drawRect(track)
        drawRect(ongoingColor, size = Size(size.width * (taught + ongoing).coerceAtMost(1f), size.height))
        drawRect(color, size = Size(size.width * taught, size.height))
    }
}

/** Every plan id a class could have, for the drawer. */
val PLAN_IDS = Plans.all.map { it.id }
