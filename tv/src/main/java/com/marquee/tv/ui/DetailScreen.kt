package com.marquee.tv.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.marquee.tv.core.EpisodeStatus
import com.marquee.tv.core.EpisodeView
import com.marquee.tv.core.Item
import com.marquee.tv.core.ItemType
import com.marquee.tv.core.LibraryLogic
import com.marquee.tv.core.Override
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun DetailScreen(itemId: String, ui: LibraryUi, nav: Navigator) {
    val item = ui.items.firstOrNull { it.id == itemId }
    if (item == null) {
        EmptyState("Not found", "This title is no longer in your library.", "Back") { nav.back() }
        return
    }
    var fixing by remember { mutableStateOf(false) }
    if (fixing) {
        FixMatchScreen(item) { fixing = false }
        return
    }
    val context = currentContext()
    val repo = LocalRepository.current
    val scope = rememberCoroutineScope()
    val playFocus = remember { FocusRequester() }

    val seasons = remember(ui, item) { if (item.type == ItemType.SHOW) LibraryLogic.seasons(item, ui.library, ui.settings) else emptyList() }
    val nextUp = remember(ui, item) { if (item.type == ItemType.SHOW) LibraryLogic.nextUp(item, ui.library, ui.settings, ui.progress) else null }
    var seasonNumber by rememberSaveable(item.id) { mutableStateOf(nextUp?.episode?.season ?: seasons.firstOrNull { it.number > 0 }?.number ?: seasons.firstOrNull()?.number) }
    var filter by rememberSaveable { mutableStateOf("all") }
    val season = seasons.firstOrNull { it.number == seasonNumber } ?: seasons.firstOrNull()
    val meta = item.meta

    Box(Modifier.fillMaxSize()) {
        // Only behind the top of the page, so the episode list below stays easy to read.
        Backdrop(meta?.backdrop, item.title, Modifier.fillMaxWidth().fillMaxHeight(0.7f), strong = true)
        LazyColumn(contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 56.dp, bottom = 48.dp)) {
            item("header") {
                Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    Box(Modifier.width(190.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(6.dp))) {
                        Placeholder(item.title, item.year?.toString(), Modifier.fillMaxSize())
                        meta?.poster?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(item.title, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 42.sp, maxLines = 2)
                        if (meta?.originalTitle != null && meta.originalTitle != item.title) Text(meta.originalTitle, color = Palette.muted, fontSize = 15.sp)
                        VSpace(8.dp)
                        MetaLine(item, if (item.type == ItemType.SHOW) seasons.count { it.number > 0 }.takeIf { it > 0 }?.let { "$it season${if (it > 1) "s" else ""}" } else null)
                        meta?.tagline?.let { Text(it, fontStyle = FontStyle.Italic, color = Color(0xFFCFCFCF), modifier = Modifier.padding(top = 10.dp)) }
                        VSpace(10.dp)
                        Text(meta?.overview.orEmpty(), fontSize = 15.sp, maxLines = 5, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(0.85f))
                        VSpace(10.dp)
                        Facts(item, ui)
                        VSpace(18.dp)
                        Actions(item, ui, nextUp, playFocus, onFix = { fixing = true }, onRefresh = {
                            Toast.makeText(context, "Downloading info…", Toast.LENGTH_SHORT).show()
                            scope.launch { repo.setMatch(item.id, repo.overrides.value[item.id]) }
                        })
                        if (meta == null) {
                            val noKey = item.type == ItemType.MOVIE && ui.settings.tmdbApiKey.isBlank()
                            Text(
                                if (noKey) "No online info yet: add a free TMDB key in Settings to get the poster, summary and cast."
                                else "Couldn't find this title online${item.metaError?.let { " ($it)" } ?: ""}. Use “Fix match” to search for it. Read from the file name as “${item.parsed.title}”${item.parsed.year?.let { " ($it)" } ?: ""}.",
                                fontSize = 13.sp, color = Color(0xFFFDE7C2),
                                modifier = Modifier.padding(top = 14.dp).fillMaxWidth(0.85f).background(Color(0x22F59E0B), RoundedCornerShape(4.dp)).padding(10.dp),
                            )
                        }
                    }
                }
            }

            if (item.type == ItemType.SHOW && season != null) {
                item("seasons") {
                    Column(Modifier.padding(top = 28.dp)) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                            items(seasons, key = { it.number }) { s ->
                                Chip(s.name + if (s.counts.missing > 0) "  ·  ${s.counts.missing} missing" else "", s.number == season.number, { seasonNumber = s.number })
                            }
                        }
                        Row(Modifier.padding(top = 10.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            val c = season.counts
                            Text("${c.available} of ${season.episodes.count { it.status != EpisodeStatus.UPCOMING }} on disk", color = Palette.muted, fontSize = 14.sp)
                            if (c.missing > 0) Text("${c.missing} missing", color = Palette.missing, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            if (c.upcoming > 0) Text("${c.upcoming} not aired yet", color = Palette.upcoming, fontSize = 14.sp)
                            Box(Modifier.weight(1f))
                            listOf("all" to "All", "available" to "On disk", "missing" to "Missing").forEach { (k, l) -> Chip(l, filter == k, { filter = k }) }
                        }
                    }
                }
                val episodes = season.episodes.filter {
                    when (filter) {
                        "missing" -> it.status == EpisodeStatus.MISSING
                        "available" -> it.status == EpisodeStatus.AVAILABLE
                        else -> true
                    }
                }
                items(episodes, key = { "${it.season}-${it.episode}-${it.fileId}" }) { ep ->
                    EpisodeRow(ep, item, ui) { fileId, at -> play(context, fileId, at) }
                }
                if (episodes.isEmpty()) item { Text("No episodes match this filter.", color = Palette.muted, modifier = Modifier.padding(16.dp)) }
            }

            if (item.type == ItemType.MOVIE && item.fileIds.size > 1) {
                item("parts") {
                    Column(Modifier.padding(top = 28.dp)) {
                        Text("Parts", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 10.dp)) {
                            item.fileIds.forEachIndexed { i, id -> ActionButton("Part ${i + 1}", { play(context, id, ui.progress[id]?.position) }) }
                        }
                    }
                }
            }

            if (!meta?.cast.isNullOrEmpty()) {
                item("cast") {
                    Column(Modifier.padding(top = 28.dp)) {
                        Text("Cast", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                            items(meta!!.cast) { c ->
                                Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.size(88.dp).clip(CircleShape).background(Palette.surface2), contentAlignment = Alignment.Center) {
                                        Text(c.name.take(1), fontSize = 26.sp, color = Palette.dim)
                                        c.photo?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                                    }
                                    Text(c.name, fontSize = 12.sp, maxLines = 2, modifier = Modifier.padding(top = 6.dp))
                                    Text(c.character, fontSize = 11.sp, color = Palette.muted, maxLines = 2)
                                }
                            }
                        }
                    }
                }
            }

            item("file") {
                val first = item.fileIds.firstOrNull()?.let { ui.library.files[it] }
                val source = first?.let { f -> ui.settings.sources.firstOrNull { it.id == f.sourceId } }
                if (first != null && source != null) {
                    Text(
                        "Folder: ${source.label} › ${first.relPath.substringBeforeLast('/', "")}".trimEnd(' ', '›'),
                        fontSize = 12.sp, color = Palette.dim, modifier = Modifier.padding(top = 24.dp),
                    )
                }
            }
        }
    }
    LaunchedEffect(item.id) { runCatching { playFocus.requestFocus() } }
}

