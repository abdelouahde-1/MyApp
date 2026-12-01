package com.marquee.tv.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.marquee.tv.core.Item
import com.marquee.tv.core.ItemType

private data class Row(val title: String, val items: List<Item>)

@Composable
fun HomeScreen(ui: LibraryUi, nav: Navigator) {
    val context = currentContext()
    if (ui.items.isEmpty()) {
        val repo = LocalRepository.current
        val scanning = repo.scan.value.running
        EmptyState(
            if (scanning) "Looking for your videos…" else "No videos yet",
            if (scanning) "Your library will appear here in a moment." else "Add the folders with your movies and series: on a USB drive, on the TV, or on your NAS.",
            if (scanning) null else "Open settings",
        ) { nav.switchTab(Screen.Settings) }
        return
    }

    val rows = remember(ui) {
        val items = ui.items
        val genres = items.flatMap { it.meta?.genres.orEmpty() }.groupingBy { it }.eachCount()
            .filterValues { it >= 3 }.entries.sortedByDescending { it.value }.take(6).map { it.key }
        buildList {
            add(Row("Recently Added", items.sortedByDescending { it.firstSeen }.take(30)))
            add(Row("Movies", items.filter { it.type == ItemType.MOVIE }.sortedBy { it.title.lowercase() }))
            add(Row("Series", items.filter { it.type == ItemType.SHOW }.sortedBy { it.title.lowercase() }))
            add(Row("Top Rated", items.filter { (it.meta?.rating ?: 0.0) >= 7.5 }.sortedByDescending { it.meta?.rating }))
            genres.forEach { g -> add(Row(g, items.filter { g in it.meta?.genres.orEmpty() })) }
            add(Row("Series With Missing Episodes", items.filter { ui.missing(it) > 0 }.sortedByDescending { ui.missing(it) }))
        }.filter { it.items.isNotEmpty() }
    }

    var focused by remember { mutableStateOf(ui.continueWatching.firstOrNull()?.item ?: rows.first().items.first()) }
    val firstCard = remember { FocusRequester() }

    Box(Modifier.fillMaxSize()) {
        Crossfade(focused.meta?.backdrop to focused.title, label = "backdrop") { (url, title) ->
            Backdrop(url, title, Modifier.fillMaxWidth().fillMaxHeight(0.72f))
        }
        Column(Modifier.fillMaxSize()) {
            // Info about the focused title, Netflix / Google TV style.
            Column(Modifier.padding(start = 48.dp, top = 84.dp, end = 48.dp).fillMaxWidth(0.55f).height(190.dp)) {
                Text(focused.title, fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                VSpace(8.dp)
                MetaLine(focused, if (focused.type == ItemType.SHOW) {
                    val c = ui.counts[focused.id]
                    if (c != null && c.missing > 0) "${c.available} episodes · ${c.missing} missing" else null
                } else null)
                VSpace(10.dp)
                Text(focused.meta?.overview.orEmpty(), fontSize = 15.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, color = androidx.compose.ui.graphics.Color(0xFFE5E5E5))
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 40.dp)) {
                if (ui.continueWatching.isNotEmpty()) item("continue") {
                    SectionRow("Continue Watching") {
                        items(ui.continueWatching, key = { it.item.id }) { entry ->
                            val p = entry.progress
                            val first = entry == ui.continueWatching.first()
                            WideCardWithFocus(
                                first, firstCard,
                                title = entry.item.title,
                                subtitle = entry.episode?.let { "S${it.season}:E${it.episode}  ${it.title}" + if (p == null) " · Up next" else "" }
                                    ?: "${((p?.position ?: 0) * 100 / maxOf(1, p?.duration ?: 1))}% watched",
                                image = entry.episode?.still ?: entry.item.meta?.backdrop ?: entry.item.meta?.poster,
                                progress = if (p != null && p.duration > 0) p.position.toFloat() / p.duration else 0f,
                                onClick = { play(context, entry.fileId, p?.position) },
                                onFocus = { focused = entry.item },
                            )
                        }
                    }
                }
                items(rows, key = { it.title }) { row ->
                    SectionRow(row.title) {
                        items(row.items, key = { row.title + it.id }) { item ->
                            val first = ui.continueWatching.isEmpty() && row == rows.first() && item == row.items.first()
                            PosterCard(
                                item, ui.missing(item), ui.watched(item),
                                onClick = { nav.open(Screen.Detail(item.id)) },
                                onFocus = { focused = item },
                                modifier = if (first) Modifier.focusRequester(firstCard) else Modifier,
                            )
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { firstCard.requestFocus() } }
}

@Composable
private fun WideCardWithFocus(
    first: Boolean, requester: FocusRequester, title: String, subtitle: String, image: String?, progress: Float,
    onClick: () -> Unit, onFocus: () -> Unit,
) {
    Box(if (first) Modifier.focusRequester(requester) else Modifier) {
        WideCard(title, subtitle, image, progress, onClick, onFocus)
    }
}
