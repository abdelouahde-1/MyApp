package com.marquee.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.marquee.tv.core.Item
import com.marquee.tv.core.ItemType

private enum class Sort(val label: String) { TITLE("A–Z"), ADDED("Recently added"), YEAR("Newest"), RATING("Top rated") }

@Composable
fun BrowseScreen(type: ItemType, ui: LibraryUi, nav: Navigator) {
    var sort by rememberSaveable { mutableStateOf(Sort.TITLE) }
    var genre by rememberSaveable { mutableStateOf<String?>(null) }
    var onlyMissing by rememberSaveable { mutableStateOf(false) }
    var onlyUnwatched by rememberSaveable { mutableStateOf(false) }

    val all = ui.items.filter { it.type == type }
    val genres = remember(ui) { all.flatMap { it.meta?.genres.orEmpty() }.distinct().sorted() }
    val list = all
        .filter { genre == null || genre in it.meta?.genres.orEmpty() }
        .filter { !onlyMissing || ui.missing(it) > 0 }
        .filter { !onlyUnwatched || !ui.watched(it) }
        .sortedWith(
            when (sort) {
                Sort.TITLE -> compareBy { it.title.lowercase() }
                Sort.ADDED -> compareByDescending { it.firstSeen }
                Sort.YEAR -> compareByDescending { it.year ?: 0 }
                Sort.RATING -> compareByDescending { it.meta?.rating ?: 0.0 }
            },
        )

    LazyVerticalGrid(
        columns = GridCells.Adaptive(132.dp),
        contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 80.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text(if (type == ItemType.MOVIE) "Movies" else "Series", fontSize = 30.sp, fontWeight = FontWeight.Bold)
                VSpace(10.dp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                    items(Sort.entries) { s -> Chip(s.label, sort == s, { sort = s }) }
                    item { Box(Modifier.width(12.dp)) }
                    if (type == ItemType.SHOW) item { Chip("Missing episodes", onlyMissing, { onlyMissing = !onlyMissing }) }
                    item { Chip("Not watched", onlyUnwatched, { onlyUnwatched = !onlyUnwatched }) }
                }
                if (genres.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                    item { Chip("All genres", genre == null, { genre = null }) }
                    items(genres) { g -> Chip(g, genre == g, { genre = if (genre == g) null else g }) }
                }
            }
        }
        if (list.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("Nothing here.", color = Palette.muted, modifier = Modifier.padding(vertical = 30.dp))
        }
        items(list, key = { it.id }) { item ->
            PosterCard(item, ui.missing(item), ui.watched(item), onClick = { nav.open(Screen.Detail(item.id)) }, width = 132.dp)
        }
    }
}

@Composable
fun SearchScreen(ui: LibraryUi, nav: Navigator) {
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim().lowercase()
    val results: List<Item> = if (q.isEmpty()) emptyList() else ui.items.filter { item ->
        val m = item.meta
        listOfNotNull(item.title, m?.originalTitle, m?.overview, item.year?.toString(), m?.director, m?.creator)
            .plus(m?.genres.orEmpty()).plus(m?.cast.orEmpty().map { it.name })
            .any { it.lowercase().contains(q) }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(132.dp),
        contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 80.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row { TvTextField(query, { query = it }, "Search titles, genres, actors", Modifier.fillMaxWidth(0.6f), placeholder = "Press OK to type") }
        }
        if (q.isNotEmpty() && results.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("No titles match “$query”.", color = Palette.muted)
        }
        items(results, key = { it.id }) { item ->
            PosterCard(item, ui.missing(item), ui.watched(item), onClick = { nav.open(Screen.Detail(item.id)) })
        }
    }
}
