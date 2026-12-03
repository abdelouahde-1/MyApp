package com.teacher.gradebook.data

import kotlinx.serialization.json.Json
import java.io.File

/** Saves the whole gradebook as one JSON file in the app's private storage. */
class GradebookStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun load(): Gradebook {
        if (!file.exists()) return Gradebook.default()
        return try {
            json.decodeFromString(Gradebook.serializer(), file.readText()).normalized()
        } catch (e: Exception) {
            // Keep the unreadable file instead of overwriting it.
            file.copyTo(File(file.parentFile, file.name + ".broken-" + System.currentTimeMillis()), overwrite = true)
            Gradebook.default()
        }
    }

    @Synchronized
    fun save(book: Gradebook) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(Gradebook.serializer(), book))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
