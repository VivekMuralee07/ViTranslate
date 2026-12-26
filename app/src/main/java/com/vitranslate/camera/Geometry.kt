package com.vitranslate.camera

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A line the camera read: its text and its four corners (top-left, top-right, bottom-right,
 * bottom-left) in the picture's pixels, so tilted text keeps its tilt.
 */
data class SeenLine(val text: String, val corners: List<Float>) {
    init {
        require(corners.size == 8) { "four corners" }
    }

    companion object {
        /**
         * A line from its level bounding [left]..[bottom] and its tilt. The camera hands over boxes
         * already in the screen's coordinates but corner points still in the sensor's (turned a
         * quarter for a phone held upright), so the corners are used only for the tilt, folded
         * into ±45°, and the turned rectangle is rebuilt inside the box.
         */
        fun tilted(text: String, left: Float, top: Float, right: Float, bottom: Float, rawAngle: Float): SeenLine {
            var a = rawAngle % 90f
            if (a > 45f) a -= 90f
            if (a < -45f) a += 90f
            val bw = right - left
            val bh = bottom - top
            // Only small tilts can be undone from the box; steep ones are drawn level.
            if (abs(a) < 1f || abs(a) > 30f) return box(text, left, top, right, bottom)
            val rad = Math.toRadians(a.toDouble())
            val c = abs(cos(rad)).toFloat()
            val sn = abs(sin(rad)).toFloat()
            val d = c * c - sn * sn
            val w = ((bw * c - bh * sn) / d).coerceAtLeast(bw * 0.5f)
            val h = ((bh * c - bw * sn) / d).coerceAtLeast(1f)
            if (h > bh || w > bw * 1.2f) return box(text, left, top, right, bottom)
            val cx = (left + right) / 2; val cy = (top + bottom) / 2
            val cosA = cos(rad).toFloat(); val sinA = sin(rad).toFloat()
            val pts = listOf(-w / 2 to -h / 2, w / 2 to -h / 2, w / 2 to h / 2, -w / 2 to h / 2)
            return SeenLine(text, pts.flatMap { (u, v) -> listOf(cx + u * cosA - v * sinA, cy + u * sinA + v * cosA) })
        }

        /** The slope of the top edge of four corners, in degrees. */
        fun slope(corners: List<Float>): Float =
            Math.toDegrees(atan2((corners[3] - corners[1]).toDouble(), (corners[2] - corners[0]).toDouble())).toFloat()

        /** A level line from its box. */
        fun box(text: String, left: Float, top: Float, right: Float, bottom: Float) =
            SeenLine(text, listOf(left, top, right, top, right, bottom, left, bottom))
    }
}

/** A block the camera read: lines that belong together, in reading order. */
data class SeenBlock(val lines: List<SeenLine>) {
    val text: String get() = lines.joinToString("\n") { it.text }
}

/** Where a piece of text sits: a rectangle around its centre, turned by [angle] degrees. */
data class Placement(val cx: Float, val cy: Float, val width: Float, val height: Float, val angle: Float) {
    val left get() = cx - width / 2
    val top get() = cy - height / 2

    /** Overlap of the level boxes around both, 0 to 1; enough to tell the same sign apart from a neighbour. */
    fun overlap(o: Placement): Float {
        val ix = min(cx + width / 2, o.cx + o.width / 2) - max(cx - width / 2, o.cx - o.width / 2)
        val iy = min(cy + height / 2, o.cy + o.height / 2) - max(cy - height / 2, o.cy - o.height / 2)
        if (ix <= 0 || iy <= 0) return 0f
        val inter = ix * iy
        return inter / (width * height + o.width * o.height - inter)
    }

    /** Moves part of the way to [to], or jumps there if it is far: steady under a hand, quick on a new sign. */
    fun towards(to: Placement, amount: Float): Placement {
        val far = abs(to.cx - cx) > width * 0.6f || abs(to.cy - cy) > height * 0.9f
        if (far) return to
        fun mix(a: Float, b: Float) = a + (b - a) * amount
        return Placement(mix(cx, to.cx), mix(cy, to.cy), mix(width, to.width), mix(height, to.height), mix(angle, to.angle))
    }

