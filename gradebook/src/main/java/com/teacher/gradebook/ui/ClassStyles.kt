package com.teacher.gradebook.ui

import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** What is drawn over a class card's colour. */
enum class Pattern(val id: String, val label: String, val group: String) {
    PLAIN("plain", "Plain", "No pattern"),
    DOODLES("doodles", "Doodles", "Doodles"),
    MATH("math", "Math", "Doodles"),
    LETTERS("letters", "Letters", "Doodles"),
    WAVES("waves", "Waves", "Wallpapers"),
    MOUNTAINS("mountains", "Mountains", "Wallpapers"),
    BOKEH("bokeh", "Bokeh", "Wallpapers"),
    NIGHT("night", "Night sky", "Wallpapers");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: PLAIN
    }
}

const val CLASS_COLOURS = 8

/** The class colour with its pattern on top. Put it after a clip(). */
fun Modifier.classStyle(colorIndex: Int, pattern: Pattern, measurer: TextMeasurer): Modifier =
    background(classBrush(colorIndex)).drawBehind { drawPattern(pattern, measurer, classColor(colorIndex)) }

private val ink = Color.White

fun DrawScope.drawPattern(pattern: Pattern, measurer: TextMeasurer, base: Color) {
    val u = density // one dp in pixels
    when (pattern) {
        Pattern.PLAIN -> {}
        Pattern.DOODLES -> grid(56 * u, 1) { rnd ->
            val stroke = Stroke(2.4f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val c = ink.copy(alpha = 0.17f)
            val s = 11 * u
            when (rnd.nextInt(8)) {
                0 -> drawPath(star(s), c, style = stroke)
                1 -> drawPath(Path().apply { moveTo(-s, 0f); lineTo(-s / 3, s * 0.7f); lineTo(s, -s * 0.7f) }, c, style = stroke)
                2 -> drawCircle(c, s * 0.7f, Offset.Zero, style = stroke)
                3 -> drawPath(Path().apply {
                    moveTo(-s, 0f)
                    for (i in 0..3) relativeQuadraticTo(s / 4, if (i % 2 == 0) -s / 1.5f else s / 1.5f, s / 2, 0f)
                }, c, style = stroke)
                4 -> drawPath(Path().apply { moveTo(0f, -s); lineTo(s, s * 0.8f); lineTo(-s, s * 0.8f); close() }, c, style = stroke)
                5 -> { drawLine(c, Offset(-s * 0.7f, 0f), Offset(s * 0.7f, 0f), stroke.width, StrokeCap.Round)
                    drawLine(c, Offset(0f, -s * 0.7f), Offset(0f, s * 0.7f), stroke.width, StrokeCap.Round) }
                6 -> drawPath(pencil(s), c, style = stroke)
                else -> drawPath(heart(s), c, style = stroke)
            }
        }
        Pattern.MATH -> glyphs(measurer, listOf("π", "∑", "√", "÷", "×", "∞", "%", "=", "+", "x²", "½", "Δ", "∫", "≠"), 2)
        Pattern.LETTERS -> glyphs(measurer, listOf("A", "b", "C", "a", "B", "c", "أ", "ب", "ت", "ج", "?", "!", "Aa", "ض", "é"), 3)
        Pattern.WAVES -> {
            val h = size.height; val w = size.width
            listOf(0.42f to 0.10f, 0.56f to 0.13f, 0.70f to 0.16f, 0.84f to 0.20f).forEachIndexed { i, (top, a) ->
                val amp = h * 0.07f; val len = w / (1.2f + i * 0.35f)
                val path = Path().apply {
                    moveTo(0f, h)
                    var x = 0f
                    lineTo(0f, h * top)
                    while (x <= w + len) {
                        lineTo(x, h * top + amp * sin((x / len) * 2 * PI.toFloat() + i).toFloat())
                        x += 6 * u
                    }
                    lineTo(w, h); close()
                }
                drawPath(path, ink.copy(alpha = a))
            }
        }
        Pattern.MOUNTAINS -> {
            val h = size.height; val w = size.width
            drawCircle(Brush.radialGradient(listOf(ink.copy(alpha = 0.45f), Color.Transparent), Offset(w * 0.84f, h * 0.5f), h * 0.32f),
                h * 0.32f, Offset(w * 0.84f, h * 0.5f))
            drawCircle(ink.copy(alpha = 0.35f), h * 0.11f, Offset(w * 0.84f, h * 0.5f))
            fun ridge(points: List<Pair<Float, Float>>, color: Color) = drawPath(Path().apply {
                moveTo(0f, h); points.forEach { (x, y) -> lineTo(w * x, h * y) }; lineTo(w, h); close()
            }, color)
            ridge(listOf(0f to 0.62f, 0.18f to 0.40f, 0.33f to 0.58f, 0.52f to 0.30f, 0.70f to 0.55f, 0.86f to 0.42f, 1f to 0.56f), ink.copy(alpha = 0.13f))
            ridge(listOf(0f to 0.75f, 0.22f to 0.55f, 0.40f to 0.72f, 0.62f to 0.50f, 0.80f to 0.70f, 1f to 0.60f), ink.copy(alpha = 0.18f))
            ridge(listOf(0f to 0.86f, 0.30f to 0.72f, 0.55f to 0.86f, 0.78f to 0.76f, 1f to 0.84f), Color.Black.copy(alpha = 0.14f))
        }
        Pattern.BOKEH -> {
            val rnd = Random(7)
            repeat((size.width * size.height / (2600 * u * u)).toInt().coerceIn(12, 60)) {
                val r = (8 + rnd.nextFloat() * 40) * u
                val c = Offset(rnd.nextFloat() * size.width, rnd.nextFloat() * size.height)
                drawCircle(Brush.radialGradient(listOf(ink.copy(alpha = 0.05f + rnd.nextFloat() * 0.16f), Color.Transparent), c, r), r, c)
            }
        }
        Pattern.NIGHT -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1030).copy(alpha = 0.78f), base.copy(alpha = 0.0f))))
            val rnd = Random(11)
            repeat((size.width * size.height / (900 * u * u)).toInt().coerceIn(20, 160)) {
                val p = Offset(rnd.nextFloat() * size.width, rnd.nextFloat() * size.height * 0.85f)
                drawCircle(ink.copy(alpha = 0.25f + rnd.nextFloat() * 0.6f), (0.6f + rnd.nextFloat() * 1.4f) * u, p)
            }
            val m = Offset(size.width * 0.86f, size.height * 0.56f); val r = 18 * u
            val moon = Path().apply { addOval(androidx.compose.ui.geometry.Rect(m, r)) }
            val bite = Path().apply { addOval(androidx.compose.ui.geometry.Rect(m + Offset(r * 0.55f, -r * 0.35f), r)) }
            drawCircle(Brush.radialGradient(listOf(ink.copy(alpha = 0.25f), Color.Transparent), m, r * 3), r * 3, m)
            drawPath(Path.combine(PathOperation.Difference, moon, bite), ink.copy(alpha = 0.9f))
        }
    }
}


