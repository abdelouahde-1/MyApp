package com.teacher.lessons.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Light = lightColorScheme(
    primary = Color(0xFF4F46E5),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = Color(0xFF0EA5A4),
    secondaryContainer = Color(0xFFCCFBF1),
    background = Color(0xFFF5F6FB),
    surface = Color(0xFFF5F6FB),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFEEF0F8),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFE6E8F2),
    onSurface = Color(0xFF151827),
    onSurfaceVariant = Color(0xFF5B6075),
    outline = Color(0xFFC3C7D6),
    outlineVariant = Color(0xFFE1E4EE),
    error = Color(0xFFDC2626),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFA5B4FC),
    onPrimary = Color(0xFF1E1B4B),
    primaryContainer = Color(0xFF3730A3),
    secondary = Color(0xFF5EEAD4),
    onPrimaryContainer = Color(0xFFE0E7FF),
    background = Color(0xFF0B0E1A),
    onBackground = Color(0xFFEDEFFA),
    surface = Color(0xFF0B0E1A),
    onSurface = Color(0xFFEDEFFA),
    onSurfaceVariant = Color(0xFFA3A9C2),
    outline = Color(0xFF4A5070),
    outlineVariant = Color(0xFF2A3049),
    surfaceContainerLowest = Color(0xFF181C2E),
    surfaceContainerLow = Color(0xFF181C2E),
    surfaceContainer = Color(0xFF1D2236),
    surfaceContainerHigh = Color(0xFF22283E),
    surfaceContainerHighest = Color(0xFF2A3049),
)

/**
 * The app's backdrop: the background colour with soft glows of the brand colours,
 * so screens don't look flat (light and dark mode).
 */
@Composable
fun AppBackground(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val base = MaterialTheme.colorScheme.background
    Box(
        modifier
            .fillMaxSize()
            .background(base)
            .drawBehind {
                fun glow(color: Color, alpha: Float, x: Float, y: Float, r: Float) = drawCircle(
                    Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), Offset(x, y), r),
                    radius = r, center = Offset(x, y),
                )
                val w = size.width; val h = size.height
                glow(Color(0xFF6366F1), if (dark) 0.45f else 0.22f, w * 0.1f, h * 0.02f, w * 0.95f)
                glow(Color(0xFFEC4899), if (dark) 0.25f else 0.13f, w * 1.0f, h * 0.18f, w * 0.75f)
                glow(Color(0xFF0EA5A4), if (dark) 0.20f else 0.10f, w * 0.0f, h * 0.75f, w * 0.9f)
            },
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) { content() }
    }
}

@Composable
fun LessonsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        shapes = Shapes(
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(24.dp),
        ),
        content = content,
    )
}

/** Colours of each level, like the books: yellow for 1st Bac, blue for 2nd Bac. */
fun levelBrush(planId: String) = Brush.linearGradient(
    if (planId == "bac1") listOf(Color(0xFFD97706), Color(0xFFF59E0B), Color(0xFFEAB308))
    else listOf(Color(0xFF1D4ED8), Color(0xFF2563EB), Color(0xFF0EA5E9)),
)
fun levelColor(planId: String) = if (planId == "bac1") Color(0xFFD97706) else Color(0xFF2563EB)

fun kindColor(kind: com.teacher.lessons.data.Kind): Color = when (kind) {
    com.teacher.lessons.data.Kind.INTRODUCTION -> Color(0xFF64748B)
    com.teacher.lessons.data.Kind.VOCABULARY -> Color(0xFF7C3AED)
    com.teacher.lessons.data.Kind.LISTENING -> Color(0xFF0D9488)
    com.teacher.lessons.data.Kind.SPEAKING -> Color(0xFF0891B2)
    com.teacher.lessons.data.Kind.FUNCTION -> Color(0xFFDB2777)
    com.teacher.lessons.data.Kind.GRAMMAR -> Color(0xFF2563EB)
    com.teacher.lessons.data.Kind.READING -> Color(0xFF16A34A)
    com.teacher.lessons.data.Kind.WRITING -> Color(0xFFEA580C)
    com.teacher.lessons.data.Kind.SONG -> Color(0xFFE11D48)
    com.teacher.lessons.data.Kind.TEST -> Color(0xFFDC2626)
}
