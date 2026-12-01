package com.marquee.tv

import com.marquee.tv.metadata.HttpException
import com.marquee.tv.metadata.Tmdb
import com.marquee.tv.metadata.TvMaze
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A stand-in for TMDB and TVmaze with responses shaped like the real APIs. */
class FakeProviders : Dispatcher() {
    override fun dispatch(request: RecordedRequest): MockResponse {
        val url = request.requestUrl!!
        val path = url.encodedPath
        val q = (url.queryParameter("query") ?: url.queryParameter("q") ?: "").lowercase()
        fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)
        if (path.startsWith("/tmdb/") && url.queryParameter("api_key") != "goodkey" && request.getHeader("Authorization") == null) {
            return MockResponse().setResponseCode(401).setBody("""{"status_message":"Invalid API key"}""")
        }
        return when {
            path == "/tmdb/configuration" -> json("{}")
            path == "/tmdb/search/movie" && "matrix" in q -> json(
                """{"results":[
                  {"id":9999,"title":"The Matrix Reloaded","original_title":"The Matrix Reloaded","release_date":"2003-05-15","poster_path":"/r.jpg","popularity":40},
                  {"id":603,"title":"The Matrix","original_title":"The Matrix","release_date":"1999-03-31","poster_path":"/m.jpg","popularity":80}]}""",
            )
            path == "/tmdb/search/movie" -> json("""{"results":[]}""")
            path == "/tmdb/movie/603" -> json(
                """{"id":603,"imdb_id":"tt0133093","title":"The Matrix","original_title":"The Matrix","release_date":"1999-03-31",
                "overview":"Set in the 22nd century…","tagline":"Welcome to the Real World.","poster_path":"/m.jpg","backdrop_path":"/mb.jpg",
                "genres":[{"id":28,"name":"Action"},{"id":878,"name":"Science Fiction"}],"vote_average":8.217,"runtime":136,
                "credits":{"cast":[{"name":"Keanu Reeves","character":"Neo","profile_path":"/k.jpg"},{"name":"Carrie-Anne Moss","character":"Trinity","profile_path":null}],
                  "crew":[{"job":"Director","name":"Lana Wachowski"},{"job":"Director","name":"Lilly Wachowski"},{"job":"Producer","name":"Joel Silver"}]},
                "release_dates":{"results":[{"iso_3166_1":"US","release_dates":[{"certification":""},{"certification":"R"}]}]}}""",
            )
            path == "/tmdb/search/tv" -> json("""{"results":[{"id":1396,"name":"Breaking Bad","original_name":"Breaking Bad","first_air_date":"2008-01-20","poster_path":"/bb.jpg","popularity":300}]}""")
            path == "/tmdb/tv/1396" -> json(
                """{"id":1396,"name":"Breaking Bad","original_name":"Breaking Bad","first_air_date":"2008-01-20","last_air_date":"2013-09-29","status":"Ended",
                "overview":"Walter White…","poster_path":"/bb.jpg","backdrop_path":"/bbb.jpg","genres":[{"name":"Drama"}],"vote_average":8.9,"episode_run_time":[47],
                "networks":[{"name":"AMC"}],"created_by":[{"name":"Vince Gilligan"}],
                "seasons":[{"season_number":0,"name":"Specials"},{"season_number":1,"name":"Season 1","poster_path":"/s1.jpg"}],
                "aggregate_credits":{"cast":[{"name":"Bryan Cranston","roles":[{"character":"Walter White"}],"profile_path":"/b.jpg"}]},
                "content_ratings":{"results":[{"iso_3166_1":"US","rating":"TV-MA"}]}}""",
            )
            path == "/tmdb/tv/1396/season/0" -> json("""{"episodes":[{"season_number":0,"episode_number":1,"name":"Good Cop Bad Cop","air_date":"2009-02-17"}]}""")
            path == "/tmdb/tv/1396/season/1" -> json(
                """{"overview":"","episodes":[
                {"season_number":1,"episode_number":1,"name":"Pilot","overview":"…","still_path":"/e1.jpg","air_date":"2008-01-20","runtime":58},
                {"season_number":1,"episode_number":2,"name":"Cat's in the Bag...","still_path":null,"air_date":"2008-01-27","runtime":48}]}""",
            )
            path == "/tvmaze/search/shows" -> json("""[{"score":0.9,"show":{"id":169,"name":"Breaking Bad","premiered":"2008-01-20","weight":98,"image":{"medium":"http://static.tvmaze.com/b.jpg"}}}]""")
            path == "/tvmaze/shows/169" -> json(
                """{"id":169,"name":"Breaking Bad","premiered":"2008-01-20","ended":"2013-09-29","status":"Ended","summary":"<p><b>Breaking Bad</b> follows…</p>",
                "genres":["Drama","Crime"],"rating":{"average":9.2},"averageRuntime":49,"network":{"name":"AMC"},"image":{"original":"http://static.tvmaze.com/o.jpg"},
                "_embedded":{
                  "seasons":[{"number":1,"name":"","summary":null},{"number":2,"name":"","summary":null}],
                  "episodes":[{"season":1,"number":1,"name":"Pilot","airdate":"2008-01-20","runtime":58,"summary":"<p>Walt…</p>","image":{"medium":"http://static.tvmaze.com/e.jpg"}},
                              {"season":1,"number":null,"name":"Special","airdate":"2008-02-01"},
                              {"season":2,"number":1,"name":"Seven Thirty-Seven","airdate":"2009-03-08","image":null}],
                  "cast":[{"person":{"name":"Bryan Cranston","image":null},"character":{"name":"Walter White"}}],
                  "images":[{"type":"poster","main":true},{"type":"background","main":true,"resolutions":{"original":{"url":"https://static.tvmaze.com/bg.jpg"}}}]}}""",
            )
            else -> MockResponse().setResponseCode(404)
        }
    }
}

