package com.marquee.tv.core

import java.text.Normalizer
import java.util.Locale

/** Turns messy file and folder names into clean titles, years, seasons and episodes. */
object Parser {
    val VIDEO_EXTENSIONS = setOf(
        "mkv", "mp4", "m4v", "avi", "mov", "webm", "wmv", "ts", "m2ts", "mpg", "mpeg", "flv", "ogv", "3gp", "divx", "vob",
    )
    val SUBTITLE_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa")

    fun extension(name: String) = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
    fun isVideo(name: String) = extension(name) in VIDEO_EXTENSIONS
    fun isSubtitle(name: String) = extension(name) in SUBTITLE_EXTENSIONS

    private val JUNK = setOf(
        "2160p", "1080p", "1080i", "720p", "576p", "480p", "360p", "4k", "uhd", "hdr", "hdr10", "dv", "dolby",
        "bluray", "blu-ray", "bdrip", "brrip", "bdremux", "remux", "webrip", "web-dl", "webdl", "web", "hdtv",
        "hdrip", "dvdrip", "dvdscr", "dvd", "dvd5", "dvd9", "hdcam", "cam", "ts", "telesync", "screener", "r5",
        "x264", "x265", "h264", "h265", "h.264", "h.265", "hevc", "avc", "xvid", "divx", "10bit", "8bit",
        "aac", "aac2", "ac3", "dts", "dts-hd", "truehd", "atmos", "ddp", "dd5", "eac3", "flac", "mp3",
        "5.1", "7.1", "2.0", "proper", "repack", "internal", "limited", "extended", "unrated", "uncut",
        "remastered", "directors", "director's", "dc", "imax", "theatrical", "multi", "multisub", "dual",
        "dubbed", "subbed", "vostfr", "truefrench", "french", "vf", "vff", "nf", "amzn", "dsnp", "hmax",
        "atvp", "hulu", "complete", "yify", "yts", "rarbg", "eztv", "ettv", "psa", "tigole", "qxr",
    )
    private val YEAR = Regex("^(19[2-9]\\d|20[0-4]\\d)$")
    private val SMALL_WORDS = setOf("a", "an", "the", "and", "or", "of", "in", "on", "at", "to", "for", "vs", "de", "la", "le")

    fun stripExtension(name: String): String {
        val ext = extension(name)
        return if (ext in VIDEO_EXTENSIONS || ext in SUBTITLE_EXTENSIONS) name.dropLast(ext.length + 1) else name
    }

    private fun titleCase(s: String): String {
        if (s != s.lowercase() && s != s.uppercase()) return s
        return s.lowercase().split(' ').mapIndexed { i, w ->
            if (i > 0 && w in SMALL_WORDS) w else w.replaceFirstChar { it.titlecase(Locale.ROOT) }
        }.joinToString(" ")
    }

    private fun tidy(s: String) = s.replace(Regex("\\s+"), " ")
        .replace(Regex("^[\\s\\-–_.,:;]+|[\\s\\-–_.,:;(\\[]+$"), "").trim()

    private fun bare(token: String) = token.trim('(', ')', '[', ']')

    /** "The.Matrix.1999.1080p.BluRay.x264-GRP" -> ("The Matrix", 1999) */
    fun cleanTitle(raw: String): ParsedTitle {
        var name = stripExtension(raw)
        name = name.replace(Regex("\\[[^\\]]*\\]"), " ").replace(Regex("\\{[^}]*\\}"), " ")
        name = name.replace(Regex("[._]+"), " ").replace(Regex("\\s+-\\s+"), " - ")
        val tokens = name.split(Regex("\\s+")).filter { it.isNotEmpty() }
        var year: Int? = null
        var cut = tokens.size
        for (i in tokens.indices) {
            val b = bare(tokens[i])
            val lower = b.lowercase()
            if (i > 0 && YEAR.matches(b)) {
                val next = tokens.drop(i + 1).map(::bare)
                val laterYear = next.indexOfFirst { YEAR.matches(it) }
                val junkBefore = laterYear >= 0 && next.take(laterYear).any { it.lowercase() in JUNK }
                if (laterYear != -1 && !junkBefore) continue
                year = b.toInt()
                cut = i
                break
            }
            if (i > 0 && (lower in JUNK || Regex("^\\d{3,4}p$").matches(lower) || Regex("^[xh]\\.?26[45]").containsMatchIn(lower))) {
                cut = i
                break
            }
        }
        var title = tidy(tokens.take(cut).joinToString(" "))
        title = tidy(title.replace(Regex("\\s*\\([^)]*$"), "").replace("()", ""))
        if (title.isEmpty() && year != null) {
            title = year.toString()
            year = null
        }
        return ParsedTitle(titleCase(title), year)
    }