    fun scaled(sx: Float, sy: Float, dx: Float = 0f, dy: Float = 0f) =
        Placement(cx * sx + dx, cy * sy + dy, width * sx, height * sy, angle)

    companion object {
        /**
         * The turned rectangle that holds all of [lines]. The angle is the lines' average slope;
         * text is rarely more than a little tilted, so steep readings are taken as level.
         */
        fun around(lines: List<SeenLine>): Placement {
            val angles = lines.map { l ->
                val c = l.corners
                Math.toDegrees(atan2((c[3] - c[1]).toDouble(), (c[2] - c[0]).toDouble())).toFloat()
            }
            val avg = angles.average().toFloat().let { if (abs(it) > 45f) 0f else it }
            val rad = Math.toRadians(avg.toDouble())
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            // Turn every corner level, take the box around them, turn its centre back.
            var minU = Float.MAX_VALUE; var maxU = -Float.MAX_VALUE
            var minV = Float.MAX_VALUE; var maxV = -Float.MAX_VALUE
            lines.forEach { l ->
                for (i in 0 until 4) {
                    val x = l.corners[2 * i]; val y = l.corners[2 * i + 1]
                    val u = x * cosA + y * sinA
                    val v = -x * sinA + y * cosA
                    minU = min(minU, u); maxU = max(maxU, u); minV = min(minV, v); maxV = max(maxV, v)
                }
            }
            val cu = (minU + maxU) / 2; val cv = (minV + maxV) / 2
            return Placement(cu * cosA - cv * sinA, cu * sinA + cv * cosA, maxU - minU, maxV - minV, avg)
        }

        fun distance(a: Placement, b: Placement) = hypot(a.cx - b.cx, a.cy - b.cy)
    }
}

/** Text to translate as one piece, and where it goes. */
data class TextPiece(val text: String, val placement: Placement, val lines: List<String>)

object Layout {
    /**
     * Splits a block into the pieces to translate. A menu or a price list reads as one item per
     * line, so each line is translated and placed on its own; a paragraph is translated whole
     * (a sentence split at line ends translates badly) and fills the block.
     */
    fun pieces(block: SeenBlock, joinNoSpaces: Boolean): List<TextPiece> {
        val lines = block.lines.filter { it.text.isNotBlank() }
        if (lines.isEmpty()) return emptyList()
        return if (lines.size > 1 && looksLikeProse(lines, joinNoSpaces)) {
            val texts = lines.map { it.text.trim() }
            TextPiece(CameraText.joinLines(texts, joinNoSpaces), Placement.around(lines), texts).let(::listOf)
        } else {
            lines.map { TextPiece(it.text.trim(), Placement.around(listOf(it)), listOf(it.text.trim())) }
        }
    }

    /**
     * Running text: every line but the last is long and about as wide as the widest, as when a
     * sentence wraps. Anything else (table cells, menus, labels, headings) is translated line by line.
     */
    fun looksLikeProse(lines: List<SeenLine>, noSpaces: Boolean): Boolean {
        if (lines.size < 2) return false
        val texts = lines.map { it.text.trim() }
        if (looksLikeList(texts, noSpaces)) return false
        val widths = lines.map { Placement.around(listOf(it)).width }
        val widest = widths.max()
        val minLength = if (noSpaces) 10 else 20
        // Mostly numbers (times, prices) or, in Chinese and Japanese, words with gaps between them: a table.
        val tableLike = texts.any { t -> t.count(Char::isDigit) * 3 >= t.length || (noSpaces && t.count { it == ' ' } >= 2) }
        if (tableLike) return false
        return lines.indices.toList().dropLast(1).all { i -> texts[i].length >= minLength && widths[i] >= widest * 0.75f }
    }

