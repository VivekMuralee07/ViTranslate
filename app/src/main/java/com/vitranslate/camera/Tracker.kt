package com.vitranslate.camera

/** A piece of text followed from frame to frame. [id] stays the same while it is on screen. */
data class Tracked(
    val id: Long,
    val key: String,
    val text: String,
    val lines: List<String>,
    val placement: Placement,
    val lastSeen: Long,
)

/**
 * Follows text between frames so the translations glide with the picture instead of jumping:
 * each new reading is matched to what was on screen (same words, or failing that the same
 * place), its position is eased towards the new one, and text the reader misses for a frame
 * or two stays up for a moment instead of flickering.
 */
class Tracker(private val graceMs: Long = 700, private val ease: Float = 0.55f) {
    private var tracks: List<Tracked> = emptyList()
    private var nextId = 1L

    val current: List<Tracked> get() = tracks

    fun update(pieces: List<TextPiece>, now: Long, smooth: Boolean = true): List<Tracked> {
        val free = tracks.toMutableList()
        val next = ArrayList<Tracked>(pieces.size)
        val keyed = pieces.map { it to CameraText.key(it.text) }
        // Same words first, nearest if a sign repeats; then the same place, for a reading that changed slightly.
        val unmatched = ArrayList<Pair<TextPiece, String>>()
        keyed.forEach { (piece, key) ->
            val same = free.filter { it.key == key }.minByOrNull { Placement.distance(it.placement, piece.placement) }
            if (same != null) {
                free -= same
                next += follow(same, piece, key, now, smooth)
            } else {
                unmatched += piece to key
            }
        }
        unmatched.forEach { (piece, key) ->
            val near = free.maxByOrNull { it.placement.overlap(piece.placement) }?.takeIf { it.placement.overlap(piece.placement) > 0.35f }
            if (near != null) {
                free -= near
                next += follow(near, piece, key, now, smooth)
            } else {
                next += Tracked(nextId++, key, piece.text, piece.lines, piece.placement, now)
            }
        }
        // Missed this frame: keep for a moment.
        next += free.filter { now - it.lastSeen <= graceMs }
        tracks = next
        return next
    }

    private fun follow(t: Tracked, piece: TextPiece, key: String, now: Long, smooth: Boolean) = t.copy(
        key = key,
        text = piece.text,
        lines = piece.lines,
        placement = if (smooth) t.placement.towards(piece.placement, ease) else piece.placement,
        lastSeen = now,
    )

    fun clear() {
        tracks = emptyList()
    }
}
