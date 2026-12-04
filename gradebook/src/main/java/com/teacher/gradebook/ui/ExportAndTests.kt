package com.teacher.gradebook.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.teacher.gradebook.data.Classroom
import com.teacher.gradebook.data.Exam
import com.teacher.gradebook.data.Export
import java.io.File

/** Export a class to Excel: the chosen test only, or every test in one file. Then share it or save it on the phone. */
@Composable
fun ExportDialog(cls: Classroom, exams: List<Exam>, exam: Exam, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var all by rememberSaveable { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    val fileName = Export.fileName(cls, if (all) null else exam)
    fun bytes() = if (all) Export.allTests(cls, exams) else Export.oneTest(cls, exam)

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Export.MIME)) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        message = runCatching {
            context.contentResolver.openOutputStream(uri)!!.use { it.write(bytes()) }
            "Saved."
        }.getOrElse { "Couldn't save: ${it.message}" }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export to Excel") },
        text = {
            Column {
                ExportChoice(
                    selected = all,
                    title = "All tests (one file)",
                    detail = "Every test with semester and year averages, plus one sheet per test.",
                    onClick = { all = true },
                )
                ExportChoice(
                    selected = !all,
                    title = "This test only",
                    detail = exam.label,
                    onClick = { all = false },
                )
                Spacer(Modifier.height(8.dp))
                Text(fileName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                message?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { save.launch(fileName) }, modifier = Modifier.weight(1f)) { Text("Save to phone") }
                    FilledTonalButton(
                        onClick = {
                            message = runCatching {
                                val dir = File(context.cacheDir, "exports").apply { deleteRecursively(); mkdirs() }
                                val file = File(dir, fileName).apply { writeBytes(bytes()) }
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = Export.MIME
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    putExtra(Intent.EXTRA_SUBJECT, fileName.removeSuffix(".xlsx"))
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(send, "Share ${cls.name}"))
                                null
                            }.getOrElse { "Couldn't share: ${it.message}" }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Share") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun ExportChoice(selected: Boolean, title: String, detail: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, onClick = onClick, role = Role.RadioButton).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The tests of each semester, for every class: add, rename, delete. */
@Composable
fun TestsDialog(exams: List<Exam>, vm: GradebookViewModel, onDismiss: () -> Unit) {
    var renaming by remember { mutableStateOf<Exam?>(null) }
    var deleting by remember { mutableStateOf<Exam?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tests") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "The same tests are used in every class.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                for (semester in 1..2) {
                    Spacer(Modifier.height(16.dp))
                    Text("Semester $semester", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary)
                    exams.filter { it.semester == semester }.forEach { e ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(e.name, modifier = Modifier.weight(1f).clickable { renaming = e }.padding(vertical = 8.dp))
                            IconButton(onClick = { renaming = e }) { Icon(Icons.Default.Edit, "Rename ${e.label}") }
                            IconButton(onClick = { deleting = e }, enabled = exams.size > 1) {
                                Icon(Icons.Default.Delete, "Delete ${e.label}")
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    TextButton(onClick = { vm.addExam(semester) }) {
                        Icon(Icons.Default.Add, null)
                        Text("  Add a test to semester $semester")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )

    renaming?.let { e ->
        NameDialog("Rename test", "Test name", e.name, "Save",
            onDismiss = { renaming = null },
            onConfirm = { vm.renameExam(e.id, it); renaming = null })
    }
    deleting?.let { e ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${e.label}?") },
            text = { Text("Its marks are removed in every class.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteExam(e.id); deleting = null }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}
