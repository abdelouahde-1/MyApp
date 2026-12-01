package com.marquee.tv.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Switch
import androidx.tv.material3.Text
import com.marquee.tv.core.LibraryType
import com.marquee.tv.core.Source
import com.marquee.tv.core.SourceKind
import com.marquee.tv.sources.Folder
import com.marquee.tv.sources.LocalFiles
import com.marquee.tv.sources.Smb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private sealed interface SettingsPage {
    data object Main : SettingsPage
    data object AddLocal : SettingsPage
    data object AddSmb : SettingsPage
    data class BrowseSmb(val source: Source) : SettingsPage
}

fun LibraryType.label() = when (this) {
    LibraryType.MOVIES -> "Movies"
    LibraryType.SERIES -> "Series"
    LibraryType.AUTO -> "Mixed (detect)"
}

private fun guessType(path: String): LibraryType {
    val p = path.lowercase()
    return when {
        Regex("series|shows|tv|séries|serie|مسلسلات").containsMatchIn(p) -> LibraryType.SERIES
        Regex("movie|film|أفلام").containsMatchIn(p) -> LibraryType.MOVIES
        else -> LibraryType.AUTO
    }
}

@Composable
fun SettingsScreen(nav: Navigator) {
    var page by remember { mutableStateOf<SettingsPage>(SettingsPage.Main) }
    BackHandler(enabled = page != SettingsPage.Main) { page = SettingsPage.Main }
    when (val p = page) {
        SettingsPage.Main -> MainSettings(onAddLocal = { page = SettingsPage.AddLocal }, onAddSmb = { page = SettingsPage.AddSmb })
        SettingsPage.AddLocal -> LocalFolderPicker { page = SettingsPage.Main }
        SettingsPage.AddSmb -> SmbForm(onConnected = { page = SettingsPage.BrowseSmb(it) }, onCancel = { page = SettingsPage.Main })
        is SettingsPage.BrowseSmb -> SmbFolderPicker(p.source) { page = SettingsPage.Main }
    }
}

@Composable
private fun Panel(title: String, text: String? = null, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(0.82f).padding(bottom = 18.dp).background(Palette.surface, RoundedCornerShape(8.dp)).padding(20.dp)) {
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        if (text != null) Text(text, fontSize = 13.sp, color = Palette.muted, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
        else VSpace(10.dp)
        content()
    }
}

@Composable
private fun SettingRow(title: String, subtitle: String?, checked: Boolean, onToggle: () -> Unit) {
    Surface(
        onClick = onToggle,
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(6.dp)),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Palette.surface2),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp)
                if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = Palette.dim)
            }
            Switch(checked = checked, onCheckedChange = { onToggle() })
        }
    }
}

