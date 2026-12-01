package com.marquee.tv.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Tab
import androidx.tv.material3.TabDefaults
import androidx.tv.material3.TabRow
import androidx.tv.material3.TabRowDefaults
import androidx.tv.material3.Text
import com.marquee.tv.MarqueeApp
import com.marquee.tv.core.Counts
import com.marquee.tv.core.Item
import com.marquee.tv.core.ItemType
import com.marquee.tv.core.Library
import com.marquee.tv.core.LibraryLogic
import com.marquee.tv.core.Progress
import com.marquee.tv.core.Settings
import com.marquee.tv.data.Repository
import com.marquee.tv.player.PlayerActivity

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = (application as MarqueeApp).repository
        setContent { MarqueeTheme { App(repo) } }
    }
}

sealed interface Screen {
    data object Home : Screen
    data object Movies : Screen
    data object Series : Screen
    data object Search : Screen
    data object Settings : Screen
    data class Detail(val itemId: String) : Screen
}

val LocalRepository = staticCompositionLocalOf<Repository> { error("no repository") }

/** Library plus derived numbers, computed once per change. */
class LibraryUi(val library: Library, val settings: Settings, val progress: Map<String, Progress>) {
    val counts: Map<String, Counts> by lazy {
        library.items.filter { it.type == ItemType.SHOW }.associate { it.id to LibraryLogic.counts(it, library, settings) }
    }
    val items: List<Item> get() = library.items
    fun missing(item: Item) = counts[item.id]?.missing ?: 0
    fun watched(item: Item) = LibraryLogic.isWatched(item, progress)
    val continueWatching by lazy { LibraryLogic.continueWatching(library, settings, progress) }
}

class Navigator(start: Screen) {
    val stack = mutableStateListOf(start)
    val current: Screen get() = stack.last()
    fun open(screen: Screen) {
        stack += screen
    }
    fun switchTab(screen: Screen) {
        stack.clear()
        stack += screen
    }
    fun back(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }
}

fun play(context: Context, fileId: String, startMs: Long? = null) = PlayerActivity.start(context, fileId, startMs)

@Composable
fun App(repo: Repository, start: Screen? = null) {
    val library by repo.library.collectAsStateWithLifecycle()
    val settings by repo.settings.collectAsStateWithLifecycle()
    val progress by repo.progress.collectAsStateWithLifecycle()
    val ui = remember(library, settings, progress) { LibraryUi(library, settings, progress) }
    val nav = remember { Navigator(start ?: if (settings.sources.isEmpty()) Screen.Settings else Screen.Home) }

    BackHandler(enabled = nav.stack.size > 1 || nav.current != Screen.Home) {
        if (!nav.back()) nav.switchTab(Screen.Home)
    }

    CompositionLocalProvider(LocalRepository provides repo) {
        when (val screen = nav.current) {
            is Screen.Detail -> DetailScreen(screen.itemId, ui, nav)
            else -> Box(Modifier.fillMaxSize()) {
                when (screen) {
                    Screen.Home -> HomeScreen(ui, nav)
                    Screen.Movies -> BrowseScreen(ItemType.MOVIE, ui, nav)
                    Screen.Series -> BrowseScreen(ItemType.SHOW, ui, nav)
                    Screen.Search -> SearchScreen(ui, nav)
                    Screen.Settings -> SettingsScreen(nav)
                    else -> Unit
                }
                TopBar(screen, nav)
            }
        }
    }
}

private val tabs = listOf(Screen.Home to "Home", Screen.Movies to "Movies", Screen.Series to "Series", Screen.Search to "Search", Screen.Settings to "Settings")

@Composable
fun TopBar(current: Screen, nav: Navigator) {
    val repo = LocalRepository.current
    val scan by repo.scan.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth().padding(start = 48.dp, end = 48.dp, top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("MARQUEE", color = Palette.accent, fontWeight = FontWeight.Black, fontSize = 22.sp, letterSpacing = 3.sp)
        TabRow(
            selectedTabIndex = tabs.indexOfFirst { it.first == current }.coerceAtLeast(0),
            modifier = Modifier.padding(start = 28.dp),
            indicator = { positions, doesTabRowHaveFocus ->
                // Tab positions are empty until the tabs have been measured once.
                positions.getOrNull(tabs.indexOfFirst { it.first == current }.coerceAtLeast(0))?.let {
                    TabRowDefaults.UnderlinedIndicator(currentTabPosition = it, doesTabRowHaveFocus = doesTabRowHaveFocus,
                        activeColor = Palette.accent, inactiveColor = Color.Transparent)
                }
            },
        ) {
            tabs.forEachIndexed { _, (screen, label) ->
                Tab(
                    selected = screen == current,
                    onFocus = { if (screen != current) nav.switchTab(screen) },
                    colors = TabDefaults.underlinedIndicatorTabColors(contentColor = Color(0xFFBDBDBD), selectedContentColor = Color.White, focusedContentColor = Color.White),
                ) { Text(label, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) }
            }
        }
        Box(Modifier.weight(1f))
        if (scan.running) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(Palette.accent)
                Text(if (scan.total > 0) "Getting info ${scan.done}/${scan.total}" else "Scanning…", fontSize = 12.sp, color = Palette.muted)
            }
        }
    }
}

@Composable
fun EmptyState(title: String, text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxSize().padding(top = 150.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Text(text, fontSize = 16.sp, color = Palette.muted, modifier = Modifier.padding(top = 10.dp, bottom = 24.dp).fillMaxWidth(0.6f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) ActionButton(action, onAction, primary = true)
    }
}

@Composable
fun currentContext(): Context = LocalContext.current