class ProvidersTest {
    private lateinit var server: MockWebServer

    @Before fun start() {
        server = MockWebServer().apply { dispatcher = FakeProviders(); start() }
    }

    @After fun stop() = server.shutdown()

    private fun tmdb(key: String = "goodkey") = Tmdb(key, "en-US", server.url("/tmdb").toString().trimEnd('/'), "https://img")

    @Test fun findsTheRightMovieAndReadsDetails() = runBlocking {
        val m = tmdb().findMovie("The Matrix", 1999)!!
        assertEquals("603", m.providerId)
        assertEquals("The Matrix", m.title)
        assertEquals(1999, m.year)
        assertEquals("R", m.certification)
        assertEquals(8.2, m.rating!!, 0.001)
        assertEquals("Lana Wachowski, Lilly Wachowski", m.director)
        assertEquals("https://img/w500/m.jpg", m.poster)
        assertEquals(null, m.cast[1].photo)
        assertEquals(listOf("Action", "Science Fiction"), m.genres)
    }

    @Test fun readsSeriesWithEpisodesFromTmdb() = runBlocking {
        val s = tmdb().findShow("Breaking Bad", null)!!
        assertEquals(2013, s.endYear)
        assertEquals("TV-MA", s.certification)
        assertEquals(listOf(0, 1), s.seasons.map { it.number })
        val e2 = s.seasons[1].episodes[1]
        assertEquals("Cat's in the Bag...", e2.title)
        assertEquals("2008-01-27", e2.airDate)
        assertEquals(null, e2.still)
        assertEquals("Walter White", s.cast.single().character)
    }

    @Test fun readsSeriesFromTvMazeWithoutAKey() = runBlocking {
        val s = TvMaze(server.url("/tvmaze").toString().trimEnd('/')).findShow("Breaking Bad", 2008)!!
        assertEquals("Breaking Bad follows…", s.overview)
        assertEquals("https://static.tvmaze.com/o.jpg", s.poster)
        assertEquals("https://static.tvmaze.com/bg.jpg", s.backdrop)
        assertEquals(listOf(1, 2), s.seasons.map { it.number })
        assertEquals("Season 1", s.seasons[0].name)
        assertEquals(1, s.seasons[0].episodes.size) // the episode without a number is skipped
        assertEquals("https://static.tvmaze.com/e.jpg", s.seasons[0].episodes[0].still)
    }

    @Test fun reportsABadKey() = runBlocking {
        val error = runCatching { tmdb("badkey").testKey() }.exceptionOrNull()
        assertTrue(error is HttpException && error.code == 401)
    }
}