@Composable
private fun MainSettings(onAddLocal: () -> Unit, onAddSmb: () -> Unit) {
    val repo = LocalRepository.current
    val context = currentContext()
    val settings by repo.settings.collectAsStateWithLifecycle()
    val scan by repo.scan.collectAsStateWithLifecycle()
    val library by repo.library.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf(settings.tmdbApiKey) }
    var keyStatus by remember { mutableStateOf<String?>(null) }

    LazyColumn(contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 84.dp, bottom = 48.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Panel("Library folders", "Choose what each folder holds. In Series folders, each show should have its own folder (Series › Breaking Bad › Season 1). Mixed folders are sorted by file name (S01E02, 1x02…).") {
                if (settings.sources.isEmpty()) Text("No folders yet.", color = Palette.muted, modifier = Modifier.padding(bottom = 12.dp))
                settings.sources.forEach { s ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(s.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(s.displayPath, fontSize = 12.sp, color = Palette.dim, maxLines = 1)
                        }
                        Chip(s.type.label(), true, {
                            val next = LibraryType.entries[(s.type.ordinal + 1) % LibraryType.entries.size]
                            repo.updateSettings { st -> st.copy(sources = st.sources.map { if (it.id == s.id) it.copy(type = next) else it }) }
                        })
                        ActionButton("Remove", { repo.updateSettings { st -> st.copy(sources = st.sources.filter { it.id != s.id }) } })
                    }
                }
                if (settings.sources.isNotEmpty()) Text("Select the type to change it.", fontSize = 12.sp, color = Palette.dim, modifier = Modifier.padding(bottom = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionButton("+ USB drive or TV storage", onAddLocal, primary = settings.sources.isEmpty())
                    ActionButton("+ Network folder (NAS)", onAddSmb)
                }
            }
        }
        item {
            Panel("Online info", "Series posters, summaries and episode lists come from TVmaze with no setup. For movies (and nicer series artwork) add a free key from The Movie Database: on your phone or computer, create an account at themoviedb.org, open Settings › API, and copy the “API Key”.") {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvTextField(key, { key = it.trim() }, "TMDB API key", Modifier.weight(1f), placeholder = "Press OK to type or paste")
                    ActionButton("Save & test", {
                        keyStatus = "Testing…"
                        scope.launch {
                            val ok = runCatching { com.marquee.tv.metadata.Tmdb(key, settings.language, repo.endpoints.tmdbApi).testKey() }
                            keyStatus = if (ok.getOrDefault(false)) "✓ The key works. Downloading movie info…" else "✗ The key doesn't work${ok.exceptionOrNull()?.message?.let { " ($it)" } ?: ""}."
                            if (ok.getOrDefault(false)) repo.updateSettings { it.copy(tmdbApiKey = key) }
                        }
                    }, primary = true)
                }
                Text(keyStatus ?: if (settings.tmdbApiKey.isNotBlank()) "A key is saved." else "No key yet: movies will show without posters.",
                    fontSize = 12.sp, color = if (keyStatus?.startsWith("✗") == true) Palette.missing else Palette.dim, modifier = Modifier.padding(top = 6.dp))
                VSpace(12.dp)
                Text("Language for titles and summaries (TMDB)", fontSize = 13.sp, color = Palette.muted)
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(listOf("en-US" to "English", "fr-FR" to "Français", "ar-SA" to "العربية", "es-ES" to "Español", "de-DE" to "Deutsch", "it-IT" to "Italiano", "pt-BR" to "Português", "tr-TR" to "Türkçe")) { (code, name) ->
                        Chip(name, settings.language == code, { repo.updateSettings { it.copy(language = code) } })
                    }
                }
            }
        }
        item {
            Panel("Missing episodes") {
                SettingRow("Only gaps in seasons I have", "Off: every aired episode you don't have counts as missing, including whole seasons.",
                    settings.missingOnlyOwnedSeasons) { repo.updateSettings { it.copy(missingOnlyOwnedSeasons = !it.missingOnlyOwnedSeasons) } }
                SettingRow("Show the Specials season", "Specials are never counted as missing.", settings.includeSpecials) {
                    repo.updateSettings { it.copy(includeSpecials = !it.includeSpecials) }
                }
            }
        }
        item {
            val movies = library.items.count { it.type == com.marquee.tv.core.ItemType.MOVIE }
            Panel("Library status") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Dot(if (scan.running) Palette.upcoming else Palette.ok)
                    Text(
                        if (scan.running) scan.message + if (scan.total > 0) " (${scan.done}/${scan.total})" else ""
                        else "$movies movies · ${library.items.size - movies} series" +
                            library.items.count { it.meta == null }.let { if (it > 0) " · $it without online info" else "" },
                        fontSize = 14.sp,
                    )
                }
                scan.errors.take(6).forEach { Text("• $it", fontSize = 12.sp, color = Color(0xFFFCA5A5), modifier = Modifier.padding(top = 4.dp)) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 12.dp)) {
                    ActionButton("Scan for new files", { repo.startScan() }, enabled = !scan.running)
                    ActionButton("Download all info again", { repo.startScan(force = true) }, enabled = !scan.running)
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 30 && !runCatching { Environment.isExternalStorageManager() }.getOrDefault(true)) {
            item {
                Panel("Subtitle files", "To use .srt subtitle files stored next to your videos on a USB drive, allow Marquee to see all files. (Subtitles inside MKV files and on network folders work without this.)") {
                    ActionButton("Allow access to all files", {
                        val intents = listOf(
                            Intent(AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}")),
                            Intent(AndroidSettings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
                            Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                        )
                        intents.firstOrNull { runCatching { context.startActivity(it) }.isSuccess }
                    })
                }
            }
        }
    }
}

