package com.teacher.gradebook.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.teacher.gradebook.data.Classroom
import com.teacher.gradebook.data.Lesson
import com.teacher.gradebook.data.LessonStatus
import com.teacher.gradebook.data.formatHours
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val longDay = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)
private const val DAY_MS = 86_400_000L

/** Status, date and time spent for one lesson. */
@Composable
fun LessonDialog(
    c: Classroom, lesson: Lesson, today: Long,
    onDismiss: () -> Unit, onSave: (LessonStatus, Long, Double) -> Unit,
) {
    var status by remember { mutableStateOf(c.status(lesson.id)) }
    var day by remember { mutableStateOf(c.dayOf(lesson.id) ?: today) }
    var hours by remember { mutableStateOf(c.hours[lesson.id] ?: 0.0) }
    val level = levelColor(c.planId)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(lesson.title, fontWeight = FontWeight.Bold)
                val unit = c.yearPlan?.unitOf(lesson.id)
                Text(
                    "${lesson.tag} · p. ${lesson.page}" + (unit?.let { " · Unit ${it.number}" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium, color = kindColor(lesson.kind),
                )
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                LessonStatus.entries.forEach { s ->
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                            .background(if (s == status) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                            .selectable(selected = s == status, role = Role.RadioButton) { status = s }
                            .testTag("option-${s.name}")
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusIcon(s, level)
                        Spacer(Modifier.width(14.dp))
                        Text(s.label, fontWeight = if (s == status) FontWeight.Bold else null)
                    }
                }
                if (status != LessonStatus.NOT_STARTED) {
                    Spacer(Modifier.height(14.dp))
                    Text(if (status == LessonStatus.TAUGHT) "Taught on" else "Started on", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    DateButton(day, today, onPick = { day = it })
                }
                Spacer(Modifier.height(14.dp))
                Text("Time spent", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                HoursPicker(hours, onChange = { hours = it })
            }
        },
        confirmButton = { TextButton(onClick = { onSave(status, day, hours) }, Modifier.testTag("saveLesson")) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The date and time spent for many selected lessons at once. */
@Composable
fun BulkDialog(
    count: Int, status: LessonStatus, today: Long,
    onDismiss: () -> Unit, onSave: (Long, Double?) -> Unit,
) {
    var day by remember { mutableStateOf(today) }
    var setHours by remember { mutableStateOf(false) }
    var hours by remember { mutableStateOf(1.0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mark $count lessons as ${status.label.lowercase()}") },
        text = {
            Column {
                Text(if (status == LessonStatus.TAUGHT) "Taught on" else "Started on", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                DateButton(day, today, onPick = { day = it })
                Spacer(Modifier.height(16.dp))
                Text("Time spent on each lesson", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !setHours, onClick = { setHours = false }, label = { Text("Keep as it is") },
                        modifier = Modifier.testTag("keepHours"))
                    FilterChip(selected = setHours, onClick = { setHours = true }, label = { Text("Set hours") },
                        modifier = Modifier.testTag("setHours"))
                }
                if (setHours) {
                    Spacer(Modifier.height(8.dp))
                    HoursPicker(hours, onChange = { hours = it })
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Lessons taught on different days? Change their dates one by one afterwards by tapping them.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(day, if (setHours) hours else null) }, Modifier.testTag("bulkSave")) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Shows a day; tapping it opens a calendar (days after today can't be picked). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateButton(day: Long, today: Long, onPick: (Long) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, Modifier.fillMaxWidth().testTag("pickDate")) {
        Icon(Icons.Default.DateRange, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            LocalDate.ofEpochDay(day).format(longDay) + when (day) { today -> " (today)"; today - 1 -> " (yesterday)"; else -> "" },
            modifier = Modifier.weight(1f),
        )
    }
    if (open) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = day * DAY_MS,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis / DAY_MS <= today
            },
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(
                    onClick = { state.selectedDateMillis?.let { onPick(it / DAY_MS) }; open = false },
                    modifier = Modifier.testTag("dateOk"),
                ) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        ) { DatePicker(state, showModeToggle = true) }
    }
}

/** − 2 h + with quick picks; half an hour at a time. */
@Composable
fun HoursPicker(hours: Double, onChange: (Double) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(onClick = { onChange((hours - 0.5).coerceAtLeast(0.0)) }, enabled = hours > 0, modifier = Modifier.testTag("hoursMinus")) {
                Text("−", style = MaterialTheme.typography.titleLarge)
            }
            Text(
                if (hours == 0.0) "Not set" else formatHours(hours),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).testTag("hoursValue"),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            FilledTonalIconButton(onClick = { onChange((hours + 0.5).coerceAtMost(40.0)) }, modifier = Modifier.testTag("hoursPlus")) {
                Icon(Icons.Default.Add, "Half an hour more")
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1.0, 2.0, 3.0, 4.0).forEach { h ->
                FilterChip(
                    selected = hours == h, onClick = { onChange(h) },
                    label = { Text(formatHours(h)) },
                    modifier = Modifier.testTag("hours-${h.toInt()}"),
                    shape = RoundedCornerShape(50),
                )
            }
        }
    }
}

/** A small pill with the hours, for lists. */
@Composable
fun HoursPill(hours: Double, color: androidx.compose.ui.graphics.Color) {
    Text(
        formatHours(hours), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = color,
        modifier = Modifier.clip(CircleShape).background(color.copy(alpha = 0.12f)).padding(horizontal = 6.dp, vertical = 1.dp),
    )
}