    /** Lines that each stand alone: most carry a number (prices), or all are short and none runs on into the next. */
    fun looksLikeList(lines: List<String>, noSpaces: Boolean): Boolean {
        if (lines.size < 2) return false
        val withNumbers = lines.count { l -> l.any(Char::isDigit) && l.any(Char::isLetter) }
        if (withNumbers * 2 >= lines.size) return true
        val short = lines.all { l -> if (noSpaces) l.trim().length <= 8 else l.trim().split(Regex("\\s+")).size <= 3 }
        val runsOn = lines.zipWithNext().any { (a, b) ->
            val end = a.trimEnd()
            end.endsWith(",") || end.endsWith("-") || (!noSpaces && b.trimStart().firstOrNull()?.isLowerCase() == true)
        }
        return short && !runsOn
    }
}

/**
 * How a picture is drawn in a view: scaled by [scale] and shifted by [dx], [dy]. Positions read
 * from the picture go through [toView]; positions on screen go back through [toImage].
 */
data class Fit(val scale: Float, val dx: Float, val dy: Float) {
    fun toView(p: Placement) = p.scaled(scale, scale, dx, dy)

    fun toImage(p: Placement) = Placement((p.cx - dx) / scale, (p.cy - dy) / scale, p.width / scale, p.height / scale, p.angle)

    companion object {
        val SAME = Fit(1f, 0f, 0f)

        /** The whole picture, as large as fits, centred. */
        fun contain(imageW: Int, imageH: Int, viewW: Int, viewH: Int): Fit {
            val s = minOf(viewW.toFloat() / imageW, viewH.toFloat() / imageH)
            return Fit(s, (viewW - imageW * s) / 2, (viewH - imageH * s) / 2)
        }

        /** Filling the view, cropped at the edges and centred, as the camera preview is drawn. */
        fun cover(imageW: Int, imageH: Int, viewW: Int, viewH: Int): Fit {
            val s = maxOf(viewW.toFloat() / imageW, viewH.toFloat() / imageH)
            return Fit(s, (viewW - imageW * s) / 2, (viewH - imageH * s) / 2)
        }
    }
}

/**
 * Splits a line the reader saw at the gaps between its words. On a timetable or a board one
 * "line" often runs across several columns ("瑞芳 06:13 06:26 猴硐"); each cell is read and
 * translated on its own, as a person reads the table.
 */
object Cells {
    data class Word(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

    /** Groups of words with no gap wider than [gapFactor] times the line's height between them. */
    fun split(words: List<Word>, gapFactor: Float = 0.9f): List<List<Word>> {
        if (words.size < 2) return listOf(words)
        val sorted = words.sortedBy { it.left }
        val height = sorted.map { it.bottom - it.top }.sorted()[sorted.size / 2].coerceAtLeast(1f)
        val groups = mutableListOf(mutableListOf(sorted.first()))
        for (w in sorted.drop(1)) {
            val prev = groups.last().last()
            if (w.left - prev.right > height * gapFactor) groups += mutableListOf(w) else groups.last() += w
        }
        // A heading spaced out letter by letter ("出　口") stays one piece.
        if (groups.size > 1 && groups.all { it.size == 1 && it[0].text.trim().length == 1 }) return listOf(sorted)
        return groups
    }

    /** The words of one cell as text: no spaces between Chinese, Japanese or Korean characters. */
    fun join(words: List<Word>): String = buildString {
        for (w in words) {
            val t = w.text.trim()
            if (t.isEmpty()) continue
            if (isNotEmpty() && !(isWide(last()) && isWide(t.first()))) append(' ')
            append(t)
        }
    }

    private fun isWide(c: Char): Boolean = when (Character.UnicodeScript.of(c.code)) {
        Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.HANGUL -> true
        else -> c in '\u3000'..'\u303F' || c in '\uFF00'..'\uFFEF'
    }
}
