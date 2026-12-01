package com.marquee.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ColorScheme
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme
import coil.compose.AsyncImage
import com.marquee.tv.core.Item
import com.marquee.tv.core.ItemType

object Palette {
    val background = Color(0xFF141414)
    val surface = Color(0xFF1F1F1F)
    val surface2 = Color(0xFF2A2A2A)
    val accent = Color(0xFFE11D48)
    val text = Color(0xFFF2F2F2)
    val muted = Color(0xFFA3A3A3)
    val dim = Color(0xFF6B6B6B)
    val missing = Color(0xFFEF4444)
    val upcoming = Color(0xFFF59E0B)
    val ok = Color(0xFF22C55E)
    val star = Color(0xFFFACC15)
}

private val colors: ColorScheme = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    secondary = Palette.accent,
    onSecondary = Color.White,
    background = Palette.background,
    onBackground = Palette.text,
    surface = Palette.background,
    onSurface = Palette.text,
    surfaceVariant = Palette.surface2,
    onSurfaceVariant = Palette.text,
    border = Color.White,
)

@Composable
fun MarqueeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors) {
        Surface(modifier = Modifier.fillMaxSize(), colors = androidx.tv.material3.SurfaceDefaults.colors(containerColor = Palette.background)) {
            content()
        }
    }
}

/** Deterministic colours for items without a poster. */
fun hueColors(text: String): Pair<Color, Color> {
    val h = text.fold(0) { acc, c -> (acc * 31 + c.code) % 360 }.toFloat()
    return Color.hsl(h, 0.45f, 0.28f) to Color.hsl((h + 40) % 360, 0.35f, 0.10f)
}

@Composable
fun Placeholder(title: String, subtitle: String?, modifier: Modifier = Modifier) {
    val (a, b) = hueColors(title)
    Box(modifier.background(Brush.linearGradient(listOf(a, b))).padding(10.dp), contentAlignment = Alignment.BottomStart) {
        Column {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 17.sp, color = Color.White, maxLines = 4)
            if (!subtitle.isNullOrEmpty()) Text(subtitle, fontSize = 11.sp, color = Color.White.copy(alpha = .7f))
        }
    }
}

@Composable
fun Badge(text: String, color: Color, textColor: Color = Color.White, modifier: Modifier = Modifier) {
    Text(
        text, color = textColor, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp,
        modifier = modifier.background(color, RoundedCornerShape(3.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** Poster with focus zoom, like on streaming apps. */
@Composable
fun PosterCard(
    item: Item,
    missing: Int,
    watched: Boolean,
    onClick: () -> Unit,
    onFocus: () -> Unit = {},
    width: Dp = 132.dp,
    modifier: Modifier = Modifier,
) {
    Column(modifier.width(width)) {
        Card(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).onFocusChanged { if (it.isFocused) onFocus() },
            shape = CardDefaults.shape(RoundedCornerShape(6.dp)),
            scale = CardDefaults.scale(focusedScale = 1.08f),
            border = CardDefaults.border(focusedBorder = Border(androidx.compose.foundation.BorderStroke(3.dp, Color.White), shape = RoundedCornerShape(6.dp))),
        ) {
            Box(Modifier.fillMaxSize()) {
                Placeholder(item.title, item.year?.toString(), Modifier.fillMaxSize())
                item.meta?.poster?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                Row(Modifier.fillMaxWidth().padding(6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    when {
                        item.type == ItemType.SHOW && missing > 0 -> Badge("$missing MISSING", Palette.missing)
                        System.currentTimeMillis() - item.firstSeen < 7 * 86_400_000L && !watched -> Badge("NEW", Palette.accent)
                        else -> Spacer(Modifier)
                    }
                    if (watched) Badge("✓", Palette.ok, Color(0xFF04210F))
                }
            }
        }
    }
}

/** Wide card for "Continue watching". */
@Composable
fun WideCard(title: String, subtitle: String, image: String?, progress: Float, onClick: () -> Unit, onFocus: () -> Unit = {}, width: Dp = 236.dp) {
    Card(
        onClick = onClick,
        modifier = Modifier.width(width).aspectRatio(16f / 9f).onFocusChanged { if (it.isFocused) onFocus() },
        shape = CardDefaults.shape(RoundedCornerShape(6.dp)),
        scale = CardDefaults.scale(focusedScale = 1.06f),
        border = CardDefaults.border(focusedBorder = Border(androidx.compose.foundation.BorderStroke(3.dp, Color.White), shape = RoundedCornerShape(6.dp))),
    ) {
        Box(Modifier.fillMaxSize()) {
            val (a, b) = hueColors(title)
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(a, b))))
            image?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            Column(
                Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .85f))))
                    .padding(start = 10.dp, end = 10.dp, top = 22.dp, bottom = 8.dp),
            ) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White)
                Text(subtitle, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color(0xFFCFCFCF))
            }
            if (progress > 0f) ProgressBar(progress, Modifier.align(Alignment.BottomStart))
        }
    }
}

