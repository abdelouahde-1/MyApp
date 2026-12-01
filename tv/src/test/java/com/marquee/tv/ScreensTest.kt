package com.marquee.tv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.foundation.lazy.LazyColumn
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import coil.intercept.Interceptor
import coil.request.ImageResult
import coil.request.SuccessResult
import com.github.takahirom.roborazzi.captureRoboImage
import com.marquee.tv.core.CastMember
import com.marquee.tv.core.EpisodeMeta
import com.marquee.tv.core.FoundFile
import com.marquee.tv.core.ItemType
import com.marquee.tv.core.Library
import com.marquee.tv.core.LibraryLogic
import com.marquee.tv.core.LibraryType
import com.marquee.tv.core.Meta
import com.marquee.tv.core.SeasonMeta
import com.marquee.tv.core.Settings
import com.marquee.tv.core.Source
import com.marquee.tv.core.SourceKind
import com.marquee.tv.data.Repository
import com.marquee.tv.ui.App
import com.marquee.tv.ui.MarqueeTheme
import com.marquee.tv.ui.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** Draws stand-in artwork so screenshots look like a real library without the internet. */
private class FakeArtwork(private val context: Context) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data.toString()
        val wide = "w1280" in url || "w300" in url
        val (w, h) = if (wide) 640 to 360 else 400 to 600
        val name = url.substringAfterLast('/').substringBeforeLast('.').substringAfter('-').replace('-', ' ')
        val hue = name.fold(0) { a, c -> (a * 31 + c.code) % 360 }.toFloat()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val c1 = android.graphics.Color.HSVToColor(floatArrayOf(hue, .7f, .55f))
        val c2 = android.graphics.Color.HSVToColor(floatArrayOf((hue + 50) % 360, .8f, .15f))
        canvas.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), c1, c2, Shader.TileMode.CLAMP) })
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.argb(70, 255, 255, 255) }
        canvas.drawCircle(w * .7f, h * .35f, h * .25f, p)
        if (!url.contains("/face-")) {
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE; textSize = w / 9f; typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD); textAlign = Paint.Align.CENTER
            }
            canvas.drawText(name.uppercase(), w / 2f, if (wide) h * .85f else h * .82f, text)
        }
        return SuccessResult(BitmapDrawable(context.resources, bmp), chain.request, coil.decode.DataSource.MEMORY)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class ScreensTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var repo: Repository

    private val series = Source("s", SourceKind.SMB, LibraryType.SERIES, "Series", "Series (NAS)", host = "192.168.1.20", share = "video")
    private val movies = Source("m", SourceKind.LOCAL, LibraryType.MOVIES, "/storage/1A2B-3C4D/Movies", "Movies (USB drive)")

    private fun img(kind: String, size: String, title: String) = "https://image.tmdb.org/t/p/$size/$kind-${title.replace(Regex("\\W+"), "-")}.jpg"

    private fun movieMeta(id: String, title: String, year: Int, genres: List<String>, rating: Double, runtime: Int) = Meta(
        "tmdb", id, title, year = year, overview = "$title: a gripping story full of twists you won't see coming, told across $runtime minutes.",
        poster = img("poster", "w500", title), backdrop = img("backdrop", "w1280", title), genres = genres, rating = rating, runtime = runtime,
        certification = "PG-13", director = "Someone Famous", cast = listOf(CastMember("Lead Actor", "Hero", img("face", "w185", "a")), CastMember("Second Actor", "Friend")),
    )

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Coil.setImageLoader(ImageLoader.Builder(context).components { add(FakeArtwork(context)) }.dispatcher(Dispatchers.Unconfined).build())
        val dir = File(context.filesDir, "screens").apply { deleteRecursively(); mkdirs() }

        fun f(source: Source, rel: String) = FoundFile(source, "file:///x/${source.id}/$rel", rel, 1_000_000_000, 0)
        val found = listOf(
            f(movies, "The Matrix (1999)/The.Matrix.1999.1080p.mkv"),
            f(movies, "Inception.2010.mkv"),
            f(movies, "Parasite (2019)/Parasite.2019.mp4"),
            f(movies, "Dune.Part.Two.2024.2160p.mkv"),
            f(movies, "Interstellar.2014.mkv"),
            f(movies, "Home Video 2015.mp4"),
            f(series, "Breaking Bad/Season 1/Breaking.Bad.S01E01.mkv"),
            f(series, "Breaking Bad/Season 1/Breaking.Bad.S01E02.mkv"),
            f(series, "Breaking Bad/Season 1/Breaking.Bad.S01E03.mkv"),
            f(series, "Breaking Bad/Season 1/Breaking.Bad.S01E05.mkv"),
            f(series, "Breaking Bad/Season 1/Breaking.Bad.S01E06.mkv"),
            f(series, "Breaking Bad/Season 2/Breaking.Bad.S02E01.mkv"),
            f(series, "Dark/Season 1/Dark.S01E01.mkv"),
            f(series, "Severance/Season 1/Severance.S01E01.mkv"),
        )
        var lib = LibraryLogic.build(found, Library(), now = System.currentTimeMillis() - 30L * 86_400_000)
        val metas = mapOf(
            "The Matrix" to movieMeta("603", "The Matrix", 1999, listOf("Action", "Science Fiction"), 8.2, 136),
            "Inception" to movieMeta("27205", "Inception", 2010, listOf("Action", "Science Fiction", "Adventure"), 8.4, 148),
            "Parasite" to movieMeta("496243", "Parasite", 2019, listOf("Comedy", "Thriller", "Drama"), 8.5, 133),
            "Dune Part Two" to movieMeta("693134", "Dune: Part Two", 2024, listOf("Science Fiction", "Adventure"), 8.1, 167),
            "Interstellar" to movieMeta("157336", "Interstellar", 2014, listOf("Adventure", "Drama", "Science Fiction"), 8.4, 169),
        )
        val today = LocalDate.now()
        fun show(id: String, title: String, year: Int, seasons: Map<Int, Int>, airing: Boolean = false) = Meta(
            "tmdb", id, title, year = year, endYear = if (airing) null else year + 5, status = if (airing) "Returning Series" else "Ended",
            overview = "$title: an acclaimed series full of suspense, dark humour and unforgettable characters.",
            poster = img("poster", "w500", title), backdrop = img("backdrop", "w1280", title), genres = listOf("Drama", "Crime"),
            rating = 8.9, certification = "TV-MA", network = "AMC", creator = "A Creator",
            cast = listOf(CastMember("Bryan Cranston", "Walter White", img("face", "w185", "b")), CastMember("Aaron Paul", "Jesse Pinkman")),
            seasons = seasons.map { (n, count) ->
                SeasonMeta(n, "Season $n", episodes = (1..count).map { e ->
                    EpisodeMeta(n, e, "Episode title $n.$e", "What happens in this episode, in two short sentences. Things get complicated.",
                        img("still", "w300", "$title $n $e"), if (airing) today.minusDays(30L - e * 9L).toString() else "${year + n - 1}-0${1 + e / 4}-1${e % 9}", 47)
                })
            },
        )
        val shows = mapOf(
            "Breaking Bad" to show("1396", "Breaking Bad", 2008, mapOf(1 to 7, 2 to 13)),
            "Dark" to show("70523", "Dark", 2017, mapOf(1 to 10)),
            "Severance" to show("95396", "Severance", 2022, mapOf(1 to 6), airing = true),
        )
        lib = lib.copy(items = lib.items.map { it.copy(meta = metas[it.parsed.title] ?: shows[it.parsed.title], firstSeen = if (it.parsed.title == "Dune Part Two") System.currentTimeMillis() else it.firstSeen) })
        val json = Json { encodeDefaults = false }
        File(dir, "library.json").writeText(json.encodeToString(Library.serializer(), lib))
        File(dir, "settings.json").writeText(json.encodeToString(Settings.serializer(), Settings(listOf(movies, series), tmdbApiKey = "x")))
        val bb = lib.items.first { it.parsed.title == "Breaking Bad" }
        val bbFile = LibraryLogic.seasons(bb, lib, Settings()).first().episodes[1].fileId!!
        File(dir, "progress.json").writeText(
            """{"${bb.episodes.first().fileId}":{"position":0,"duration":2800000,"watched":true,"updatedAt":1},
               "$bbFile":{"position":1300000,"duration":2800000,"watched":false,"updatedAt":2},
               "${lib.items.first { it.parsed.title == "Inception" }.fileIds.first()}":{"position":3000000,"duration":8800000,"watched":false,"updatedAt":3}}""",
        )
        repo = Repository(context, dir)
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1500)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/tv-$name.png")
    }

    /** TV buttons react to the remote's OK button, not to touch: trigger their click action directly. */
    private fun press(text: String) {
        compose.onNode(hasText(text) and androidx.compose.ui.test.hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    @Test fun home() {
        compose.setContent { MarqueeTheme { App(repo, Screen.Home) } }
        compose.onNodeWithText("Continue Watching").assertExists()
        compose.onNodeWithText("Recently Added").assertExists()
        // Breaking Bad: S1 misses E4 and E7, S2 misses 12 of 13.
        compose.onAllNodesWithText("14 MISSING")[0].assertExists()
        shot("home")
    }

    @Test fun seriesDetails() {
        val id = repo.library.value.items.first { it.title == "Breaking Bad" }.id
        compose.setContent { MarqueeTheme { App(repo, Screen.Detail(id)) } }
        compose.onNodeWithText("▶  Resume  S1:E2").assertExists()
        compose.onNodeWithText(" · 14 missing").assertExists()
        shot("series-detail")
        val list = compose.onNode(
            androidx.compose.ui.test.hasScrollToNodeAction() and
                androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange),
        )
        list.performScrollToNode(hasText("Season 1  ·  2 missing"))
        list.performScrollToNode(hasText("4. Episode title 1.4"))
        compose.onNodeWithText("MISSING").assertExists()
        shot("series-episodes")
        list.performScrollToNode(hasText("Season 2  ·  12 missing"))
        press("Season 2  ·  12 missing")
        compose.onNodeWithText("1 of 13 on disk").assertExists()
    }

    @Test fun movies() {
        compose.setContent { MarqueeTheme { App(repo, Screen.Movies) } }
        shot("movies")
    }

    @Test fun movieDetails() {
        val id = repo.library.value.items.first { it.title == "Inception" }.id
        compose.setContent { MarqueeTheme { App(repo, Screen.Detail(id)) } }
        compose.onNodeWithText("▶  Resume").assertExists()
        shot("movie-detail")
    }

    @Test fun settings() {
        compose.setContent { MarqueeTheme { App(repo, Screen.Settings) } }
        compose.onNodeWithText("+ Network folder (NAS)").assertExists()
        shot("settings")
        press("+ Network folder (NAS)")
        compose.onNodeWithText("Add a network folder").assertExists()
        shot("add-nas")
    }
}

