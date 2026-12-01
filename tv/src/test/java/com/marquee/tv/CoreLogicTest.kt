package com.marquee.tv

import com.marquee.tv.core.EpisodeMeta
import com.marquee.tv.core.EpisodeStatus
import com.marquee.tv.core.FoundFile
import com.marquee.tv.core.ItemType
import com.marquee.tv.core.Library
import com.marquee.tv.core.LibraryLogic
import com.marquee.tv.core.LibraryType
import com.marquee.tv.core.Meta
import com.marquee.tv.core.Parser
import com.marquee.tv.core.ParsedTitle
import com.marquee.tv.core.Progress
import com.marquee.tv.core.SeasonMeta
import com.marquee.tv.core.Settings
import com.marquee.tv.core.Source
import com.marquee.tv.core.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {

    @Test fun cleansReleaseNames() {
        assertEquals(ParsedTitle("The Matrix", 1999), Parser.cleanTitle("The.Matrix.1999.1080p.BluRay.x264-GRP.mkv"))
        assertEquals(ParsedTitle("Parasite", 2019), Parser.cleanTitle("[YTS.MX] Parasite (2019) [1080p].mp4"))
        assertEquals(ParsedTitle("1917", 2019), Parser.cleanTitle("1917.2019.1080p.mkv"))
        assertEquals(ParsedTitle("Blade Runner 2049", 2017), Parser.cleanTitle("Blade.Runner.2049.2017.2160p.mkv"))
        assertEquals(ParsedTitle("2001 A Space Odyssey", 1968), Parser.cleanTitle("2001 A Space Odyssey (1968).mp4"))
        assertEquals(ParsedTitle("The Dark Knight", 2008), Parser.cleanTitle("the.dark.knight.2008.mkv"))
        assertEquals(ParsedTitle("Amélie", null), Parser.cleanTitle("Amélie.mkv"))
    }

    @Test fun moviesFromFoldersAndParts() {
        assertEquals(Parser.MovieFile("Inception", 2010, null), Parser.classify("Inception (2010)/movie.mkv", LibraryType.MOVIES))
        assertEquals(Parser.MovieFile("Kill Bill Vol 1", 2003, 2), Parser.classify("Kill Bill (2003)/Kill.Bill.Vol.1.CD2.avi", LibraryType.MOVIES))
        assertTrue(Parser.classify("Some.Movie.2014.1080p.mkv", LibraryType.AUTO) is Parser.MovieFile)
        assertTrue(Parser.classify("Movie.Name.2010.1920x1080.mkv", LibraryType.AUTO) is Parser.MovieFile)
    }

    private fun ep(path: String, type: LibraryType = LibraryType.AUTO): List<Any?> {
        val c = Parser.classify(path, type) as Parser.EpisodeFile
        return listOf(c.show, c.season, c.episode, c.episodeEnd)
    }

    @Test fun episodesInCommonNamingStyles() {
        assertEquals(listOf("Breaking Bad", 1, 2, 2), ep("Breaking Bad/Season 1/Breaking.Bad.S01E02.720p.mkv", LibraryType.SERIES))
        assertEquals(listOf("Breaking Bad", 2, 5, 5), ep("Breaking Bad/Season 2/05 - Breakage.mkv", LibraryType.SERIES))
        assertEquals(listOf("Game of Thrones", 3, 9, 10), ep("Game.of.Thrones.S03E09E10.mkv"))
        assertEquals(listOf("Lost", 1, 1, 2), ep("Lost.S01E01-E02.mkv"))
        assertEquals(listOf("The Office (US)", 2, 5, 5), ep("The Office (US)/S02/the.office.us.2x05.halloween.avi"))
        assertEquals(listOf("Friends", 3, 4, 4), ep("Friends/Season 03/Episode 4.mp4"))
        assertEquals(listOf("Naruto", 1, 12, 12), ep("Naruto/Naruto - 012 [1080p].mkv", LibraryType.SERIES))
        assertEquals(listOf("Dark", 0, 1, 1), ep("Dark/Specials/Dark.S00E01.mkv", LibraryType.SERIES))
        assertEquals(listOf("Sherlock", 1, 3, 3), ep("Sherlock - Season 1 Episode 3.mkv"))
    }

    // ------------------------------------------------------------ library

    private val series = Source("src1", SourceKind.LOCAL, LibraryType.SERIES, "/storage/USB/Series", "Series")
    private val movies = Source("src2", SourceKind.LOCAL, LibraryType.MOVIES, "/storage/USB/Movies", "Movies")
    private fun f(source: Source, rel: String, size: Long = 500_000_000) = FoundFile(source, "file://${source.path}/$rel", rel, size, 0)

    private fun library(): Library {
        val found = listOf(
            f(series, "Breaking Bad/Season 1/Breaking.Bad.S01E01.mkv"),
            f(series, "Breaking Bad/Season 1/Breaking.Bad.S01E02.mkv"),
            f(series, "Breaking Bad/Season 1/Breaking.Bad.S01E02.1080p.mkv", 900_000_000),
            f(series, "Breaking Bad/Season 1/Breaking.Bad.S01E03E04.mkv"),
            f(series, "Breaking Bad/Season 1/Breaking.Bad.S01E06.mkv"),
            f(series, "Breaking Bad/Season 1/Sample/sample.mkv", 1000),
            f(movies, "Kill Bill (2003)/Kill.Bill.Vol.1.CD1.mp4"),
            f(movies, "Kill Bill (2003)/Kill.Bill.Vol.1.CD2.mp4"),
            f(movies, "Inception.2010.mkv"),
        )
        val lib = LibraryLogic.build(found, Library())
        val meta = Meta(
            "tmdb", "1396", "Breaking Bad", status = "Ended",
            seasons = listOf(
                SeasonMeta(1, "Season 1", episodes = (1..7).map { EpisodeMeta(1, it, "Ep $it", airDate = "2008-01-${10 + it}") }),
                SeasonMeta(2, "Season 2", episodes = (1..3).map { EpisodeMeta(2, it, "Ep $it", airDate = "2009-03-0$it") }),
                SeasonMeta(3, "Season 3", episodes = listOf(EpisodeMeta(3, 1, "Future", airDate = "2099-01-01"), EpisodeMeta(3, 2, "No date"))),
            ),
        )
        return lib.copy(items = lib.items.map { if (it.type == ItemType.SHOW) it.copy(meta = meta) else it })
    }

    @Test fun groupsFilesIntoMoviesAndShows() {
        val lib = library()
        assertEquals(listOf("Breaking Bad", "Inception", "Kill Bill Vol 1"), lib.items.map { it.title }.sorted())
        val kb = lib.items.first { it.title == "Kill Bill Vol 1" }
        assertEquals(listOf(1, 2), kb.fileIds.map { lib.files.getValue(it).part })
        // The sample file is ignored.
        assertEquals(8, lib.files.size)
    }

    @Test fun marksMissingAndUpcomingEpisodes() {
        val lib = library()
        val show = lib.items.first { it.type == ItemType.SHOW }
        val seasons = LibraryLogic.seasons(show, lib, Settings(), today = "2026-12-01")
        val s1 = seasons.first { it.number == 1 }
        assertEquals(listOf(EpisodeStatus.AVAILABLE, EpisodeStatus.AVAILABLE, EpisodeStatus.AVAILABLE, EpisodeStatus.AVAILABLE,
            EpisodeStatus.MISSING, EpisodeStatus.AVAILABLE, EpisodeStatus.MISSING), s1.episodes.map { it.status })
        // E03E04 is one file covering two episodes.
        assertEquals(s1.episodes[2].fileId, s1.episodes[3].fileId)
        // Two copies of E02: the bigger one plays.
        assertEquals(900_000_000, lib.files.getValue(s1.episodes[1].fileId!!).size)
        assertEquals(1, s1.episodes[1].alternateFileIds.size)
        assertTrue(seasons.first { it.number == 2 }.episodes.all { it.status == EpisodeStatus.MISSING })
        assertEquals(listOf(EpisodeStatus.UPCOMING, EpisodeStatus.UPCOMING), seasons.first { it.number == 3 }.episodes.map { it.status })

        val counts = LibraryLogic.counts(show, lib, Settings())
        assertEquals(5, counts.missing)

        // "Only gaps in seasons I have": season 2 no longer counts.
        val owned = LibraryLogic.counts(show, lib, Settings(missingOnlyOwnedSeasons = true))
        assertEquals(2, owned.missing)
    }

    @Test fun guessesMissingEpisodesWithoutOnlineInfo() {
        val lib = library()
        val show = lib.items.first { it.type == ItemType.SHOW }.copy(meta = null)
        val s1 = LibraryLogic.seasons(show, lib, Settings()).first()
        assertEquals((1..6).toList(), s1.episodes.map { it.episode })
        assertTrue(s1.episodes.first { it.episode == 5 }.guessed)
    }

    @Test fun nextUpAndContinueWatching() {
        val lib = library()
        val show = lib.items.first { it.type == ItemType.SHOW }
        val eps = LibraryLogic.seasons(show, lib, Settings()).first().episodes
        assertEquals(eps[0].fileId, LibraryLogic.nextUp(show, lib, Settings(), emptyMap())!!.episode.fileId)

        val watchedFirst = mapOf(eps[0].fileId!! to Progress(0, 2_800_000, true, 100))
        assertEquals(eps[1].fileId, LibraryLogic.nextUp(show, lib, Settings(), watchedFirst)!!.episode.fileId)

        val halfway = watchedFirst + (eps[1].fileId!! to Progress(600_000, 2_800_000, false, 200))
        val up = LibraryLogic.nextUp(show, lib, Settings(), halfway)!!
        assertEquals(eps[1].fileId, up.episode.fileId)
        assertEquals(600_000L, up.resumeAt)

        val row = LibraryLogic.continueWatching(lib, Settings(), halfway).single()
        assertEquals(show.id, row.item.id)

        // After E03E04 (one file) comes E06.
        val ctx = LibraryLogic.playContext(eps[2].fileId!!, lib, Settings())!!
        assertEquals(eps[5].fileId, ctx.next!!.first)
        assertNull(LibraryLogic.playContext(eps[5].fileId!!, lib, Settings())!!.next)
    }

    @Test fun keepsDownloadedInfoAcrossRescans() {
        val lib = library()
        val again = LibraryLogic.build(listOf(f(series, "Breaking Bad/Season 1/Breaking.Bad.S01E01.mkv")), lib)
        assertEquals("1396", again.items.single().meta?.providerId)
    }
}
