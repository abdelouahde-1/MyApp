package com.teacher.gradebook.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Menu
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import com.teacher.gradebook.R
import com.teacher.gradebook.data.Classroom
import com.teacher.gradebook.data.Exam
import com.teacher.gradebook.data.Gradebook
import com.teacher.gradebook.data.formatMark

@Composable
fun ClassesScreen(book: Gradebook, exam: Exam, vm: GradebookViewModel, onOpen: (String) -> Unit, onMenu: () -> Unit = {}) {
    var planning by remember { mutableStateOf<Classroom?>(null) }
    var renaming by remember { mutableStateOf<Classroom?>(null) }
    var styling by remember { mutableStateOf<Classroom?>(null) }
    var deleting by remember { mutableStateOf<Classroom?>(null) }
    var adding by remember { mutableStateOf(false) }
    val students = book.classes.sumOf { it.students.size }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp, end = 20.dp,
            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp,
            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            IconButton(onClick = onMenu, Modifier.padding(start = 0.dp).offset(x = (-12).dp)) {
                Icon(Icons.Default.Menu, "Menu")
            }
        }
        item {
            Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(LogoBrush),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_launcher_foreground), null, tint = Color.Unspecified, modifier = Modifier.size(84.dp))
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        "Marks",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        "${book.classes.size} classes · $students students",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        itemsIndexed(book.classes, key = { _, c -> c.id }) { i, c ->
            ClassCard(
                c, exam, book.exams,
                modifier = Modifier.animateItem(),
                canMoveUp = i > 0,
                canMoveDown = i < book.classes.lastIndex,
                onClick = { onOpen(c.id) },
                onRename = { renaming = c },
                onMove = { vm.moveClass(c.id, it) },
                onStyle = { styling = c },
                onPlan = { planning = c },
                onDelete = { deleting = c },
            )
        }
        item {
            Text(
                "Tip: press and hold a class to move it, change its style or year plan, or delete it. Open ☰ for lesson progress.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
        item {
            OutlinedButton(
                onClick = { adding = true },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.width(8.dp))
                Text("Add a class")
            }
        }
    }

    renaming?.let { c ->
        NameDialog(
            title = "Rename class",
            label = "Class name",
            initial = c.name,
            confirm = "Save",
            onDismiss = { renaming = null },
            onConfirm = { vm.renameClass(c.id, it); renaming = null },
        )
    }
    planning?.let { c -> PlanDialog(c, onDismiss = { planning = null }) { vm.setPlan(c.id, it); planning = null } }
    styling?.let { c ->
        StyleDialog(c, onDismiss = { styling = null }, onSave = { color, pattern -> vm.setClassStyle(c.id, color, pattern); styling = null })
    }
    deleting?.let { c ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${c.name}?") },
            text = { Text("This removes the class, its ${c.students.size} students and all their marks.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteClass(c.id); deleting = null }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
    if (adding) {
        NameDialog(
            title = "New class",
            label = "Class name",
            initial = "",
            confirm = "Add",
            onDismiss = { adding = false },
            onConfirm = { vm.addClass(it); adding = false },
        )
    }
}

val LogoBrush = Brush.linearGradient(listOf(Color(0xFF4F46E5), Color(0xFF9333EA), Color(0xFFEC4899)))

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClassCard(
    c: Classroom,
    exam: Exam,
    exams: List<Exam>,
    modifier: Modifier,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onMove: (Int) -> Unit,
    onStyle: () -> Unit,
    onPlan: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val measurer = rememberTextMeasurer()
    Box(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .classStyle(c.colorIndex, Pattern.of(c.pattern), measurer)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
                    onLongClickLabel = "Class options",
                )
                .testTag("class-${c.name}")
                .padding(20.dp),
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        c.name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onRename) {
                        Icon(Icons.Default.Edit, contentDescription = "Rename ${c.name}", tint = Color.White)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Person, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (c.students.size == 1) "1 student" else "${c.students.size} students",
                        color = Color.White.copy(alpha = 0.9f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatPill(exam.short, c.average(exam.id), Modifier.weight(1.4f, fill = false))
                    StatPill("S1 avg", c.semesterAverage(exams, 1))
                    StatPill("S2 avg", c.semesterAverage(exams, 2))
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, offset = DpOffset(16.dp, (-24).dp)) {
            DropdownMenuItem(
                text = { Text("Move up") },
                leadingIcon = { Icon(Icons.Default.KeyboardArrowUp, null) },
                enabled = canMoveUp,
                onClick = { menu = false; onMove(-1) },
            )
            DropdownMenuItem(
                text = { Text("Move down") },
                leadingIcon = { Icon(Icons.Default.KeyboardArrowDown, null) },
                enabled = canMoveDown,
                onClick = { menu = false; onMove(1) },
            )
            DropdownMenuItem(
                text = { Text("Change style") },
                leadingIcon = { Icon(Icons.Default.Star, null) },
                onClick = { menu = false; onStyle() },
            )
            DropdownMenuItem(
                text = { Text("Year plan: " + levelName(c.planId)) },
                leadingIcon = { Icon(Icons.Default.DateRange, null) },
                onClick = { menu = false; onPlan() },
            )
            DropdownMenuItem(
                text = { Text("Rename") },
                leadingIcon = { Icon(Icons.Default.Edit, null) },
                onClick = { menu = false; onRename() },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Delete class", color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                onClick = { menu = false; onDelete() },
            )
        }
    }
}

/** Pick the card's colour and pattern (doodles, wallpapers), with a live preview. */
@Composable
private fun StyleDialog(c: Classroom, onDismiss: () -> Unit, onSave: (Int, String) -> Unit) {
    var color by remember { mutableStateOf(c.colorIndex.mod(CLASS_COLOURS)) }
    var pattern by remember { mutableStateOf(Pattern.of(c.pattern)) }
    val measurer = rememberTextMeasurer()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Style of ${c.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Box(
                    Modifier.fillMaxWidth().height(96.dp).clip(MaterialTheme.shapes.large)
                        .classStyle(color, pattern, measurer).padding(16.dp),
                ) {
                    Text(c.name, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                }
                Spacer(Modifier.height(16.dp))
                Text("Colour", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                (0 until CLASS_COLOURS).chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                        row.forEach { i ->
                            Box(
                                Modifier.size(44.dp).clip(CircleShape).background(classBrush(i))
                                    .border(if (i == color) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    .clickable { color = i }
                                    .testTag("colour-$i"),
                                contentAlignment = Alignment.Center,
                            ) { if (i == color) Icon(Icons.Default.Check, null, tint = Color.White) }
                        }
                    }
                }
                Pattern.entries.groupBy { it.group }.forEach { (group, patterns) ->
                    Spacer(Modifier.height(8.dp))
                    Text(group, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    patterns.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                            row.forEach { p ->
                                Box(
                                    Modifier.weight(1f).height(64.dp).clip(MaterialTheme.shapes.medium)
                                        .classStyle(color, p, measurer)
                                        .border(
                                            if (p == pattern) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, MaterialTheme.shapes.medium,
                                        )
                                        .clickable { pattern = p }
                                        .testTag("pattern-${p.id}")
                                        .padding(8.dp),
                                    contentAlignment = Alignment.BottomStart,
                                ) {
                                    Text(p.label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(color, pattern.id) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun StatPill(label: String, value: Double?, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.18f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (value == null) "—" else formatMark(value),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
        )
    }
}

/** A small dialog with one text field (class name, student name…). */
@Composable
fun NameDialog(
    title: String,
    label: String,
    initial: String,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Coloured circle with a person's initials. */
@Composable
fun Initials(name: String, color: Color, modifier: Modifier = Modifier) {
    // For Arabic names, skip the article "ال" (العلوي → ع).
    val initials = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2)
        .joinToString("") { w -> (if (w.startsWith("ال") && w.length > 3) w[2] else w.first()).uppercase() }
    Box(
        modifier.size(40.dp).clip(CircleShape).background(color.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(initials, color = color, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}
