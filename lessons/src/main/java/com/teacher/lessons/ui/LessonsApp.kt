package com.teacher.lessons.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.teacher.lessons.R
import com.teacher.lessons.data.LessonsBook
import com.teacher.lessons.data.SchoolClass
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val OVERVIEW = "overview"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LessonsApp(vm: LessonsViewModel = viewModel()) {
    val book by vm.book.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf(OVERVIEW) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val open = book.classes.firstOrNull { it.id == screen }
    fun go(to: String) { screen = to; scope.launch { drawer.close() } }

    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    BackHandler(enabled = !drawer.isOpen && open != null) { screen = OVERVIEW }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = { Drawer(book, screen, ::go) },
    ) {
        AppBackground {
            val onMenu: () -> Unit = { scope.launch { drawer.open() } }
            if (open == null) Overview(book, onMenu, onOpen = ::go)
            else ClassScreen(open, vm, onMenu)
        }
    }
}

@Composable
private fun Drawer(book: LessonsBook, screen: String, go: (String) -> Unit) {
    ModalDrawerSheet(Modifier.width(300.dp)) {
        Row(Modifier.padding(start = 20.dp, top = 24.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo(44)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Lessons", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                Text("Year plan progress", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        NavigationDrawerItem(
            label = { Text("Overview") },
            icon = { Icon(Icons.Default.Home, null) },
            selected = screen == OVERVIEW,
            onClick = { go(OVERVIEW) },
            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
        )
        book.classes.groupBy { it.plan.level }.forEach { (level, classes) ->
            Text(
                level.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = levelColor(classes.first().planId),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 28.dp, top = 20.dp, bottom = 6.dp),
            )
            classes.forEach { c ->
                NavigationDrawerItem(
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(c.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${(c.fraction * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    icon = { Box(Modifier.size(14.dp).clip(CircleShape).background(levelBrush(c.planId))) },
                    selected = screen == c.id,
                    onClick = { go(c.id) },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding).testTag("drawer-${c.name}"),
                )
            }
        }
    }
}

@Composable
fun Logo(size: Int) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.32).dp)).background(LogoBrush),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_launcher_foreground), null, tint = Color.Unspecified, modifier = Modifier.size((size * 1.5).dp))
    }
}

val LogoBrush = androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFFF59E0B), Color(0xFF3B82F6), Color(0xFF1D4ED8)))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Overview(book: LessonsBook, onMenu: () -> Unit, onOpen: (String) -> Unit) {
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { IconButton(onClick = onMenu) { Icon(Icons.Default.Menu, "Menu") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                    Logo(56)
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text("Lessons", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onBackground)
                        val done = book.classes.sumOf { it.doneCount }; val total = book.classes.sumOf { it.total }
                        Text("$done of $total lessons taught", style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            book.classes.groupBy { it.plan.level }.forEach { (level, classes) ->
                item {
                    Text(level, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                        color = levelColor(classes.first().planId), modifier = Modifier.padding(top = 6.dp))
                }
                items(classes, key = { it.id }) { c -> OverviewCard(c, onClick = { onOpen(c.id) }) }
            }
        }
    }
}

@Composable
private fun OverviewCard(c: SchoolClass, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(levelBrush(c.planId))
            .clickable(onClick = onClick).testTag("overview-${c.name}").padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier.weight(1f))
            Text("${(c.fraction * 100).roundToInt()}%", style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold, color = Color.White)
        }
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { c.fraction },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
            color = Color.White,
            trackColor = Color.White.copy(alpha = 0.3f),
            strokeCap = StrokeCap.Round,
            drawStopIndicator = {},
        )
        Spacer(Modifier.height(10.dp))
        val next = c.next
        val unit = c.currentUnit
        Text(
            if (next == null || unit == null) "Year plan finished 🎉"
            else "Unit ${unit.number} · ${unit.title}",
            color = Color.White, fontWeight = FontWeight.SemiBold,
        )
        if (next != null) {
            Text("Next: ${next.tag} · ${next.title} (p. ${next.page})", color = Color.White.copy(alpha = 0.9f),
                style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("${c.doneCount} of ${c.total} lessons", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
    }
}
