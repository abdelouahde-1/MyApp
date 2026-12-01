package com.marquee.tv.data

import android.content.Context
import com.marquee.tv.core.FoundFile
import com.marquee.tv.core.Item
import com.marquee.tv.core.ItemType
import com.marquee.tv.core.Library
import com.marquee.tv.core.LibraryLogic
import com.marquee.tv.core.Meta
import com.marquee.tv.core.Override
import com.marquee.tv.core.Progress
import com.marquee.tv.core.Settings
import com.marquee.tv.core.SourceKind
import com.marquee.tv.metadata.Candidate
import com.marquee.tv.metadata.HttpException
import com.marquee.tv.metadata.Tmdb
import com.marquee.tv.metadata.TvMaze
import com.marquee.tv.sources.LocalFiles
import com.marquee.tv.sources.Smb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

data class ScanState(
    val running: Boolean = false,
    val message: String = "",
    val done: Int = 0,
    val total: Int = 0,
    val errors: List<String> = emptyList(),
)

/** Endpoints, overridable in tests. */
data class Endpoints(val tmdbApi: String = Tmdb.API, val tmdbImages: String = Tmdb.IMG, val tvmazeApi: String = TvMaze.API)

/** Everything the app knows: settings, the library, watch progress. Saved as JSON in the app's private folder. */
class Repository(private val context: Context, private val dir: File = context.filesDir, var endpoints: Endpoints = Endpoints()) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _settings = MutableStateFlow(load("settings.json", Settings.serializer()) ?: Settings())
    private val _library = MutableStateFlow(load("library.json", Library.serializer()) ?: Library())
    private val _progress = MutableStateFlow(load("progress.json", MapSerializer(String.serializer(), Progress.serializer())) ?: emptyMap())
    private val _overrides = MutableStateFlow(load("overrides.json", MapSerializer(String.serializer(), Override.serializer())) ?: emptyMap())
    private val _scan = MutableStateFlow(ScanState())

    val settings: StateFlow<Settings> = _settings.asStateFlow()
    val library: StateFlow<Library> = _library.asStateFlow()
    val progress: StateFlow<Map<String, Progress>> = _progress.asStateFlow()
    val overrides: StateFlow<Map<String, Override>> = _overrides.asStateFlow()
    val scan: StateFlow<ScanState> = _scan.asStateFlow()

    init {
        Smb.sourceLookup = { id -> _settings.value.sources.firstOrNull { it.id == id } }
    }

    // ------------------------------------------------------------ persistence

    private fun <T> load(name: String, serializer: KSerializer<T>): T? =
        runCatching { json.decodeFromString(serializer, File(dir, name).readText()) }.getOrNull()

    @Synchronized
    private fun <T> save(name: String, serializer: KSerializer<T>, value: T) {
        val tmp = File(dir, "$name.tmp")
        tmp.writeText(json.encodeToString(serializer, value))
        tmp.renameTo(File(dir, name))
    }

    private fun saveLibrary() = save("library.json", Library.serializer(), _library.value)

    fun updateSettings(change: (Settings) -> Settings) {
        val before = _settings.value
        val after = change(before)
        _settings.value = after
        save("settings.json", Settings.serializer(), after)
        val keyOrLanguage = before.tmdbApiKey != after.tmdbApiKey || before.language != after.language
        if (keyOrLanguage || before.sources != after.sources) startScan(force = keyOrLanguage)
    }

    // ------------------------------------------------------------ providers

    fun tmdb(): Tmdb? = _settings.value.tmdbApiKey.takeIf { it.isNotBlank() }
        ?.let { Tmdb(it, _settings.value.language, endpoints.tmdbApi, endpoints.tmdbImages) }
    fun tvmaze() = TvMaze(endpoints.tvmazeApi)

    suspend fun searchOnline(type: ItemType, query: String, year: Int?): List<Candidate> {
        val tmdb = tmdb()
        return if (type == ItemType.MOVIE) {
            tmdb?.searchMovies(query, year) ?: throw IllegalStateException("Add a TMDB key in Settings to search for movies.")
        } else coroutineScopeAsync {
            val a = async { runCatching { tmdb?.searchShows(query, year) }.getOrNull().orEmpty() }
            val b = async { runCatching { tvmaze().searchShows(query) }.getOrNull().orEmpty() }
            a.await() + b.await()
        }
    }

    private suspend fun <T> coroutineScopeAsync(block: suspend CoroutineScope.() -> T): T = kotlinx.coroutines.coroutineScope(block)

    private suspend fun fetchMeta(item: Item, override: Override?): Meta? {
        val tmdb = tmdb()
        return if (item.type == ItemType.MOVIE) {
            when {
                override?.providerId != null -> tmdb?.movieDetails(override.providerId)
                tmdb == null -> null
                else -> tmdb.findMovie(item.parsed.title, item.parsed.year)
            }
        } else {
            val provider = when (override?.provider) {
                "tvmaze" -> tvmaze()
                "tmdb" -> tmdb ?: tvmaze()
                else -> tmdb ?: tvmaze()
            }
            if (override?.providerId != null) provider.showDetails(override.providerId)
            else provider.findShow(item.parsed.title, item.parsed.year)
        }
    }

    private fun needsMeta(item: Item, override: Override?, force: Boolean): Boolean {
        if (override?.none == true) return false
        val meta = item.meta ?: return true
        if (force) return true
        if (override?.providerId != null && (meta.providerId != override.providerId || meta.provider != override.provider)) return true
        if (item.type == ItemType.SHOW) {
            // Ongoing series get new episodes: refresh every 3 days; finished ones monthly.
            val ended = meta.status?.contains(Regex("ended|cancel", RegexOption.IGNORE_CASE)) == true
            return System.currentTimeMillis() - meta.fetchedAt > (if (ended) 30L else 3L) * 86_400_000
        }
        return false
    }

    // ------------------------------------------------------------ scanning

    private var scanJob: Job? = null

    fun startScan(force: Boolean = false, onlyItemIds: Set<String>? = null): Job {
        scanJob?.takeIf { it.isActive }?.let { return it }
        return scope.launch { runScan(force, onlyItemIds) }.also { scanJob = it }
    }

    suspend fun scanNow(force: Boolean = false, onlyItemIds: Set<String>? = null) {
        scanJob?.join()
        withContext(Dispatchers.IO) { runScan(force, onlyItemIds) }
    }

    private suspend fun runScan(force: Boolean, onlyItemIds: Set<String>?) {
        val errors = mutableListOf<String>()
        _scan.value = ScanState(running = true, message = "Looking for videos…")
        try {
            val found = mutableListOf<FoundFile>()
            val sources = _settings.value.sources
            val unreachable = mutableSetOf<String>()
            for (source in sources) {
                try {
                    val files = when (source.kind) {
                        SourceKind.LOCAL -> LocalFiles.scan(context, source) { _scan.update { s -> s.copy(message = "Scanning $it…") } }
                        SourceKind.SMB -> Smb.scan(source) { _scan.update { s -> s.copy(message = "Scanning $it…") } }
                    }
                    if (files.isEmpty() && source.kind == SourceKind.LOCAL && !File(source.path).exists()) {
                        unreachable += source.id
                        errors += "Not connected: ${source.label} (${source.displayPath})"
                    }
                    found += files
                } catch (e: Exception) {
                    unreachable += source.id
                    errors += "${source.label}: ${if (source.kind == SourceKind.SMB) Smb.friendlyError(e) else e.message}"
                }
            }

            val previous = _library.value
            var lib = LibraryLogic.build(found, previous)
            // A NAS that is switched off or a USB drive that is unplugged: keep its titles instead of forgetting them.
            if (unreachable.isNotEmpty()) {
                val keptFiles = previous.files.filterValues { it.sourceId in unreachable }
                val keptItems = previous.items.filter { item -> item.fileIds.isNotEmpty() && item.fileIds.all { keptFiles.containsKey(it) } }
                    .filter { kept -> lib.items.none { it.id == kept.id } }
                lib = lib.copy(items = lib.items + keptItems, files = lib.files + keptFiles)
            }
            _library.value = lib
            saveLibrary()

            val overrides = _overrides.value
            val todo = lib.items.filter { (onlyItemIds == null || it.id in onlyItemIds) && needsMeta(it, overrides[it.id], force || onlyItemIds != null) }
            _scan.update { it.copy(message = "Getting posters and info…", done = 0, total = todo.size) }
            if (tmdb() == null && todo.any { it.type == ItemType.MOVIE }) {
                errors += "Movies: add a free TMDB key in Settings to get posters and info for movies."
            }
            val done = AtomicInteger()
            val limit = Semaphore(4)
            var netError: String? = null
            todo.map { item ->
                scope.async {
                    limit.withPermit {
                        val result = try {
                            val meta = fetchMeta(item, overrides[item.id])
                            if (meta != null) item.copy(meta = meta, metaError = null)
                            else if (item.type == ItemType.SHOW || tmdb() != null) item.copy(metaError = "No match found online") else item
                        } catch (e: Exception) {
                            netError = if (e is HttpException && e.code == 401) "TMDB rejected the API key. Check it in Settings."
                            else "Couldn't get info online (${e.message ?: e.javaClass.simpleName}). Is the TV connected to the internet?"
                            item.copy(metaError = e.message)
                        }
                        _library.update { l -> l.copy(items = l.items.map { if (it.id == result.id) result else it }) }
                        val n = done.incrementAndGet()
                        _scan.update { it.copy(done = n, message = "Got info for ${result.title}") }
                        if (n % 10 == 0) saveLibrary()
                    }
                }
            }.awaitAll()
            netError?.let { errors += it }
            saveLibrary()
            val movies = lib.items.count { it.type == ItemType.MOVIE }
            _scan.value = ScanState(false, "$movies movies, ${lib.items.size - movies} series", errors = errors)
        } catch (e: Exception) {
            _scan.value = ScanState(false, "Scan failed: ${e.message}", errors = errors + (e.message ?: e.toString()))
        }
    }

    // ------------------------------------------------------------ fix match

    suspend fun setMatch(itemId: String, override: Override?) {
        val map = _overrides.value.toMutableMap()
        if (override == null) map.remove(itemId) else map[itemId] = override
        _overrides.value = map
        save("overrides.json", MapSerializer(String.serializer(), Override.serializer()), map)
        if (override?.none == true) {
            _library.update { l -> l.copy(items = l.items.map { if (it.id == itemId) it.copy(meta = null) else it }) }
            saveLibrary()
        } else {
            scanNow(force = true, onlyItemIds = setOf(itemId))
        }
    }

    // ------------------------------------------------------------ progress

    fun saveProgress(fileId: String, positionMs: Long, durationMs: Long) {
        if (durationMs <= 0) return
        val prev = _progress.value[fileId]
        val watched = positionMs.toDouble() / durationMs > 0.92 || (durationMs > 600_000 && durationMs - positionMs < 120_000)
        val p = Progress(
            position = if (watched) 0 else positionMs,
            duration = durationMs,
            watched = watched || (prev?.watched == true && positionMs < 30_000),
            updatedAt = System.currentTimeMillis(),
        )
        _progress.update { it + (fileId to p) }
        save("progress.json", MapSerializer(String.serializer(), Progress.serializer()), _progress.value)
    }

    fun setWatched(fileIds: Collection<String>, watched: Boolean) {
        _progress.update { map ->
            val m = map.toMutableMap()
            for (id in fileIds) {
                if (watched) m[id] = Progress(0, m[id]?.duration ?: 0, true, System.currentTimeMillis()) else m.remove(id)
            }
            m
        }
        save("progress.json", MapSerializer(String.serializer(), Progress.serializer()), _progress.value)
    }
}