    data class EpisodeMatch(val season: Int, val episode: Int, val episodeEnd: Int, val showPart: String, val titlePart: String)

    private val EPISODE_PATTERNS = listOf(
        Regex("(?:^|[^a-z0-9])s(\\d{1,2})[\\s._-]?e(\\d{1,3})(?:(?:[\\s._-]?e|-)(\\d{1,3}))?(?![0-9])", RegexOption.IGNORE_CASE),
        Regex("(?:^|[^a-z0-9])(\\d{1,2})x(\\d{2,3})(?:-(\\d{2,3}))?(?![0-9p])", RegexOption.IGNORE_CASE),
        Regex("season[\\s._-]*(\\d{1,2})[\\s._-]*(?:episode|ep)[\\s._-]*(\\d{1,3})", RegexOption.IGNORE_CASE),
    )
    private val SEASON_FOLDER = Regex("^(?:season|series|saison|staffel|temporada|s)[\\s._-]*(\\d{1,2})(?:\\D.*)?$", RegexOption.IGNORE_CASE)
    private val SPECIALS_FOLDER = Regex("^(specials?|extras?\\s*-?\\s*specials?)$", RegexOption.IGNORE_CASE)

    fun seasonFromFolder(name: String): Int? {
        val n = name.trim()
        if (SPECIALS_FOLDER.matches(n)) return 0
        return SEASON_FOLDER.matchEntire(n)?.groupValues?.get(1)?.toInt()
    }

    fun parseEpisodeName(fileName: String): EpisodeMatch? {
        val base = stripExtension(fileName)
        for (re in EPISODE_PATTERNS) {
            val m = re.find(base) ?: continue
            val season = m.groupValues[1].toInt()
            val episode = m.groupValues[2].toInt()
            var end = m.groupValues.getOrNull(3)?.takeIf { it.isNotEmpty() }?.toInt() ?: episode
            if (end < episode || end - episode > 5) end = episode
            val start = m.range.first + if (m.value.first().isLetterOrDigit()) 0 else 1
            return EpisodeMatch(season, episode, end, base.substring(0, start), base.substring(m.range.last + 1))
        }
        return null
    }

    data class LooseEpisode(val episode: Int, val titlePart: String, val showPart: String? = null)

    /** "E05", "Episode 5", "05 - Title", "Show - 05" */
    fun parseLooseEpisode(fileName: String): LooseEpisode? {
        val base = stripExtension(fileName).replace(Regex("\\[[^\\]]*\\]"), " ")
        Regex("(?:^|[^a-z])(?:e|ep|episode)[\\s._-]*(\\d{1,3})(?![0-9])", RegexOption.IGNORE_CASE).find(base)?.let {
            return LooseEpisode(it.groupValues[1].toInt(), base.substring(it.range.last + 1))
        }
        Regex("^(\\d{1,3})(?![0-9p])").find(base)?.let {
            return LooseEpisode(it.groupValues[1].toInt(), base.substring(it.range.last + 1))
        }
        Regex("\\s-\\s(\\d{1,3})(?![0-9p])").find(base)?.let {
            return LooseEpisode(it.groupValues[1].toInt(), base.substring(it.range.last + 1), base.substring(0, it.range.first))
        }
        return null
    }

    private fun cleanEpisodeTitle(part: String?): String? {
        if (part.isNullOrBlank()) return null
        val t = cleanTitle(part.trimStart(' ', '.', '_', '-')).title
        return t.takeIf { it.isNotEmpty() && !it.all(Char::isDigit) }
    }

    private val MULTIPART = Regex("(?:^|[\\s._-])(?:cd|disc|disk|part|pt)[\\s._-]?([1-9])(?![0-9])", RegexOption.IGNORE_CASE)
    fun partNumber(fileName: String) = MULTIPART.find(stripExtension(fileName))?.groupValues?.get(1)?.toInt()

