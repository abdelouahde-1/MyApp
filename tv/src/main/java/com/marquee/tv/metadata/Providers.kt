package com.marquee.tv.metadata

import com.marquee.tv.core.CastMember
import com.marquee.tv.core.EpisodeMeta
import com.marquee.tv.core.Meta
import com.marquee.tv.core.Parser
import com.marquee.tv.core.SeasonMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

class HttpException(val code: Int, message: String) : IOException(message)

/** A title found by an online search, shown in "Fix match". */
data class Candidate(val provider: String, val id: String, val title: String, val year: Int?, val poster: String?, val popularity: Double)

// ---------------------------------------------------------------- JSON helpers

internal fun JsonElement?.obj(key: String): JsonObject? = (this as? JsonObject)?.get(key) as? JsonObject
internal fun JsonElement?.arr(key: String): List<JsonElement> = ((this as? JsonObject)?.get(key) as? JsonArray).orEmpty()
internal fun JsonElement?.str(key: String): String? {
    val p = (this as? JsonObject)?.get(key) as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    return p.content.takeIf { it.isNotEmpty() }
}
internal fun JsonElement?.int(key: String): Int? = ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.intOrNull
internal fun JsonElement?.dbl(key: String): Double? = ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.doubleOrNull

internal fun yearOf(date: String?) = date?.takeIf { Regex("^\\d{4}").containsMatchIn(it) }?.take(4)?.toInt()

object Net {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }
    private val hostLimits = HashMap<String, Semaphore>()

    @Synchronized private fun limit(host: String, max: Int) = hostLimits.getOrPut(host) { Semaphore(max) }

    /** GET a JSON document; null on 404. Retries when rate limited or when the network hiccups. */
    suspend fun getJson(url: String, headers: Map<String, String> = emptyMap(), maxConcurrent: Int = 4): JsonElement? =
        limit(url.toHttpUrl().host, maxConcurrent).withPermit {
            withContext(Dispatchers.IO) { fetchWithRetry(url, headers) }
        }

    private suspend fun fetchWithRetry(url: String, headers: Map<String, String>): JsonElement? {
        var attempt = 0
        while (true) {
            val req = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.header("Accept", "application/json").build()
            var waitSeconds: Long
            try {
                client.newCall(req).execute().use { res ->
                    when {
                        res.code == 429 && attempt < 3 -> waitSeconds = res.header("Retry-After")?.toLongOrNull() ?: (2L * (attempt + 1))
                        res.code == 404 -> return null
                        !res.isSuccessful -> throw HttpException(res.code, "HTTP ${res.code}")
                        else -> return json.parseToJsonElement(res.body!!.string())
                    }
                }
            } catch (e: HttpException) {
                throw e
            } catch (e: IOException) {
                if (attempt >= 2) throw e
                waitSeconds = 1L + attempt
            }
            attempt++
            delay(waitSeconds * 1000)
        }
    }
}

/** Picks the search result that best matches a title and year from the file name. */
fun bestMatch(results: List<Candidate>, title: String, year: Int?, altTitles: (Candidate) -> List<String> = { emptyList() }): Candidate? {
    val wanted = Parser.normalizeKey(title)
    return results.withIndex().maxByOrNull { (index, r) ->
        val names = (listOf(r.title) + altTitles(r)).map(Parser::normalizeKey)
        var score = -index * 2.0
        score += when {
            wanted in names -> 50.0
            names.any { it.startsWith(wanted) || wanted.startsWith(it) } -> 20.0
            else -> {
                val a = wanted.split(' ').toSet()
                val b = names.first().split(' ').toSet()
                20.0 * a.intersect(b).size / maxOf(a.size, b.size, 1)
            }
        }
        if (year != null && r.year != null) {
            score += when (kotlin.math.abs(r.year - year)) {
                0 -> 30.0
                1 -> 15.0
                else -> -15.0
            }
        }
        score += minOf(10.0, kotlin.math.log10(1 + r.popularity) * 3)
        score
    }?.value
}

interface ShowProvider {
    val name: String
    suspend fun searchShows(query: String, year: Int? = null): List<Candidate>
    suspend fun showDetails(id: String): Meta?
    suspend fun findShow(title: String, year: Int?): Meta? = bestMatch(searchShows(title, year), title, year)?.let { showDetails(it.id) }
}

// ---------------------------------------------------------------- TMDB

/** The Movie Database: movies and series. Needs a free API key (v3 key or v4 read token). */
class Tmdb(apiKey: String, private val language: String = "en-US", private val apiBase: String = API, private val imageBase: String = IMG) : ShowProvider {
    companion object {
        const val API = "https://api.themoviedb.org/3"
        const val IMG = "https://image.tmdb.org/t/p"
    }

    private val key = apiKey.trim()
    private val bearer = key.length > 40
    override val name = "tmdb"
    private val originalTitles = HashMap<String, String>()

    private fun img(path: String?, size: String) = path?.let { "$imageBase/$size$it" }

