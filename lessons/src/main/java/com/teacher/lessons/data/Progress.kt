package com.teacher.lessons.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class SchoolClass(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val planId: String,
    /** Lesson id → day it was taught (days since 1 Jan 1970). */
    val done: Map<String, Long> = emptyMap(),
) {
    val plan get() = Plans.byId(planId)
    val doneCount get() = plan.lessons.count { it.id in done }
    val total get() = plan.lessons.size
    val fraction get() = if (total == 0) 0f else doneCount.toFloat() / total
    /** The first lesson of the plan not done yet. */
    val next get() = plan.lessons.firstOrNull { it.id !in done }
    val currentUnit get() = next?.let { plan.unitOf(it.id) }
    fun unitDone(u: PlanUnit) = u.lessons.count { it.id in done }
}

@Serializable
data class LessonsBook(val classes: List<SchoolClass> = emptyList()) {
    companion object {
        fun default() = LessonsBook(listOf(
            SchoolClass(name = "1BAC 1", planId = "bac1"),
            SchoolClass(name = "1BAC 2", planId = "bac1"),
            SchoolClass(name = "2BAC 1", planId = "bac2"),
            SchoolClass(name = "2BAC 2", planId = "bac2"),
        ))
    }
}

class ProgressStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun load(): LessonsBook {
        if (!file.exists()) return LessonsBook.default()
        return try {
            json.decodeFromString(LessonsBook.serializer(), file.readText())
        } catch (e: Exception) {
            file.copyTo(File(file.parentFile, file.name + ".broken-" + System.currentTimeMillis()), overwrite = true)
            LessonsBook.default()
        }
    }

    @Synchronized
    fun save(book: LessonsBook) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(LessonsBook.serializer(), book))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }
}
