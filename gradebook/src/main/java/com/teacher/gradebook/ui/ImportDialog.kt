package com.teacher.gradebook.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.teacher.gradebook.data.Classroom
import com.teacher.gradebook.data.Exam
import com.teacher.gradebook.data.Import
import com.teacher.gradebook.data.ImportException
import com.teacher.gradebook.data.ImportResult
import com.teacher.gradebook.data.formatMark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val FILE_TYPES = arrayOf(
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.ms-excel",
    "text/csv", "text/comma-separated-values", "text/plain", "text/*",
    "application/csv", "application/octet-stream",
)

/** Import students and marks from an Excel (.xlsx) or text (.csv / .txt) file into a class, after a preview. */
@Composable
fun ImportDialog(cls: Classroom, exams: List<Exam>, exam: Exam, vm: GradebookViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fileName by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<ImportResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf<String?>(null) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true; error = null; result = null; done = null
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    fileName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                    Import.read(bytes, exam)
                }
            }
            busy = false
            outcome.onSuccess { result = it }.onFailure {
                error = (it as? ImportException)?.message ?: "Couldn't read this file (${it.message ?: it.javaClass.simpleName})."
            }
        }
    }

    val r = result
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Import students") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when {
                    done != null -> Text(done!!, style = MaterialTheme.typography.bodyLarge)
                    busy -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Reading the file…")
                    }
                    r == null -> {
                        Text("Names and marks from an Excel file (.xlsx) or a text file (.csv), for example a file exported from this app.")
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "The file needs a row of headings: a names column (Student, Nom / Prénom, الاسم / النسب) and, " +
                                "if it has marks, one column per test (S1 T1, S1 Test 2, Devoir 1…).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        error?.let {
                            Spacer(Modifier.height(10.dp))
                            Text(it, color = MaterialTheme.colorScheme.error)
                        }
                        Spacer(Modifier.height(16.dp))
                        FilledTonalButton(onClick = { pick.launch(FILE_TYPES) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Choose a file")
                        }
                    }
                    else -> Preview(cls, exams, r, fileName)
                }
            }
        },
        confirmButton = {
            when {
                done != null -> TextButton(onClick = onDismiss) { Text("Done") }
                r != null -> TextButton(onClick = {
                    val s = vm.importStudents(cls.id, r)
                    done = buildString {
                        append("${s.added} students added")
                        if (s.updated > 0) append(", ${s.updated} updated")
                        append(", ${s.marks} marks imported into ${cls.name}.")
                        if (s.newTests.isNotEmpty()) append("\n\nNew tests: ${s.newTests.joinToString { it.short }}.")
                    }
                }) { Text("Import") }
                else -> {}
            }
        },
        dismissButton = {
            if (done == null) TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
            if (r != null && done == null) TextButton(onClick = { result = null; pick.launch(FILE_TYPES) }) { Text("Other file") }
        },
    )
}

@Composable
private fun Preview(cls: Classroom, exams: List<Exam>, r: ImportResult, fileName: String?) {
    val existing = cls.students.map { Import.key(it.name) }.toSet()
    val already = r.students.count { Import.key(it.name) in existing }
    val newTests = r.exams.filter { ref -> exams.none { ref.matches(it) } }
    fileName?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
    }
    Text("${r.students.size} students", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    if (already > 0) {
        Text("$already already in ${cls.name}: their marks from the file are added, the others are kept.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.height(8.dp))
    Text(
        if (r.exams.isEmpty()) "No marks in this file (names only)."
        else "Marks for: " + r.exams.joinToString { it.label },
        style = MaterialTheme.typography.bodyMedium,
    )
    if (newTests.isNotEmpty()) {
        Text("New tests will be added: " + newTests.joinToString { it.label },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
    if (r.skipped > 0) {
        Text("${r.skipped} cells aren't marks from 0 to 20 and are left out.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.height(12.dp))
    Column(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.medium)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        r.students.take(8).forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    r.exams.take(3).joinToString("  ") { formatMark(s.marks[it]).ifEmpty { "–" } } + if (r.exams.size > 3) "  …" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (r.students.size > 8) Text("and ${r.students.size - 8} more", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