/** Calls [draw] at the centre of every cell of a grid (with a little random shift and turn). */
private fun DrawScope.grid(cell: Float, seed: Int, draw: DrawScope.(Random) -> Unit) {
    val rnd = Random(seed)
    var row = 0
    var y = cell / 2
    while (y < size.height + cell) {
        var x = if (row % 2 == 0) cell / 2 else cell
        while (x < size.width + cell) {
            val jitter = Offset((rnd.nextFloat() - 0.5f) * cell * 0.35f, (rnd.nextFloat() - 0.5f) * cell * 0.35f)
            val angle = (rnd.nextFloat() - 0.5f) * 50f
            translate(x + jitter.x, y + jitter.y) { rotate(angle, Offset.Zero) { draw(rnd) } }
            x += cell
        }
        y += cell * 0.86f; row++
    }
}

private fun DrawScope.glyphs(measurer: TextMeasurer, set: List<String>, seed: Int) = grid(58 * density, seed) { rnd ->
    val layout = measurer.measure(
        set[rnd.nextInt(set.size)],
        TextStyle(color = ink.copy(alpha = 0.2f), fontSize = (18 + rnd.nextInt(12)).sp, fontWeight = FontWeight.Bold),
    )
    drawText(layout, topLeft = Offset(-layout.size.width / 2f, -layout.size.height / 2f))
}

private fun star(s: Float) = Path().apply {
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) s else s * 0.45f
        val a = -PI / 2 + i * PI / 5
        val p = Offset((r * cos(a)).toFloat(), (r * sin(a)).toFloat())
        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
    }
    close()
}

private fun pencil(s: Float) = Path().apply {
    moveTo(-s, s * 0.25f); lineTo(s * 0.55f, s * 0.25f); lineTo(s, 0f); lineTo(s * 0.55f, -s * 0.25f); lineTo(-s, -s * 0.25f); close()
    moveTo(s * 0.55f, s * 0.25f); lineTo(s * 0.55f, -s * 0.25f)
}

private fun heart(s: Float) = Path().apply {
    moveTo(0f, s * 0.8f)
    cubicTo(-s * 1.3f, -s * 0.1f, -s * 0.5f, -s * 1.1f, 0f, -s * 0.35f)
    cubicTo(s * 0.5f, -s * 1.1f, s * 1.3f, -s * 0.1f, 0f, s * 0.8f)
    close()
}
