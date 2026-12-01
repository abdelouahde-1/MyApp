package com.marquee.tv.core

import java.security.MessageDigest
import java.time.LocalDate

/** A video file as found on disk or on the network, before it is sorted. */
data class FoundFile(
    val source: Source,
    val uri: String,
    val relPath: String,
    val size: Long,
    val modified: Long,
    val subtitles: List<SubtitleFile> = emptyList(),
)

fun shortHash(s: String): String =
    MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(12)

enum class EpisodeStatus { AVAILABLE, MISSING, UPCOMING, NOT_OWNED }

data class EpisodeView(
    val season: Int,
    val episode: Int,
    val title: String,
    val overview: String,
    val still: String?,
    val airDate: String?,
    val runtime: Int?,
    val status: EpisodeStatus,
    val fileId: String?,
    val alternateFileIds: List<String> = emptyList(),
    /** Missing guessed from a gap in the numbering (no online episode list). */
    val guessed: Boolean = false,
    val unsorted: Boolean = false,
)

data class Counts(val available: Int = 0, val missing: Int = 0, val upcoming: Int = 0) {
    operator fun plus(o: Counts) = Counts(available + o.available, missing + o.missing, upcoming + o.upcoming)
}

data class SeasonView(
    val number: Int,
    val name: String,
    val overview: String,
    val poster: String?,
    val episodes: List<EpisodeView>,
) {
    val counts: Counts
        get() = Counts(
            episodes.count { it.status == EpisodeStatus.AVAILABLE },
            episodes.count { it.status == EpisodeStatus.MISSING },
            episodes.count { it.status == EpisodeStatus.UPCOMING },
        )
}

object LibraryLogic {

    /** Sorts found files into movies and shows, keeping info already downloaded for known items. */
    fun build(found: List<FoundFile>, previous: Library, now: Long = System.currentTimeMillis()): Library {
        val files = LinkedHashMap<String, MediaFile>()
        data class MovieAcc(val id: String, val parsed: ParsedTitle, val fileIds: MutableList<String> = mutableListOf())
        data class ShowAcc(val id: String, var parsed: ParsedTitle, val episodes: MutableList<LocalEpisode> = mutableListOf())
        val movies = LinkedHashMap<String, MovieAcc>()
        val shows = LinkedHashMap<String, ShowAcc>()

        for (f in found) {
            val parts = f.relPath.split('/')
            val name = parts.last()
            if (Parser.isSample(name, f.size) || Parser.isExtrasPath(parts.dropLast(1))) continue
            val fileId = "f" + shortHash(f.uri)
            when (val c = Parser.classify(f.relPath, f.source.type)) {
                is Parser.MovieFile -> {
                    if (c.title.isEmpty()) continue
                    val id = "m" + shortHash("${Parser.normalizeKey(c.title)}|${c.year ?: ""}")
                    movies.getOrPut(id) { MovieAcc(id, ParsedTitle(c.title, c.year)) }.fileIds += fileId
                    files[fileId] = MediaFile(fileId, f.source.id, f.uri, f.relPath, f.size, f.modified, f.subtitles, id, c.part)
                }
                is Parser.EpisodeFile -> {
                    if (c.show.isEmpty()) continue
                    val id = "s" + shortHash(Parser.normalizeKey(c.show))
                    val acc = shows.getOrPut(id) { ShowAcc(id, ParsedTitle(c.show, c.showYear)) }
                    if (acc.parsed.year == null && c.showYear != null) acc.parsed = acc.parsed.copy(year = c.showYear)
                    acc.episodes += LocalEpisode(fileId, c.season, c.episode, c.episodeEnd ?: c.episode, c.title)
                    files[fileId] = MediaFile(fileId, f.source.id, f.uri, f.relPath, f.size, f.modified, f.subtitles, id)
                }
            }
        }

        val old = previous.items.associateBy { it.id }
        val items = mutableListOf<Item>()
        for (m in movies.values) {
            m.fileIds.sortWith(compareBy<String> { files[it]?.part ?: 0 }.thenBy { files[it]?.relPath })
            val prev = old[m.id]
            items += Item(m.id, ItemType.MOVIE, m.parsed, fileIds = m.fileIds, firstSeen = prev?.firstSeen ?: now, meta = prev?.meta, metaError = prev?.metaError)
        }
        for (s in shows.values) {
            val prev = old[s.id]
            items += Item(s.id, ItemType.SHOW, s.parsed, fileIds = s.episodes.map { it.fileId }, episodes = s.episodes,
                firstSeen = prev?.firstSeen ?: now, meta = prev?.meta, metaError = prev?.metaError)
        }
        return Library(items, files, now)
    }