// ------------------------------------------------------------ USB / TV storage

@Composable
private fun LocalFolderPicker(onDone: () -> Unit) {
    val repo = LocalRepository.current
    val context = currentContext()
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(permission) }

    var path by remember { mutableStateOf<String?>(null) }
    var folders by remember { mutableStateOf<List<Folder>>(emptyList()) }
    var volumes by remember { mutableStateOf<List<Folder>>(emptyList()) }
    var type by remember { mutableStateOf(LibraryType.AUTO) }

    LaunchedEffect(granted, path) {
        withContext(Dispatchers.IO) {
            if (path == null) volumes = LocalFiles.volumes(context) else folders = LocalFiles.listFolders(context, path!!)
        }
    }
    BackHandler(enabled = path != null) {
        val vol = volumes.firstOrNull { it.path == path }
        path = if (vol != null) null else path!!.substringBeforeLast('/')
    }

    FolderBrowser(
        title = "Choose a folder",
        location = path ?: "Storage devices",
        folders = if (path == null) volumes else folders,
        note = when {
            !granted -> "Marquee needs permission to see your videos."
            path == null && volumes.isEmpty() -> "No storage found. Is the USB drive plugged in?"
            else -> null
        },
        canChoose = path != null,
        type = type,
        onType = { type = it },
        onOpen = { path = it.path; type = guessType(it.path) },
        onChoose = {
            val p = path!!
            val vol = volumes.firstOrNull { p.startsWith(it.path) }
            val label = p.substringAfterLast('/') + (vol?.let { " (${it.name})" } ?: "")
            repo.updateSettings { s ->
                if (s.sources.any { it.kind == SourceKind.LOCAL && it.path == p }) s
                else s.copy(sources = s.sources + Source(UUID.randomUUID().toString().take(8), SourceKind.LOCAL, type, p, label))
            }
            onDone()
        },
        onCancel = onDone,
        extra = { if (!granted) ActionButton("Allow access", { launcher.launch(permission) }, primary = true) },
    )
}

// ------------------------------------------------------------ network folders

@Composable
private fun SmbForm(onConnected: (Source) -> Unit, onCancel: () -> Unit) {
    var host by remember { mutableStateOf("") }
    var share by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LazyColumn(contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 84.dp, bottom = 48.dp)) {
        item {
            Panel("Add a network folder", "For a NAS (Synology, QNAP, WD…) or a shared folder on a computer. You'll find the address in your NAS app or router (for example 192.168.1.20).") {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvTextField(host, { host = it.trim().removePrefix("\\\\").removePrefix("smb://").trimEnd('/') }, "Address", Modifier.weight(1f),
                            placeholder = "192.168.1.20 or NAS-NAME", keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri)
                        TvTextField(share, { share = it.trim().trim('/', '\\') }, "Shared folder name", Modifier.weight(1f), placeholder = "video")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvTextField(user, { user = it }, "User name (empty for guest)", Modifier.weight(1f))
                        TvTextField(password, { password = it }, "Password", Modifier.weight(1f), password = true)
                        TvTextField(domain, { domain = it }, "Domain (usually empty)", Modifier.width(200.dp))
                    }
                    status?.let { Text(it, fontSize = 13.sp, color = if (busy) Palette.muted else Palette.missing) }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ActionButton("Connect", {
                            val source = Source(UUID.randomUUID().toString().take(8), SourceKind.SMB, LibraryType.AUTO, "", "$share on $host",
                                host = host, share = share, user = user.ifBlank { null }, password = password.ifBlank { null }, domain = domain.ifBlank { null })
                            busy = true
                            status = "Connecting…"
                            scope.launch {
                                val error = withContext(Dispatchers.IO) { Smb.test(source) }
                                busy = false
                                if (error == null) onConnected(source) else status = error
                            }
                        }, primary = true, enabled = !busy && host.isNotBlank() && share.isNotBlank())
                        ActionButton("Cancel", onCancel)
                    }
                }
            }
        }
    }
}

