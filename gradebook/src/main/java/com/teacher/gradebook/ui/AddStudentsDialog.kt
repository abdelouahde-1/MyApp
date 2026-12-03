package com.teacher.gradebook.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.teacher.gradebook.ocr.ListLanguage
import com.teacher.gradebook.ocr.NameReader
import kotlinx.coroutines.launch
import java.io.File

/** Type names (one per line) or read them from photos of the class list, check them, then add. */
@Composable
fun AddStudentsDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var language by rememberSaveable { mutableStateOf(ListLanguage.ARABIC) }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val count = text.lines().count { it.isNotBlank() }

    fun readPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        busy = "Reading the photo…"
        scope.launch {
            val result = runCatching {
                NameReader(context).read(uris, language) { i ->
                    busy = if (uris.size == 1) "Reading the photo…" else "Reading photo ${i + 1} of ${uris.size}…"
                }
            }
            busy = null
            result.onSuccess { names ->
                val existing = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
                val new = names.filter { it !in existing }
                text = (existing + new).joinToString("\n")
                status = if (new.isEmpty()) "No names found. Try a sharp, straight photo of the list in good light."
                else "Found ${new.size} names. Check and correct them before adding."
            }.onFailure { status = "Couldn't read the photo: ${it.message}" }
        }
    }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { readPhotos(it) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        cameraUri?.takeIf { ok }?.let { readPhotos(listOf(it)) }
    }

    AlertDialog(
        onDismissRequest = { if (busy == null) onDismiss() },
        title = { Text("Add students") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("From a photo of the class list", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ListLanguage.entries.forEachIndexed { i, l ->
                        SegmentedButton(
                            selected = language == l,
                            onClick = { language = l },
                            shape = SegmentedButtonDefaults.itemShape(i, ListLanguage.entries.size),
                            label = { Text(if (l == ListLanguage.ARABIC) "عربي · Arabic" else "French", maxLines = 1) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = {
                            val dir = File(context.cacheDir, "photos").apply { mkdirs() }
                            val uri = FileProvider.getUriForFile(
                                context, "${context.packageName}.photos", File(dir, "list-${System.currentTimeMillis()}.jpg"),
                            )
                            cameraUri = uri
                            camera.launch(uri)
                        },
                        enabled = busy == null,
                        modifier = Modifier.weight(1f),
                    ) { Text("📷  Camera", maxLines = 1) }
                    FilledTonalButton(
                        onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        enabled = busy == null,
                        modifier = Modifier.weight(1f),
                    ) { Text("🖼️  Gallery", maxLines = 1) }
                }
                busy?.let {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                status?.takeIf { busy == null }?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "Or type them, one name per line.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Student names") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                    minLines = 4,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth().testTag("studentNames"),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(text) }, enabled = count > 0 && busy == null) {
                Text(if (count <= 1) "Add" else "Add $count")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = busy == null) { Text("Cancel") } },
    )
}