    /** Merges the online episode list with the files on disk: available / missing / not aired yet. */
    fun seasons(show: Item, library: Library, settings: Settings, today: String = LocalDate.now().toString()): List<SeasonView> {
        val files = library.files
        val local = LinkedHashMap<Pair<Int, Int>, MutableList<LocalEpisode>>()
        for (le in show.episodes) {
            val e1 = le.episode ?: continue
            for (e in e1..(le.episodeEnd ?: e1)) local.getOrPut(le.season to e) { mutableListOf() } += le
        }
        val owned = show.episodes.map { it.season }.toSet()
        val seasons = LinkedHashMap<Int, Triple<SeasonMeta?, MutableList<EpisodeView>, String>>()
        fun ensure(n: Int, meta: SeasonMeta? = null) =
            seasons.getOrPut(n) { Triple(meta, mutableListOf(), meta?.name ?: if (n == 0) "Specials" else "Season $n") }

        // Several copies of one episode (720p and 1080p): play the biggest.
        fun pick(entries: List<LocalEpisode>) = entries.map { it.fileId }.distinct().sortedByDescending { files[it]?.size ?: 0 }

        for (ms in show.meta?.seasons.orEmpty()) {
            if (ms.number == 0 && !settings.includeSpecials && 0 !in owned) continue
            val list = ensure(ms.number, ms).second
            for (me in ms.episodes) {
                val key = me.season to me.episode
                val entries = local.remove(key)
                var status = when {
                    entries != null -> EpisodeStatus.AVAILABLE
                    me.airDate != null && me.airDate <= today -> EpisodeStatus.MISSING
                    else -> EpisodeStatus.UPCOMING
                }
                if (status == EpisodeStatus.MISSING && (ms.number == 0 || (settings.missingOnlyOwnedSeasons && ms.number !in owned))) {
                    status = EpisodeStatus.NOT_OWNED
                }
                val ids = entries?.let(::pick).orEmpty()
                list += EpisodeView(me.season, me.episode, me.title.ifBlank { "Episode ${me.episode}" }, me.overview, me.still, me.airDate,
                    me.runtime, status, ids.firstOrNull(), ids.drop(1))
            }
        }

        // Files the online list doesn't know (or no online info at all).
        for ((key, entries) in local) {
            val (season, episode) = key
            val first = entries.first()
            val ids = pick(entries)
            val range = if ((first.episodeEnd ?: episode) != first.episode) "–${first.episodeEnd}" else ""
            ensure(season).second += EpisodeView(season, episode, first.title ?: "Episode ${first.episode}$range", "", null, null, null,
                EpisodeStatus.AVAILABLE, ids.first(), ids.drop(1))
        }

        // Without online info, gaps in the numbering are the best guess for missing episodes.
        if (show.meta == null) {
            for ((n, triple) in seasons) {
                val have = triple.second.map { it.episode }.toSet()
                val max = have.maxOrNull() ?: 0
                for (e in 1 until max) if (e !in have) {
                    triple.second += EpisodeView(n, e, "Episode $e", "", null, null, null, EpisodeStatus.MISSING, null, guessed = true)
                }
            }
        }

        val result = seasons.map { (n, t) ->
            SeasonView(n, t.third, t.first?.overview.orEmpty(), t.first?.poster, t.second.sortedBy { it.episode })
        }.filter { it.episodes.isNotEmpty() }
            .sortedWith(compareBy<SeasonView> { it.number == 0 }.thenBy { it.number })
            .toMutableList()

        val unsorted = show.episodes.filter { it.episode == null }
        if (unsorted.isNotEmpty()) {
            result += SeasonView(-1, "Other videos", "Files without an episode number.", null, unsorted.mapIndexed { i, u ->
                EpisodeView(u.season, i + 1, u.title ?: files[u.fileId]?.name ?: "Video", "", null, null, null,
                    EpisodeStatus.AVAILABLE, u.fileId, unsorted = true)
            })
        }
        return result
    }

