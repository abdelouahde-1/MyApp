package com.teacher.lessons.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.teacher.lessons.data.Lesson
import com.teacher.lessons.data.PlanUnit
import com.teacher.lessons.data.SchoolClass
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val dayFormat = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
fun formatDay(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(dayFormat)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClassScreen(c: SchoolClass, vm: LessonsViewModel, onMenu: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var resetting by remember { mutableStateOf(false) }
    // Units the teacher opened or closed; the others follow "current unit is open".
    var toggled by rememberSaveable(c.id) { mutableStateOf(setOf<Int>()) }
    val current = c.currentUnit?.number

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(c.name, fontWeight = FontWeight.Bold)
                        Text(c.plan.level, style = MaterialTheme.typography.labelMedium, color = levelColor(c.planId))
                    }
                },
                navigationIcon = { IconButton(onClick = onMenu) { Icon(Icons.Default.Menu, "Menu") } },
                actions = {
                    Box {
                        IconButton(onClick = { menu = true }, Modifier.testTag("classMenu")) { Icon(Icons.Default.MoreVert, "More") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Rename class") }, onClick = { menu = false; renaming = true })
                            DropdownMenuItem(text = { Text("Reset progress") }, onClick = { menu = false; resetting = true })
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).testTag("units"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Hero(c, onDone = { l -> vm.toggle(c.id, l.id) }) }
            items(c.plan.units, key = { it.number }) { u ->
                val open = (u.number == current) xor (u.number in toggled)
                UnitCard(
                    c, u, open,
                    onToggleOpen = { toggled = if (u.number in toggled) toggled - u.number else toggled + u.number },
                    onLesson = { vm.toggle(c.id, it.id) },
                    onUpTo = { vm.doneUpTo(c.id, it.id) },
                    onUnit = { done -> vm.setUnit(c.id, u, done) },
                )
            }
        }
    }

    if (renaming) RenameDialog(c.name, onDismiss = { renaming = false }) { vm.rename(c.id, it); renaming = false }
    if (resetting) AlertDialog(
        onDismissRequest = { resetting = false },
        title = { Text("Reset ${c.name}?") },
        text = { Text("All ${c.doneCount} lessons marked as done will be unmarked. This can't be undone.") },
        confirmButton = {
            TextButton(onClick = { vm.reset(c.id); resetting = false }) { Text("Reset", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { resetting = false }) { Text("Cancel") } },
    )
}

@Composable
private fun Hero(c: SchoolClass, onDone: (Lesson) -> Unit) {
    val progress by animateFloatAsState(c.fraction, label = "progress")
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(levelBrush(c.planId)).padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.size(84.dp),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.28f),
                    strokeWidth = 8.dp,
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                )
                Text("${(c.fraction * 100).roundToInt()}%", color = Color.White, fontWeight = FontWeight.ExtraBold,
                    style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text("${c.doneCount} of ${c.total} lessons", color = Color.White, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium)
                val unit = c.currentUnit
                Text(
                    if (unit == null) "The whole year plan is done!" else "Unit ${unit.number} · ${unit.title}",
                    color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium,
                )
                val units = c.plan.units.count { c.unitDone(it) == it.lessons.size }
                Text("$units of ${c.plan.units.size} units finished", color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        val next = c.next
        if (next != null) {
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(Color.White.copy(alpha = 0.18f))
                    .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("NEXT LESSON", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold)
                    Text(next.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${next.tag} · p. ${next.page}", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = { onDone(next) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = levelColor(c.planId)),
                    modifier = Modifier.testTag("markNext"),
                ) {
                    Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Done")
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UnitCard(
    c: SchoolClass, u: PlanUnit, open: Boolean,
    onToggleOpen: () -> Unit, onLesson: (Lesson) -> Unit, onUpTo: (Lesson) -> Unit, onUnit: (Boolean) -> Unit,
) {
    val done = c.unitDone(u)
    val complete = done == u.lessons.size
    var menu by remember { mutableStateOf(false) }
    val arrow by animateFloatAsState(if (open) 180f else 0f, label = "arrow")
    Card(
        Modifier.fillMaxWidth().animateContentSize(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)),
    ) {
        Box {
            Row(
                Modifier.fillMaxWidth()
                    .combinedClickable(onClick = onToggleOpen, onLongClick = { menu = true })
                    .testTag("unit-${u.number}")
                    .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(
                        if (complete || done > 0) levelBrush(c.planId)
                        else androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.surfaceVariant)
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (complete) Icon(Icons.Default.Check, "Unit finished", tint = Color.White)
                    else Text("${u.number}", fontWeight = FontWeight.ExtraBold,
                        color = if (done > 0) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Unit ${u.number} · ${u.title}", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("$done / ${u.lessons.size} lessons · from p. ${u.page}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { done.toFloat() / u.lessons.size },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                        color = levelColor(c.planId),
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                        drawStopIndicator = {},
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Unit options") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (!complete) DropdownMenuItem(text = { Text("Mark the whole unit as done") }, onClick = { menu = false; onUnit(true) })
                        if (done > 0) DropdownMenuItem(text = { Text("Unmark the whole unit") }, onClick = { menu = false; onUnit(false) })
                    }
                }
                Icon(Icons.Default.KeyboardArrowDown, if (open) "Close" else "Open", Modifier.rotate(arrow).padding(end = 4.dp))
            }
        }
        if (open) {
            Column(Modifier.padding(bottom = 8.dp)) {
                u.lessons.forEach { l -> LessonRow(c, l, onLesson, onUpTo) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LessonRow(c: SchoolClass, l: Lesson, onLesson: (Lesson) -> Unit, onUpTo: (Lesson) -> Unit) {
    val day = c.done[l.id]
    val isNext = c.next?.id == l.id
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth()
                .background(if (isNext) levelColor(c.planId).copy(alpha = 0.10f) else Color.Transparent)
                .combinedClickable(onClick = { onLesson(l) }, onLongClick = { menu = true })
                .testTag("lesson-${l.id}")
                .padding(start = 6.dp, end = 14.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = day != null, onCheckedChange = { onLesson(l) },
                colors = CheckboxDefaults.colors(checkedColor = levelColor(c.planId)),
            )
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val k = kindColor(l.kind)
                    Text(
                        l.tag, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = k,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(k.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp).weight(1f, fill = false),
                    )
                    if (isNext) {
                        Spacer(Modifier.width(6.dp))
                        Text("NEXT", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold,
                            color = levelColor(c.planId))
                    }
                }
                Text(
                    l.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (day != null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (day != null) TextDecoration.LineThrough else null,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text("p. ${l.page}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (day != null) Text(formatDay(day), style = MaterialTheme.typography.labelSmall, color = levelColor(c.planId),
                    fontWeight = FontWeight.SemiBold)
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Mark all up to here as done") }, onClick = { menu = false; onUpTo(l) })
            DropdownMenuItem(text = { Text(if (day != null) "Mark as not done" else "Mark as done") }, onClick = { menu = false; onLesson(l) })
        }
    }
}

@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename class") },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Class name") }) },
        confirmButton = { TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