@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = .25f))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(3.dp).background(Palette.accent))
    }
}

@Composable
fun SectionRow(title: String, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column(Modifier.padding(bottom = 18.dp)) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 48.dp, bottom = 8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            content()
        }
    }
}

/** Primary (white) or secondary (grey) TV button. */
@Composable
fun ActionButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true) {
    androidx.tv.material3.Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = ButtonDefaults.shape(RoundedCornerShape(4.dp)),
        colors = ButtonDefaults.colors(
            containerColor = if (primary) Color.White else Color(0x99606060),
            contentColor = if (primary) Color.Black else Color.White,
            focusedContainerColor = if (primary) Color.White else Color(0xFFE6E6E6),
            focusedContentColor = Color.Black,
        ),
        scale = ButtonDefaults.scale(focusedScale = 1.06f),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
    ) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
}

/** Selectable chip (filters, seasons, choices). */
@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    androidx.tv.material3.Button(
        onClick = onClick,
        modifier = modifier,
        shape = ButtonDefaults.shape(RoundedCornerShape(50)),
        colors = ButtonDefaults.colors(
            containerColor = if (selected) Color.White else Color.Transparent,
            contentColor = if (selected) Color.Black else Color.White,
            focusedContainerColor = if (selected) Color.White else Color(0xFF3A3A3A),
            focusedContentColor = if (selected) Color.Black else Color.White,
        ),
        border = ButtonDefaults.border(
            border = Border(androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF666666)), shape = RoundedCornerShape(50)),
            focusedBorder = Border(androidx.compose.foundation.BorderStroke(2.dp, Color.White), shape = RoundedCornerShape(50)),
        ),
        scale = ButtonDefaults.scale(focusedScale = 1.05f),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
    ) { Text(text, fontSize = 13.sp) }
}

/** Text field that works with a remote: focus it and press OK to type. */
@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    onDone: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier) {
        if (label.isNotEmpty()) Text(label, fontSize = 13.sp, color = Palette.muted, modifier = Modifier.padding(bottom = 4.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
            cursorBrush = SolidColor(Color.White),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
            decorationBox = { inner ->
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(Color.Black)
                        .border(if (focused) 2.dp else 1.dp, if (focused) Color.White else Color(0xFF555555), RoundedCornerShape(4.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, color = Palette.dim, fontSize = 16.sp)
                    inner()
                }
            },
        )
    }
}

@Composable
fun MetaLine(item: Item, extra: String? = null) {
    val m = item.meta
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        m?.rating?.let { Text("★ %.1f".format(it), color = Palette.star, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
        val years = item.year?.let { y -> if (item.type == ItemType.SHOW && (m?.endYear ?: 0) > y) "$y–${m?.endYear}" else "$y" }
        years?.let { Text(it, fontSize = 14.sp, color = Color(0xFFDDDDDD)) }
        m?.certification?.let {
            Text(it, fontSize = 11.sp, modifier = Modifier.border(1.dp, Color.White.copy(alpha = .5f), RoundedCornerShape(3.dp)).padding(horizontal = 5.dp))
        }
        if (item.type == ItemType.MOVIE) m?.runtime?.let { Text(runtime(it), fontSize = 14.sp, color = Color(0xFFDDDDDD)) }
        extra?.let { Text(it, fontSize = 14.sp, color = Color(0xFFDDDDDD)) }
        if (!m?.genres.isNullOrEmpty()) Text(m!!.genres.take(3).joinToString(" · "), fontSize = 14.sp, color = Color(0xFFDDDDDD))
    }
}

fun runtime(min: Int): String = if (min >= 60) "${min / 60}h ${if (min % 60 > 0) "${min % 60}m" else ""}".trim() else "${min}m"

@Composable
fun Backdrop(url: String?, title: String, modifier: Modifier = Modifier, strong: Boolean = false) {
    Box(modifier) {
        val (a, b) = hueColors(title)
        if (url != null) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        else Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(a.copy(alpha = .8f), Palette.background))))
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to Palette.background.copy(alpha = if (strong) .97f else .92f),
                    0.45f to Palette.background.copy(alpha = if (strong) .8f else .55f),
                    1f to Color.Transparent,
                ),
            ),
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Palette.background)))
    }
}

@Composable
fun VSpace(height: Dp) = Spacer(Modifier.height(height))

@Composable
fun Dot(color: Color) = Box(Modifier.size(9.dp).clip(RoundedCornerShape(50)).background(color))
