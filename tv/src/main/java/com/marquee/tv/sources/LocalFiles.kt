package com.marquee.tv.sources

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.MediaStore
import com.marquee.tv.core.FoundFile
import com.marquee.tv.core.Parser
import com.marquee.tv.core.Source
import com.marquee.tv.core.SubtitleFile
import java.io.File

data class Folder(val name: String, val path: String)

/** Videos on the TV's own storage and on USB drives. */
object LocalFiles {

    /** Storage devices: "Internal storage", "USB drive"… */
    fun volumes(context: Context): List<Folder> {
        val sm = context.getSystemService(StorageManager::class.java)
        val result = mutableListOf<Folder>()
        for (v in sm.storageVolumes) {
            val dir = if (Build.VERSION.SDK_INT >= 30) v.directory else volumePathLegacy(v)
            val mounted = v.state == Environment.MEDIA_MOUNTED || v.state == Environment.MEDIA_MOUNTED_READ_ONLY
            if (dir != null && mounted) result += Folder(v.getDescription(context), dir.absolutePath)
        }
        // Some TVs report USB drives only through MediaStore: add any /storage/<id> folder that holds videos.
        for (root in mediaStorePaths(context).map(::storageRoot).distinct()) {
            if (result.none { it.path == root }) result += Folder("Storage ${root.substringAfterLast('/')}", root)
        }
        return result
    }

    private fun volumePathLegacy(v: android.os.storage.StorageVolume): File? =
        runCatching { v.javaClass.getMethod("getPath").invoke(v) as String }.getOrNull()?.let(::File)

    private fun storageRoot(path: String): String {
        val parts = path.split('/').filter { it.isNotEmpty() }
        return when {
            parts.size >= 3 && parts[0] == "storage" && parts[1] == "emulated" -> "/storage/emulated/${parts[2]}"
            parts.size >= 2 && parts[0] == "storage" -> "/storage/${parts[1]}"
            parts.size >= 2 && parts[0] == "mnt" -> "/mnt/${parts[1]}"
            else -> "/" + parts.firstOrNull().orEmpty()
        }
    }

    /** Sub-folders of [path]. Falls back to folders known to contain videos when the folder can't be listed. */
    fun listFolders(context: Context, path: String): List<Folder> {
        val listed = File(path).listFiles()
        if (listed != null && listed.isNotEmpty()) {
            return listed.filter { it.isDirectory && !it.name.startsWith(".") }
                .sortedBy { it.name.lowercase() }
                .map { Folder(it.name, it.absolutePath) }
        }
        val prefix = path.trimEnd('/') + "/"
        return mediaStorePaths(context).filter { it.startsWith(prefix) }
            .mapNotNull { it.removePrefix(prefix).substringBefore('/', "").takeIf(String::isNotEmpty) }
            .distinct().sortedBy { it.lowercase() }
            .map { Folder(it, prefix + it) }
    }

    /** All video files under the source's folder. */
    fun scan(context: Context, source: Source, onProgress: (String) -> Unit = {}): List<FoundFile> {
        val root = File(source.path)
        val walked = mutableListOf<FoundFile>()
        if (root.listFiles() != null) {
            walk(root, root, source, walked, 0, onProgress)
            if (walked.isNotEmpty()) return walked
        }
        return scanMediaStore(context, source)
    }

