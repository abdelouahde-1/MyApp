package com.teacher.gradebook.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.teacher.gradebook.data.Classroom
import com.teacher.gradebook.data.Exams
import com.teacher.gradebook.data.MarkInput
import com.teacher.gradebook.data.PASS_MARK
import com.teacher.gradebook.data.Student
import com.teacher.gradebook.data.formatMark
import com.teacher.gradebook.data.parseMark
import com.teacher.gradebook.data.toCsv

private enum class Sort(val label: String) { LIST("List order"), NAME("A–Z"), MARK("Best marks") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClassScreen(
    cls: Classroom,
    exam: Int,
    onExamChange: (Int) -> Unit,
    vm: GradebookViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var addingStudents by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Student?>(null) }
    var sort by remember { mutableStateOf(Sort.LIST) }

    // The order is only worked out again when the sort, the exam or the list of students changes,
    // so rows don't jump around while you type a mark.
    val ids = cls.students.map { it.id }
    val order = remember(sort, exam, ids) {
        when (sort) {
            Sort.LIST -> cls.students
            Sort.NAME -> cls.students.sortedBy { it.name.lowercase() }
            Sort.MARK -> cls.students.sortedByDescending { it.mark(exam) ?: -1.0 }
        }.map { it.id }
    }
    val byId = cls.students.associateBy { it.id }
    val accent = classColor(cls.colorIndex)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(cls.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    IconButton(onClick = { renaming = true }) { Icon(Icons.Default.Edit, "Rename class") }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Share marks (CSV)") },
                            leadingIcon = { Icon(Icons.Default.Share, null) },
                            onClick = {
                                menu = false
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "${cls.name} – marks")
                                    putExtra(Intent.EXTRA_TEXT, cls.toCsv())
                                }
                                context.startActivity(Intent.createChooser(send, "Share ${cls.name}"))
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete class") },
                            leadingIcon = { Icon(Icons.Default.Delete, null) },
                            onClick = { menu = false; confirmDelete = true },
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { addingStudents = true },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Add students") },
                containerColor = accent,
                contentColor = Color.White,
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            ExamPicker(exam, onExamChange)
            Spacer(Modifier.height(12.dp))
            StatsCard(cls, exam)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Sort.entries.forEach { s ->
                    FilterChip(selected = sort == s, onClick = { sort = s }, label = { Text(s.label) })
                }
            }
            Spacer(Modifier.height(8.dp))
            if (cls.students.isEmpty()) {
                EmptyClass()
            } else {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    shape = MaterialTheme.shapes.large,
                ) {
                    order.mapNotNull { byId[it] }.forEachIndexed { i, s ->
                        if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        StudentRow(
                            number = cls.students.indexOf(s) + 1,
                            student = s,
                            exam = exam,
                            accent = accent,
                            onOpen = { editing = s },
                            onMark = { vm.setMark(cls.id, s.id, exam, it) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(96.dp))
        }
    }

    if (renaming) {
        NameDialog("Rename class", "Class name", cls.name, "Save",
            onDismiss = { renaming = false },
            onConfirm = { vm.renameClass(cls.id, it); renaming = false })
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${cls.name}?") },
            text = { Text("This removes the class, its ${cls.students.size} students and all their marks.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onBack(); vm.deleteClass(cls.id) }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
    if (addingStudents) {
        AddStudentsDialog(
            onDismiss = { addingStudents = false },
            onAdd = { vm.addStudents(cls.id, it); addingStudents = false },
        )
    }
    editing?.let { s ->
        StudentDialog(
            student = byId[s.id] ?: s,
            onDismiss = { editing = null },
            onSave = { name, marks -> vm.updateStudent(cls.id, s.id, name, marks); editing = null },
            onDelete = { vm.deleteStudent(cls.id, s.id); editing = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExamPicker(exam: Int, onChange: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = Exams.label(exam),
            onValueChange = {},
            readOnly = true,
            label = { Text("Exam") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            textStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            shape = MaterialTheme.shapes.medium,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            ),
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable).testTag("examPicker"),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (semester in 1..2) {
                Text(
                    "SEMESTER $semester",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                )
                Exams.ofSemester(semester).forEach { i ->
                    DropdownMenuItem(
                        text = {
                            Text("Test ${Exams.test(i)}", fontWeight = if (i == exam) FontWeight.Bold else FontWeight.Normal)
                        },
                        onClick = { onChange(i); expanded = false },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsCard(cls: Classroom, exam: Int) {
    val marks = cls.marksFor(exam)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        shape = MaterialTheme.shapes.large,
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
            Stat("Average", cls.average(exam)?.let { formatMark(it) } ?: "—", markColor(cls.average(exam)))
            Stat("Highest", marks.maxOrNull()?.let { formatMark(it) } ?: "—", markColor(marks.maxOrNull()))
            Stat("Lowest", marks.minOrNull()?.let { formatMark(it) } ?: "—", markColor(marks.minOrNull()))
            Stat("Passed", "${marks.count { it >= PASS_MARK }}/${marks.size}", MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Stat(label: String, value: String, color: Color) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = color, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptyClass() {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("No students yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            "Tap “Add students” to type their names.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun StudentRow(
    number: Int,
    student: Student,
    exam: Int,
    accent: Color,
    onOpen: () -> Unit,
    onMark: (Double?) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).clickable(onClick = onOpen).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Initials(student.name, accent)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(student.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val s1 = student.semesterAverage(1)
                val s2 = student.semesterAverage(2)
                Text(
                    "#$number · S1 ${s1?.let { formatMark(it) } ?: "—"} · S2 ${s2?.let { formatMark(it) } ?: "—"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        MarkField(
            mark = student.mark(exam),
            onMark = onMark,
            key = student.id + exam,
            modifier = Modifier.width(120.dp).testTag("mark-${student.name}"),
        )
    }
}

/** A text field for one mark out of 20. Saves as soon as the typed text is a valid mark. */
@Composable
fun MarkField(
    mark: Double?,
    onMark: (Double?) -> Unit,
    key: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    imeAction: ImeAction = ImeAction.Next,
) {
    var text by remember(key) { mutableStateOf(formatMark(mark)) }
    // If the mark was changed somewhere else (e.g. the student dialog), show the new value.
    LaunchedEffect(mark) {
        val typed = parseMark(text)
        val same = (typed is MarkInput.Valid && typed.value == mark) || (typed is MarkInput.Blank && mark == null)
        if (!same && typed !is MarkInput.Invalid) text = formatMark(mark)
    }
    val parsed = parseMark(text)
    val shown = (parsed as? MarkInput.Valid)?.value
    OutlinedTextField(
        value = text,
        onValueChange = { new ->
            if (new.length > 5) return@OutlinedTextField
            text = new
            when (val p = parseMark(new)) {
                is MarkInput.Valid -> onMark(p.value)
                MarkInput.Blank -> onMark(null)
                // Never keep a half-typed value (e.g. "2" of "25"): the field turns red and nothing is stored.
                MarkInput.Invalid -> if (mark != null) onMark(null)
            }
        },
        label = label?.let { { Text(it) } },
        isError = parsed is MarkInput.Invalid,
        singleLine = true,
        placeholder = { Text("–", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End) },
        suffix = { Text("/20", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        textStyle = TextStyle(
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = if (parsed is MarkInput.Invalid) MaterialTheme.colorScheme.error else markColor(shown),
            textAlign = TextAlign.End,
        ),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
        shape = MaterialTheme.shapes.small,
        modifier = modifier,
    )
}

@Composable
private fun AddStudentsDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val count = text.lines().count { it.isNotBlank() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add students") },
        text = {
            Column {
                Text(
                    "One name per line: you can add the whole class at once.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Student names") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    minLines = 4,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth().testTag("studentNames"),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(text) }, enabled = count > 0) {
                Text(if (count <= 1) "Add" else "Add $count")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun StudentDialog(
    student: Student,
    onDismiss: () -> Unit,
    onSave: (String, List<Double?>) -> Unit,
    onDelete: () -> Unit,
) {
    var name by remember { mutableStateOf(student.name) }
    var marks by remember { mutableStateOf(student.marks) }
    var invalid by remember { mutableStateOf(setOf<Int>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    val draft = student.copy(name = name, marks = marks)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Student") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                for (semester in 1..2) {
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Semester $semester", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f))
                        val avg = draft.semesterAverage(semester)
                        Text("Average ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(avg?.let { formatMark(it) } ?: "—", color = markColor(avg), fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Exams.ofSemester(semester).forEach { i ->
                            MarkFieldLocal(
                                label = "Test ${Exams.test(i)}",
                                initial = marks[i],
                                onChange = { valid, value ->
                                    invalid = if (valid) invalid - i else invalid + i
                                    if (valid) marks = marks.toMutableList().also { it[i] = value }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier.fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.medium)
                        .padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Year average", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                        val y = draft.yearAverage()
                        Text(y?.let { formatMark(it) } ?: "—", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = markColor(y))
                    }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(6.dp))
                    Text("Delete student", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, marks) }, enabled = name.isNotBlank() && invalid.isEmpty()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${student.name}?") },
            text = { Text("Their marks for all six exams will be removed.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/** Mark field inside the student dialog: nothing is saved until "Save". */
@Composable
private fun MarkFieldLocal(label: String, initial: Double?, onChange: (Boolean, Double?) -> Unit, modifier: Modifier) {
    var text by remember { mutableStateOf(formatMark(initial)) }
    val parsed = parseMark(text)
    OutlinedTextField(
        value = text,
        onValueChange = { new ->
            if (new.length > 5) return@OutlinedTextField
            text = new
            when (val p = parseMark(new)) {
                is MarkInput.Valid -> onChange(true, p.value)
                MarkInput.Blank -> onChange(true, null)
                MarkInput.Invalid -> onChange(false, null)
            }
        },
        label = { Text(label, maxLines = 1) },
        isError = parsed is MarkInput.Invalid,
        singleLine = true,
        textStyle = TextStyle(
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = if (parsed is MarkInput.Invalid) MaterialTheme.colorScheme.error else markColor((parsed as? MarkInput.Valid)?.value),
        ),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
        shape = MaterialTheme.shapes.small,
        modifier = modifier.heightIn(min = 56.dp),
    )
}