@Composable
private fun SmbFolderPicker(base: Source, onDone: () -> Unit) {
    val repo = LocalRepository.current
    var path by remember { mutableStateOf("") }
    var folders by remember { mutableStateOf<List<Folder>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var type by remember { mutableStateOf(LibraryType.AUTO) }
    LaunchedEffect(path) {
        withContext(Dispatchers.IO) {
            runCatching { Smb.listFolders(base, path) }
                .onSuccess { folders = it; error = null }
                .onFailure { error = Smb.friendlyError(it) }
        }
    }
    BackHandler(enabled = path.isNotEmpty()) { path = path.substringBeforeLast('/', "") }
    FolderBrowser(
        title = "Choose a folder on ${base.share}",
        location = "\\\\${base.host}\\${base.share}" + if (path.isEmpty()) "" else "\\" + path.replace('/', '\\'),
        folders = folders,
        note = error,
        canChoose = true,
        type = type,
        onType = { type = it },
        onOpen = { path = it.path; type = guessType(it.path) },
        onChoose = {
            val label = (path.substringAfterLast('/').ifEmpty { base.share.orEmpty() }) + " (${base.host})"
            repo.updateSettings { s -> s.copy(sources = s.sources + base.copy(path = path, type = type, label = label)) }
            onDone()
        },
        onCancel = onDone,
    )
}

@Composable
private fun FolderBrowser(
    title: String,
    location: String,
    folders: List<Folder>,
    note: String?,
    canChoose: Boolean,
    type: LibraryType,
    onType: (LibraryType) -> Unit,
    onOpen: (Folder) -> Unit,
    onChoose: () -> Unit,
    onCancel: () -> Unit,
    extra: @Composable () -> Unit = {},
) {
    LazyColumn(contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 84.dp, bottom = 48.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Text(title, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(location, fontSize = 14.sp, color = Palette.muted, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
            note?.let { Text(it, color = Palette.upcoming, modifier = Modifier.padding(bottom = 12.dp)) }
            if (canChoose) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This folder contains:", fontSize = 14.sp, color = Palette.muted)
                    LibraryType.entries.forEach { t -> Chip(t.label(), type == t, { onType(t) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 12.dp, bottom = 16.dp)) {
                    ActionButton("Use this folder", onChoose, primary = true)
                    ActionButton("Cancel", onCancel)
                    extra()
                }
                Text("Or open a sub-folder (Back goes up):", fontSize = 13.sp, color = Palette.dim, modifier = Modifier.padding(bottom = 6.dp))
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 16.dp)) {
                    extra()
                    ActionButton("Cancel", onCancel)
                }
            }
        }
        items(folders, key = { it.path }) { f ->
            Surface(
                onClick = { onOpen(f) },
                modifier = Modifier.fillMaxWidth(0.7f).padding(vertical = 2.dp),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(6.dp)),
                colors = ClickableSurfaceDefaults.colors(containerColor = Palette.surface, focusedContainerColor = Color.White, focusedContentColor = Color.Black),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text("📁  ${f.name}", fontSize = 16.sp)
                }
            }
        }
        if (folders.isEmpty() && note == null) item { Text("No sub-folders.", color = Palette.dim, modifier = Modifier.padding(8.dp)) }
        item { Box(Modifier.padding(bottom = 20.dp)) }
    }
}
