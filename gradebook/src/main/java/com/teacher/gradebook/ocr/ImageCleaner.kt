package com.teacher.gradebook.ocr

import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/**
 * Prepares a photo of a list for text recognition: black ink on white, straightened, with the table's lines removed
 * (the recogniser reads table borders as letters).
 */
object ImageCleaner {
    class Ink(val w: Int, val h: Int, val ink: BooleanArray)

    /** [gray] holds one value 0–255 per pixel, row by row. */
    fun clean(gray: IntArray, w: Int, h: Int): Ink {
        val ink = threshold(gray, w, h)
        val angle = skewAngle(ink, w, h)
        val straight = if (angle == 0.0) ink else rotate(ink, w, h, angle)
        removeLines(straight, w, h)
        return Ink(w, h, straight)
    }

    /** Ink = clearly darker than the area around it, so shadows and uneven light don't matter. */
    private fun threshold(gray: IntArray, w: Int, h: Int): BooleanArray {
        val r = maxOf(8, w / 48)
        val sums = LongArray((w + 1) * (h + 1))
        for (y in 0 until h) {
            var row = 0L
            for (x in 0 until w) {
                row += gray[y * w + x]
                sums[(y + 1) * (w + 1) + x + 1] = sums[y * (w + 1) + x + 1] + row
            }
        }
        val out = BooleanArray(w * h)
        for (y in 0 until h) {
            val y0 = maxOf(0, y - r); val y1 = minOf(h, y + r + 1)
            for (x in 0 until w) {
                val x0 = maxOf(0, x - r); val x1 = minOf(w, x + r + 1)
                val s = sums[y1 * (w + 1) + x1] - sums[y0 * (w + 1) + x1] - sums[y1 * (w + 1) + x0] + sums[y0 * (w + 1) + x0]
                val count = (y1 - y0).toLong() * (x1 - x0)
                out[y * w + x] = gray[y * w + x] * count * 100 < s * 88
            }
        }
        return out
    }

    /** The angle (degrees, −6…6) at which the rows of ink line up best. */
    fun skewAngle(ink: BooleanArray, w: Int, h: Int): Double {
        val xs = ArrayList<Int>(); val ys = ArrayList<Int>()
        for (y in 0 until h step 2) for (x in 0 until w step 2) if (ink[y * w + x]) { xs += x; ys += y }
        if (xs.size < 100) return 0.0
        var best = 0.0; var bestScore = -1.0
        val pad = w + 10
        var a = -6.0
        while (a <= 6.0001) {
            val t = tan(Math.toRadians(a))
            val hist = IntArray(h + 2 * pad)
            for (i in xs.indices) {
                val row = (ys[i] - xs[i] * t).roundToInt() + pad
                if (row in hist.indices) hist[row]++
            }
            var score = 0.0
            for (c in hist) score += c.toDouble() * c
            if (score > bestScore) { bestScore = score; best = a }
            a += 0.2
        }
        return if (kotlin.math.abs(best) < 0.1) 0.0 else best
    }

    private fun rotate(ink: BooleanArray, w: Int, h: Int, degrees: Double): BooleanArray {
        val a = Math.toRadians(degrees)
        val c = cos(a); val s = sin(a)
        val cx = w / 2.0; val cy = h / 2.0
        val out = BooleanArray(w * h)
        for (y in 0 until h) {
            val dy = y - cy
            for (x in 0 until w) {
                val dx = x - cx
                val sx = (cx + dx * c - dy * s).roundToInt()
                val sy = (cy + dx * s + dy * c).roundToInt()
                if (sx in 0 until w && sy in 0 until h) out[y * w + x] = ink[sy * w + sx]
            }
        }
        return out
    }

    private fun removeLines(ink: BooleanArray, w: Int, h: Int) {
        val line = BooleanArray(w * h)
        val minH = maxOf(40, w / 6)
        for (y in 0 until h) {
            var x = 0
            while (x < w) {
                if (!ink[y * w + x]) { x++; continue }
                val start = x
                while (x < w && ink[y * w + x]) x++
                if (x - start >= minH) for (i in start until x) line[y * w + i] = true
            }
        }
        val minV = maxOf(60, h / 25)
        for (x in 0 until w) {
            var y = 0
            while (y < h) {
                if (!ink[y * w + x]) { y++; continue }
                val start = y
                while (y < h && ink[y * w + x]) y++
                if (y - start >= minV) for (i in start until y) line[i * w + x] = true
            }
        }
        // Clear the lines and the pixel around them.
        for (y in 0 until h) for (x in 0 until w) {
            if (!line[y * w + x]) continue
            for (dy in -1..1) for (dx in -1..1) {
                val nx = x + dx; val ny = y + dy
                if (nx in 0 until w && ny in 0 until h) ink[ny * w + nx] = false
            }
        }
    }
}