    private fun walk(root: File, dir: File, source: Source, out: MutableList<FoundFile>, depth: Int, onProgress: (String) -> Unit) {
        if (depth > 10) return
        val entries = dir.listFiles() ?: return
        onProgress(dir.name)
        val subtitles = entries.filter { it.isFile && Parser.isSubtitle(it.name) }
        val videosHere = entries.count { it.isFile && Parser.isVideo(it.name) }
        val subDirs = entries.filter { it.isDirectory && it.name.lowercase() in setOf("subs", "subtitles") }
        for (e in entries.sortedBy { it.name }) {
            if (e.name.startsWith(".")) continue
            if (e.isDirectory) {
                if (e.name.lowercase() !in setOf("\$recycle.bin", "system volume information", "lost+found", "android")) {
                    walk(root, e, source, out, depth + 1, onProgress)
                }
            } else if (Parser.isVideo(e.name)) {
                val nearby = subtitles + subDirs.flatMap { d -> d.listFiles().orEmpty().filter { Parser.isSubtitle(it.name) } }
                out += FoundFile(
                    source, Uri.fromFile(e).toString(), e.relativeTo(root).invariantSeparatorsPath, e.length(), e.lastModified(),
                    matchSubtitles(e.name, nearby.map { it.name to Uri.fromFile(it).toString() }, videosHere > 1),
                )
            }
        }
    }

    private fun mediaStorePaths(context: Context): List<String> = runCatching {
        val out = mutableListOf<String>()
        @Suppress("DEPRECATION")
        context.contentResolver.query(videoCollection(), arrayOf(MediaStore.Video.Media.DATA), null, null, null)?.use { c ->
            while (c.moveToNext()) c.getString(0)?.let { out += it }
        }
        out
    }.getOrDefault(emptyList())

    private fun videoCollection(): Uri =
        if (Build.VERSION.SDK_INT >= 29) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) else MediaStore.Video.Media.EXTERNAL_CONTENT_URI

    /** When the app may only see videos (not folders), use Android's media index instead. */
    private fun scanMediaStore(context: Context, source: Source): List<FoundFile> {
        val prefix = source.path.trimEnd('/') + "/"
        val out = mutableListOf<FoundFile>()
        @Suppress("DEPRECATION")
        val projection = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DATA, MediaStore.Video.Media.SIZE, MediaStore.Video.Media.DATE_MODIFIED)
        runCatching {
            context.contentResolver.query(videoCollection(), projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val path = c.getString(1) ?: continue
                    if (!path.startsWith(prefix)) continue
                    val uri = ContentUris.withAppendedId(videoCollection(), c.getLong(0))
                    out += FoundFile(source, uri.toString(), path.removePrefix(prefix), c.getLong(2), c.getLong(3) * 1000)
                }
            }
        }
        return out
    }

    /** Subtitles next to a video: "Movie.en.srt" -> "English". With several videos in a folder, names must match. */
    fun matchSubtitles(videoName: String, candidates: List<Pair<String, String>>, mustMatch: Boolean): List<SubtitleFile> {
        val base = Parser.stripExtension(videoName).lowercase()
        return candidates.mapNotNull { (name, uri) ->
            val stem = Parser.stripExtension(name)
            val matches = stem.lowercase().startsWith(base)
            if (mustMatch && !matches) return@mapNotNull null
            val extra = if (matches) stem.substring(base.length).trimStart(' ', '.', '_', '-') else stem
            SubtitleFile(uri, subtitleLabel(extra), Parser.extension(name))
        }
    }

    private val LANGS = mapOf(
        "en" to "English", "eng" to "English", "fr" to "French", "fre" to "French", "fra" to "French", "ar" to "Arabic", "ara" to "Arabic",
        "es" to "Spanish", "spa" to "Spanish", "de" to "German", "ger" to "German", "it" to "Italian", "pt" to "Portuguese",
        "nl" to "Dutch", "tr" to "Turkish", "ru" to "Russian", "ja" to "Japanese", "ko" to "Korean", "zh" to "Chinese",
    )

    fun subtitleLabel(extra: String): String {
        val words = extra.replace(Regex("[._]+"), " ").trim()
        if (words.isEmpty()) return "Subtitles"
        return words.split(' ').joinToString(" ") { w ->
            LANGS[w.lowercase()] ?: when (w.lowercase()) { "forced" -> "(forced)"; "sdh" -> "(SDH)"; else -> w }
        }
    }

    fun languageCode(label: String): String? =
        LANGS.entries.firstOrNull { label.startsWith(it.value, ignoreCase = true) }?.key?.take(2)
}