    private suspend fun get(path: String, params: Map<String, Any?> = emptyMap()): JsonElement? {
        val url = (apiBase + path).toHttpUrl().newBuilder().apply {
            if (!bearer) addQueryParameter("api_key", key)
            addQueryParameter("language", language)
            params.forEach { (k, v) -> if (v != null && v.toString().isNotEmpty()) addQueryParameter(k, v.toString()) }
        }.build().toString()
        return Net.getJson(url, if (bearer) mapOf("Authorization" to "Bearer $key") else emptyMap(), maxConcurrent = 6)
    }

    suspend fun testKey(): Boolean = get("/configuration") != null

    suspend fun searchMovies(query: String, year: Int? = null): List<Candidate> {
        var res = get("/search/movie", mapOf("query" to query, "year" to year, "include_adult" to "false")).arr("results")
        if (res.isEmpty() && year != null) res = get("/search/movie", mapOf("query" to query)).arr("results")
        return res.map {
            val id = it.int("id").toString()
            it.str("original_title")?.let { o -> originalTitles["m$id"] = o }
            Candidate("tmdb", id, it.str("title").orEmpty(), yearOf(it.str("release_date")), img(it.str("poster_path"), "w342"), it.dbl("popularity") ?: 0.0)
        }
    }

    suspend fun findMovie(title: String, year: Int?): Meta? =
        bestMatch(searchMovies(title, year), title, year) { listOfNotNull(originalTitles["m${it.id}"]) }?.let { movieDetails(it.id) }

    suspend fun movieDetails(id: String): Meta? {
        val m = get("/movie/$id", mapOf("append_to_response" to "credits,release_dates")) ?: return null
        val cert = m.obj("release_dates").arr("results").firstOrNull { it.str("iso_3166_1") == "US" }
            .arr("release_dates").firstNotNullOfOrNull { it.str("certification") }
        return Meta(
            provider = "tmdb", providerId = m.int("id").toString(), title = m.str("title").orEmpty(),
            originalTitle = m.str("original_title"), year = yearOf(m.str("release_date")), overview = m.str("overview").orEmpty(),
            tagline = m.str("tagline"), poster = img(m.str("poster_path"), "w500"), backdrop = img(m.str("backdrop_path"), "w1280"),
            genres = m.arr("genres").mapNotNull { it.str("name") }, rating = m.dbl("vote_average")?.takeIf { it > 0 }?.let { Math.round(it * 10) / 10.0 },
            runtime = m.int("runtime")?.takeIf { it > 0 }, certification = cert,
            director = m.obj("credits").arr("crew").filter { it.str("job") == "Director" }.mapNotNull { it.str("name") }.joinToString(", ").ifEmpty { null },
            cast = cast(m.obj("credits"), false), fetchedAt = System.currentTimeMillis(),
        )
    }

    override suspend fun searchShows(query: String, year: Int?): List<Candidate> {
        var res = get("/search/tv", mapOf("query" to query, "first_air_date_year" to year)).arr("results")
        if (res.isEmpty() && year != null) res = get("/search/tv", mapOf("query" to query)).arr("results")
        return res.map {
            val id = it.int("id").toString()
            it.str("original_name")?.let { o -> originalTitles["s$id"] = o }
            Candidate("tmdb", id, it.str("name").orEmpty(), yearOf(it.str("first_air_date")), img(it.str("poster_path"), "w342"), it.dbl("popularity") ?: 0.0)
        }
    }

    override suspend fun findShow(title: String, year: Int?): Meta? =
        bestMatch(searchShows(title, year), title, year) { listOfNotNull(originalTitles["s${it.id}"]) }?.let { showDetails(it.id) }

    override suspend fun showDetails(id: String): Meta? = coroutineScope {
        val s = get("/tv/$id", mapOf("append_to_response" to "aggregate_credits,content_ratings")) ?: return@coroutineScope null
        val seasons = s.arr("seasons").map { season ->
            async {
                val n = season.int("season_number") ?: 0
                val full = get("/tv/$id/season/$n")
                SeasonMeta(
                    number = n, name = season.str("name") ?: "Season $n",
                    overview = full.str("overview") ?: season.str("overview").orEmpty(),
                    poster = img(full.str("poster_path") ?: season.str("poster_path"), "w342"),
                    episodes = full.arr("episodes").map { e ->
                        EpisodeMeta(
                            season = e.int("season_number") ?: n, episode = e.int("episode_number") ?: 0,
                            title = e.str("name").orEmpty(), overview = e.str("overview").orEmpty(), still = img(e.str("still_path"), "w300"),
                            airDate = e.str("air_date"), runtime = e.int("runtime"),
                        )
                    },
                )
            }
        }.awaitAll()
        val status = s.str("status")
        Meta(
            provider = "tmdb", providerId = s.int("id").toString(), title = s.str("name").orEmpty(), originalTitle = s.str("original_name"),
            year = yearOf(s.str("first_air_date")),
            endYear = if (status == "Ended" || status == "Canceled") yearOf(s.str("last_air_date")) else null,
            status = status, overview = s.str("overview").orEmpty(), tagline = s.str("tagline"),
            poster = img(s.str("poster_path"), "w500"), backdrop = img(s.str("backdrop_path"), "w1280"),
            genres = s.arr("genres").mapNotNull { it.str("name") }, rating = s.dbl("vote_average")?.takeIf { it > 0 }?.let { Math.round(it * 10) / 10.0 },
            runtime = (s as? JsonObject)?.get("episode_run_time")?.let { (it as? JsonArray)?.firstOrNull() as? JsonPrimitive }?.intOrNull,
            certification = s.obj("content_ratings").arr("results").firstOrNull { it.str("iso_3166_1") == "US" }.str("rating"),
            network = s.arr("networks").firstOrNull().str("name"),
            creator = s.arr("created_by").mapNotNull { it.str("name") }.joinToString(", ").ifEmpty { null },
            cast = cast(s.obj("aggregate_credits"), true),
            seasons = seasons.sortedBy { it.number }, fetchedAt = System.currentTimeMillis(),
        )
    }