    fun counts(show: Item, library: Library, settings: Settings): Counts =
        seasons(show, library, settings).filter { it.number >= 0 }.fold(Counts()) { acc, s -> acc + s.counts }

    data class NextUp(val episode: EpisodeView, val resumeAt: Long?)

    /** The episode "Play" starts for a series: resume the last one, or the one after the last watched. */
    fun nextUp(show: Item, library: Library, settings: Settings, progress: Map<String, Progress>): NextUp? {
        val playable = seasons(show, library, settings).filter { it.number > 0 }.flatMap { it.episodes }.filter { it.fileId != null }
            .distinctBy { it.fileId }
        if (playable.isEmpty()) return null
        val lastIdx = playable.indices.maxByOrNull { progress[playable[it].fileId]?.updatedAt ?: 0L }
            ?.takeIf { progress[playable[it].fileId]?.updatedAt != null } ?: return NextUp(playable.first(), null)
        val last = playable[lastIdx]
        val p = progress.getValue(last.fileId!!)
        if (!p.watched) return NextUp(last, p.position.takeIf { it > 30_000 })
        return playable.getOrNull(lastIdx + 1)?.let { NextUp(it, null) }
    }

    data class ContinueEntry(val item: Item, val fileId: String, val episode: EpisodeView?, val progress: Progress?, val updatedAt: Long)

    fun continueWatching(library: Library, settings: Settings, progress: Map<String, Progress>): List<ContinueEntry> {
        val rows = mutableListOf<ContinueEntry>()
        for (item in library.items) {
            if (item.type == ItemType.MOVIE) {
                val best = item.fileIds.mapNotNull { id -> progress[id]?.let { id to it } }
                    .filter { !it.second.watched && it.second.position > 30_000 }
                    .maxByOrNull { it.second.updatedAt } ?: continue
                rows += ContinueEntry(item, best.first, null, best.second, best.second.updatedAt)
            } else {
                val latest = item.fileIds.maxOfOrNull { progress[it]?.updatedAt ?: 0L } ?: 0L
                if (latest == 0L) continue
                val up = nextUp(item, library, settings, progress) ?: continue
                rows += ContinueEntry(item, up.episode.fileId!!, up.episode, if (up.resumeAt != null) progress[up.episode.fileId] else null, latest)
            }
        }
        return rows.sortedByDescending { it.updatedAt }.take(20)
    }

    data class PlayContext(val title: String, val subtitle: String, val next: Pair<String, String>?)

    /** Title for the player and what plays after this file. */
    fun playContext(fileId: String, library: Library, settings: Settings): PlayContext? {
        val file = library.files[fileId] ?: return null
        val item = library.items.firstOrNull { it.id == file.itemId } ?: return null
        if (item.type == ItemType.MOVIE) {
            val idx = item.fileIds.indexOf(fileId)
            val next = item.fileIds.getOrNull(idx + 1)?.let { it to "Part ${idx + 2}" }
            val sub = if (item.fileIds.size > 1) "Part ${idx + 1} of ${item.fileIds.size}" else item.year?.toString().orEmpty()
            return PlayContext(item.title, sub, next)
        }
        val all = seasons(item, library, settings).flatMap { it.episodes }.filter { it.fileId != null }
        val idx = all.indexOfFirst { it.fileId == fileId || fileId in it.alternateFileIds }
        if (idx < 0) return PlayContext(item.title, file.name, null)
        val ep = all[idx]
        var n = idx + 1
        while (n < all.size && all[n].fileId == ep.fileId) n++
        val next = all.getOrNull(n)?.takeIf { !it.unsorted && it.season >= 0 }
        return PlayContext(
            item.title,
            if (ep.unsorted) ep.title else "S${ep.season}:E${ep.episode}  ${ep.title}",
            next?.let { it.fileId!! to "S${it.season}:E${it.episode}  ${it.title}" },
        )
    }

    fun isWatched(item: Item, progress: Map<String, Progress>) =
        item.fileIds.isNotEmpty() && item.fileIds.all { progress[it]?.watched == true }
}