@Composable
private fun Facts(item: Item, ui: LibraryUi) {
    val m = item.meta ?: return
    val facts = buildList {
        m.director?.let { add("Director" to it) }
        m.creator?.let { add("Created by" to it) }
        if (m.cast.isNotEmpty()) add("Starring" to m.cast.take(4).joinToString(", ") { it.name })
        m.network?.let { add("Network" to (it + (m.status?.let { s -> " · $s" } ?: ""))) }
    }
    Column {
        facts.forEach { (k, v) ->
            Row { Text("$k: ", fontSize = 13.sp, color = Color(0xFFDDDDDD)); Text(v, fontSize = 13.sp, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        ui.counts[item.id]?.let { c ->
            Row {
                Text("On disk: ", fontSize = 13.sp, color = Color(0xFFDDDDDD))
                Text("${c.available} episodes", fontSize = 13.sp, color = Palette.muted)
                if (c.missing > 0) Text(" · ${c.missing} missing", fontSize = 13.sp, color = Palette.missing)
                if (c.upcoming > 0) Text(" · ${c.upcoming} not aired yet", fontSize = 13.sp, color = Palette.muted)
            }
        }
    }
}

@Composable
private fun Actions(item: Item, ui: LibraryUi, nextUp: LibraryLogic.NextUp?, playFocus: FocusRequester, onFix: () -> Unit, onRefresh: () -> Unit) {
    val context = currentContext()
    val repo = LocalRepository.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        val playModifier = Modifier.focusRequester(playFocus)
        if (item.type == ItemType.SHOW) {
            if (nextUp != null) {
                val ep = nextUp.episode
                ActionButton(
                    (if (nextUp.resumeAt != null) "▶  Resume" else "▶  Play") + "  S${ep.season}:E${ep.episode}",
                    { play(context, ep.fileId!!, nextUp.resumeAt) }, playModifier, primary = true,
                )
            }
        } else if (item.fileIds.isNotEmpty()) {
            val resume = item.fileIds.firstNotNullOfOrNull { id -> ui.progress[id]?.takeIf { !it.watched && it.position > 30_000 }?.let { id to it } }
            if (resume != null) {
                ActionButton("▶  Resume", { play(context, resume.first, resume.second.position) }, playModifier, primary = true)
                ActionButton("Play from start", { play(context, resume.first, 0) })
            } else {
                ActionButton("▶  Play", { play(context, item.fileIds.first(), 0) }, playModifier, primary = true)
            }
        }
        val watched = ui.watched(item)
        ActionButton(if (watched) "✓ Watched" else "Mark watched", { repo.setWatched(item.fileIds, !watched) })
        ActionButton("Fix match", onFix)
        ActionButton("Refresh info", onRefresh)
    }
}

private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
private fun formatDate(iso: String?) = iso?.let { runCatching { LocalDate.parse(it).format(dateFormat) }.getOrNull() }

@Composable
private fun EpisodeRow(ep: EpisodeView, show: Item, ui: LibraryUi, onPlay: (String, Long?) -> Unit) {
    val repo = LocalRepository.current
    val p = ep.fileId?.let { ui.progress[it] }
    val playable = ep.status == EpisodeStatus.AVAILABLE && ep.fileId != null
    val faded = !playable
    val fraction = if (p != null && !p.watched && p.duration > 0) p.position.toFloat() / p.duration else 0f
    Surface(
        onClick = { if (playable) onPlay(ep.fileId!!, p?.takeIf { !it.watched && it.position > 30_000 }?.position) },
        onLongClick = { if (playable) repo.setWatched(listOf(ep.fileId!!) + ep.alternateFileIds, p?.watched != true) },
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(6.dp)),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Palette.surface2),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (ep.unsorted) "•" else "${ep.episode}", fontSize = 22.sp, color = Palette.muted, modifier = Modifier.width(44.dp))
            Box(Modifier.width(168.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(4.dp))) {
                val (a, b) = hueColors(show.title + ep.episode)
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(a, b))))
                ep.still?.let { AsyncImage(it, null, Modifier.fillMaxSize().alpha(if (faded) 0.35f else 1f), contentScale = ContentScale.Crop) }
                if (fraction > 0f) ProgressBar(fraction, Modifier.align(Alignment.BottomStart))
            }
            Column(Modifier.padding(start = 18.dp).weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        (if (ep.unsorted) "" else "${ep.episode}. ") + ep.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        color = if (faded) Palette.dim else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                    )
                    when (ep.status) {
                        EpisodeStatus.MISSING -> Badge(if (ep.guessed) "MISSING?" else "MISSING", Palette.missing)
                        EpisodeStatus.UPCOMING -> Badge(formatDate(ep.airDate)?.let { "AIRS $it".uppercase() } ?: "NOT AIRED YET", Color(0x33F59E0B), Palette.upcoming)
                        EpisodeStatus.NOT_OWNED -> Badge("NOT IN LIBRARY", Palette.surface2, Palette.muted)
                        EpisodeStatus.AVAILABLE -> if (p?.watched == true) Badge("WATCHED", Color(0x2622C55E), Palette.ok)
                    }
                    Box(Modifier.weight(1f, fill = false))
                }
                val info = listOfNotNull(ep.runtime?.let(::runtime), ep.airDate.takeIf { ep.status != EpisodeStatus.UPCOMING }?.let(::formatDate)).joinToString(" · ")
                if (info.isNotEmpty()) Text(info, fontSize = 12.sp, color = Palette.muted)
                if (ep.overview.isNotEmpty()) Text(ep.overview, fontSize = 13.sp, color = if (faded) Palette.dim else Color(0xFFBDBDBD), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun FixMatchScreen(item: Item, onDone: () -> Unit) {
    val repo = LocalRepository.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(item.parsed.title) }
    var year by remember { mutableStateOf(item.parsed.year?.toString().orEmpty()) }
    var results by remember { mutableStateOf<List<com.marquee.tv.metadata.Candidate>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(onBack = onDone)

    fun search() {
        busy = true
        message = null
        scope.launch {
            try {
                results = repo.searchOnline(item.type, query, year.toIntOrNull())
                if (results!!.isEmpty()) message = "No results. Try a shorter title or remove the year."
            } catch (e: Exception) {
                message = e.message ?: "Search failed"
            }
            busy = false
        }
    }
    fun apply(override: Override?) {
        busy = true
        message = "Downloading info…"
        scope.launch {
            repo.setMatch(item.id, override)
            busy = false
            onDone()
        }
    }
    LaunchedEffect(Unit) { search() }

    LazyColumn(contentPadding = PaddingValues(48.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Text("Fix match: ${item.title}", fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("Search for the right title, then select it.", color = Palette.muted, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                TvTextField(query, { query = it }, "Title", Modifier.weight(1f), onDone = ::search)
                TvTextField(year, { year = it.filter(Char::isDigit).take(4) }, "Year", Modifier.width(110.dp),
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number, onDone = ::search)
                ActionButton("Search", ::search, primary = true, enabled = !busy)
            }
            message?.let { Text(it, color = Palette.muted, modifier = Modifier.padding(top = 14.dp)) }
            VSpace(18.dp)
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
                items(results.orEmpty()) { r ->
                    Column(Modifier.width(132.dp)) {
                        androidx.tv.material3.Card(
                            onClick = { apply(Override(r.provider, r.id)) },
                            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                            scale = androidx.tv.material3.CardDefaults.scale(focusedScale = 1.08f),
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                Placeholder(r.title, r.year?.toString(), Modifier.fillMaxSize())
                                r.poster?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            }
                        }
                        Text(r.title, fontSize = 13.sp, maxLines = 2, modifier = Modifier.padding(top = 6.dp))
                        Text("${r.year ?: ""}  ${if (r.provider == "tmdb") "TMDB" else "TVmaze"}", fontSize = 11.sp, color = Palette.dim)
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 20.dp)) {
                if (repo.overrides.value.containsKey(item.id)) ActionButton("Back to automatic matching", { apply(null) })
                if (item.meta != null) ActionButton("Remove online info", { apply(Override(none = true)) })
                ActionButton("Cancel", onDone)
            }
        }
    }
}