    private fun cast(credits: JsonElement?, aggregate: Boolean) = credits.arr("cast").take(15).map {
        CastMember(
            it.str("name").orEmpty(),
            if (aggregate) it.arr("roles").firstOrNull().str("character").orEmpty() else it.str("character").orEmpty(),
            img(it.str("profile_path"), "w185"),
        )
    }
}

// ---------------------------------------------------------------- TVmaze

/** TVmaze: series only, free, no key. Used when no TMDB key is set. */
class TvMaze(private val apiBase: String = API) : ShowProvider {
    companion object {
        const val API = "https://api.tvmaze.com"
    }

    override val name = "tvmaze"

    private fun https(url: String?) = url?.replace(Regex("^http:"), "https:")
    private fun stripHtml(s: String?) = s.orEmpty().replace(Regex("<[^>]+>"), "").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").trim()

    override suspend fun searchShows(query: String, year: Int?): List<Candidate> =
        Net.getJson("$apiBase/search/shows?q=${java.net.URLEncoder.encode(query, "UTF-8")}", maxConcurrent = 2)
            .let { (it as? JsonArray).orEmpty() }
            .map {
                val show = it.obj("show")
                Candidate("tvmaze", show.int("id").toString(), show.str("name").orEmpty(), yearOf(show.str("premiered")),
                    https(show.obj("image").str("medium")), (show.int("weight") ?: 0) * 10.0)
            }

    override suspend fun showDetails(id: String): Meta? {
        val s = Net.getJson("$apiBase/shows/$id?embed[]=episodes&embed[]=cast&embed[]=seasons&embed[]=images", maxConcurrent = 2) ?: return null
        val embedded = s.obj("_embedded")
        val seasons = LinkedHashMap<Int, SeasonMeta>()
        for (season in embedded.arr("seasons")) {
            val n = season.int("number") ?: continue
            seasons[n] = SeasonMeta(n, season.str("name") ?: "Season $n", stripHtml(season.str("summary")),
                https(season.obj("image").str("original") ?: season.obj("image").str("medium")))
        }
        val episodes = embedded.arr("episodes").mapNotNull { e ->
            val n = e.int("number") ?: return@mapNotNull null
            EpisodeMeta(e.int("season") ?: 1, n, e.str("name").orEmpty(), stripHtml(e.str("summary")),
                https(e.obj("image").str("medium")), e.str("airdate"), e.int("runtime"))
        }
        for ((n, eps) in episodes.groupBy { it.season }) {
            val base = seasons[n] ?: SeasonMeta(n, "Season $n")
            seasons[n] = base.copy(name = base.name.ifBlank { "Season $n" }, episodes = eps)
        }
        val images = embedded.arr("images")
        val bg = images.firstOrNull { it.str("type") == "background" && (it as JsonObject)["main"]?.toString() == "true" }
            ?: images.firstOrNull { it.str("type") == "background" }
        val status = s.str("status")
        return Meta(
            provider = "tvmaze", providerId = s.int("id").toString(), title = s.str("name").orEmpty(), year = yearOf(s.str("premiered")),
            endYear = if (status == "Ended") yearOf(s.str("ended")) else null, status = status, overview = stripHtml(s.str("summary")),
            poster = https(s.obj("image").str("original") ?: s.obj("image").str("medium")),
            backdrop = https(bg.obj("resolutions").obj("original").str("url")),
            genres = s.arr("genres").mapNotNull { (it as? JsonPrimitive)?.content },
            rating = s.obj("rating").dbl("average"), runtime = s.int("averageRuntime") ?: s.int("runtime"),
            network = s.obj("network").str("name") ?: s.obj("webChannel").str("name"),
            cast = embedded.arr("cast").take(15).map { c ->
                CastMember(c.obj("person").str("name").orEmpty(), c.obj("character").str("name").orEmpty(), https(c.obj("person").obj("image").str("medium")))
            },
            seasons = seasons.values.filter { it.episodes.isNotEmpty() }.sortedBy { it.number },
            fetchedAt = System.currentTimeMillis(),
        )
    }
}