    private val EXTRAS = Regex("^(extras?|featurettes?|behind[\\s._-]the[\\s._-]scenes|deleted[\\s._-]scenes|interviews?|trailers?|samples?|bonus|shorts?|other)$", RegexOption.IGNORE_CASE)
    fun isExtrasPath(dirs: List<String>) = dirs.any { EXTRAS.matches(it) }
    fun isSample(fileName: String, size: Long) =
        Regex("(^|[\\s._-])sample([\\s._-]|$)", RegexOption.IGNORE_CASE).containsMatchIn(stripExtension(fileName)) && size < 300L * 1024 * 1024

    sealed interface Classified
    data class MovieFile(val title: String, val year: Int?, val part: Int?) : Classified
    data class EpisodeFile(val show: String, val showYear: Int?, val season: Int, val episode: Int?, val episodeEnd: Int?, val title: String?) : Classified

    /** Decides whether a file (path relative to its library folder) is a movie or an episode. */
    fun classify(relPath: String, type: LibraryType): Classified {
        val parts = relPath.split('/', '\\').filter { it.isNotEmpty() }
        val fileName = parts.last()
        val dirs = parts.dropLast(1)

        if (type != LibraryType.MOVIES) {
            val ep = parseEpisodeName(fileName)
            val seasonDirIndex = dirs.indexOfLast { seasonFromFolder(it) != null }
            val folderSeason = if (seasonDirIndex >= 0) seasonFromFolder(dirs[seasonDirIndex]) else null
            var showFolder: String? = when {
                type == LibraryType.SERIES -> dirs.firstOrNull()?.takeIf { seasonFromFolder(it) == null }
                seasonDirIndex > 0 -> dirs[seasonDirIndex - 1]
                ep != null && dirs.isNotEmpty() -> dirs.last()
                else -> null
            }
            if (showFolder != null && seasonFromFolder(showFolder) != null) showFolder = null
            val fromFolder = showFolder?.let(::cleanTitle)?.takeIf { it.title.isNotEmpty() }
            val fromFile = ep?.showPart?.takeIf { it.isNotBlank() }?.let(::cleanTitle)?.takeIf { it.title.isNotEmpty() }

            if (ep != null) {
                val show = fromFolder ?: fromFile
                if (show != null) {
                    return EpisodeFile(show.title, show.year ?: fromFile?.year, ep.season, ep.episode, ep.episodeEnd, cleanEpisodeTitle(ep.titlePart))
                }
            }
            if (type == LibraryType.SERIES) {
                val loose = parseLooseEpisode(fileName)
                val show = fromFolder ?: loose?.showPart?.let(::cleanTitle) ?: cleanTitle(fileName)
                return EpisodeFile(
                    show.title, show.year, folderSeason ?: 1, loose?.episode, loose?.episode,
                    if (loose != null) cleanEpisodeTitle(loose.titlePart) else cleanTitle(fileName).title,
                )
            }
            if (folderSeason != null && fromFolder != null) {
                parseLooseEpisode(fileName)?.let { loose ->
                    return EpisodeFile(fromFolder.title, fromFolder.year, folderSeason, loose.episode, loose.episode, cleanEpisodeTitle(loose.titlePart))
                }
            }
        }

        val part = partNumber(fileName)
        val fromFile = cleanTitle(if (part != null) stripExtension(fileName).replace(MULTIPART, " ") else fileName)
        val fromDir = dirs.lastOrNull()?.let(::cleanTitle)
        var chosen = fromFile
        val generic = fromFile.title.isEmpty() ||
            Regex("^(movie|video|film|cd\\s?\\d|disc\\s?\\d|part\\s?\\d|vts.*|\\d+)$", RegexOption.IGNORE_CASE).matches(fromFile.title)
        if (fromDir != null && fromDir.title.isNotEmpty() && (generic || (fromDir.year != null && fromFile.year == null))) {
            val fileMoreSpecific = !generic && normalizeKey(fromFile.title).startsWith(normalizeKey(fromDir.title))
            chosen = if (fileMoreSpecific) ParsedTitle(fromFile.title, fromDir.year) else fromDir
        }
        return MovieFile(chosen.title, chosen.year ?: fromFile.year, part)
    }

    /** Key used to group files of the same movie or show. */
    fun normalizeKey(title: String): String =
        Normalizer.normalize(title.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace("&", "and")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .replace(Regex("^(the|a|an) "), "")
}
