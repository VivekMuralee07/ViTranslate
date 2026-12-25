package com.vitranslate.camera

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** The colours of a sign: its background and its lettering, as ARGB. */
data class SignColors(val background: Int, val text: Int) {
    companion object {
        val PLAIN = SignColors(0xFFFFFFFF.toInt(), 0xFF14161C.toInt())

        /**
         * Reads a sign's colours from a picture ([pixels], [width] × [height], ARGB) inside
         * [p]: the background is the typical colour around the edge of the text, the lettering
         * the colours inside that differ most from it. If the two end up too close to read, the
         * lettering becomes black or white, whichever reads better.
         */
        fun estimate(pixels: IntArray, width: Int, height: Int, p: Placement): SignColors =
            estimate(width, height, p) { x, y -> pixels[y * width + x] }

        /** As above, reading each pixel through [pixel] (x, y), so a whole picture need not be copied. */
        fun estimate(width: Int, height: Int, p: Placement, pixel: (Int, Int) -> Int): SignColors {
            val rad = Math.toRadians(p.angle.toDouble())
            val cosA = cos(rad).toFloat(); val sinA = sin(rad).toFloat()
            fun at(u: Float, v: Float): Int? {
                // u, v from -0.5 to 0.5 across the turned rectangle.
                val dx = u * p.width; val dy = v * p.height
                val x = (p.cx + dx * cosA - dy * sinA).toInt()
                val y = (p.cy + dx * sinA + dy * cosA).toInt()
                return if (x in 0 until width && y in 0 until height) pixel(x, y) else null
            }
            val edge = ArrayList<Int>()
            val steps = 16
            // Just outside the text's box, where the letters' strokes don't reach.
            val out = 0.6f
            for (i in 0..steps) {
                val t = -0.5f + i.toFloat() / steps
                listOf(at(t, -out), at(t, out), at(-out, t), at(out, t)).forEach { if (it != null) edge += it }
            }
            if (edge.isEmpty()) return PLAIN
            val bg = median(edge)
            val inside = ArrayList<Int>()
            for (i in 1 until 14) for (j in 1 until 8) at(-0.5f + i / 14f, -0.5f + j / 8f)?.let { inside += it }
            val far = inside.sortedByDescending { distance(it, bg) }.take(max(1, inside.size / 7))
            var text = if (far.isEmpty()) blackOrWhite(bg) else average(far)
            if (contrast(text, bg) < 3.0) text = blackOrWhite(bg)
            return SignColors(bg or (0xFF shl 24), text or (0xFF shl 24))
        }

        fun blackOrWhite(bg: Int): Int =
            if (contrast(0xFF000000.toInt(), bg) >= contrast(0xFFFFFFFF.toInt(), bg)) 0xFF14161C.toInt() else 0xFFFFFFFF.toInt()

        /** WCAG contrast ratio, 1 to 21. */
        fun contrast(a: Int, b: Int): Double {
            val la = luminance(a); val lb = luminance(b)
            return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
        }

        private fun luminance(c: Int): Double {
            fun ch(v: Int): Double = (v / 255.0).let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
            return 0.2126 * ch(c shr 16 and 0xFF) + 0.7152 * ch(c shr 8 and 0xFF) + 0.0722 * ch(c and 0xFF)
        }

        private fun distance(a: Int, b: Int): Double {
            val dr = (a shr 16 and 0xFF) - (b shr 16 and 0xFF)
            val dg = (a shr 8 and 0xFF) - (b shr 8 and 0xFF)
            val db = (a and 0xFF) - (b and 0xFF)
            return sqrt((dr * dr + dg * dg + db * db).toDouble())
        }

        private fun median(cs: List<Int>): Int {
            fun ch(shift: Int) = cs.map { it shr shift and 0xFF }.sorted()[cs.size / 2]
            return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }

        private fun average(cs: List<Int>): Int {
            fun ch(shift: Int) = cs.sumOf { it shr shift and 0xFF } / cs.size
            return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
    }
}
