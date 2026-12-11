package com.gr4nt.aurabrowser.download.core

/**
 * A byte range of the file, [start]..[end] inclusive. [end] can shrink while a worker is on it,
 * when another worker takes over its second half ("dynamic re-splitting").
 */
data class Segment(val start: Long, val end: Long, val downloaded: Long = 0) {
    val next: Long get() = start + downloaded
    val remaining: Long get() = (end - next + 1).coerceAtLeast(0)
    val done: Boolean get() = next > end
}

object SegmentPlanner {
    /** Segments smaller than this are never split off. */
    const val MIN_SPLIT = 256L * 1024

    /**
     * Splits [total] bytes into up to [connections] equal segments, none smaller than [minSegment].
     */
    fun plan(total: Long, connections: Int, minSegment: Long = MIN_SPLIT): List<Segment> {
        require(total > 0) { "total must be positive" }
        val n = connections.coerceIn(1, 32).toLong().coerceAtMost((total / minSegment).coerceAtLeast(1)).toInt()
        val size = total / n
        return List(n) { i ->
            val start = i * size
            val end = if (i == n - 1) total - 1 else start + size - 1
            Segment(start, end)
        }
    }

    /**
     * Picks the segment with the most bytes left and splits it in two. Returns the index of the
     * segment that was shrunk and the new second half, or null if nothing is worth splitting.
     * [busy] tells whether a segment already has a worker (an idle unfinished one is handed out whole).
     */
    fun split(segments: List<Segment>, busy: (Int) -> Boolean, minSplit: Long = MIN_SPLIT): Pair<Int, Segment>? {
        var best = -1
        for (i in segments.indices) {
            val s = segments[i]
            if (s.done || !busy(i)) continue
            if (best < 0 || s.remaining > segments[best].remaining) best = i
        }
        if (best < 0) return null
        val s = segments[best]
        if (s.remaining < minSplit * 2) return null
        val mid = s.next + s.remaining / 2
        return best to Segment(mid, s.end)
    }
}
