package com.devlyon.oaflix

/** The intro playlist and the feature use different clocks. */
internal object ViewerPlaybackPolicy {
    const val FEATURE = "oaflix-feature"
    const val BRAND = "oaflix-brand-intro"
    const val CREATOR = "oaflix-creator-intro"
    const val RECAP = "oaflix-creator-recap"
    const val TRAILER = "oaflix-trailer"

    data class Cursor(val mediaId: String, val positionMs: Long)
    data class Start(val index: Int, val positionMs: Long)
    data class Bookmark(val cursor: Cursor, val durationMs: Long, val savedAtMs: Long, val completed: Boolean) {
        val historyMarker: Long get() = if (completed) 0L else cursor.positionMs.coerceAtLeast(1L)
    }
    data class Segment(val mediaId: String, val durationMs: Long?)
    data class Progress(val positionMs: Long?, val durationMs: Long?)

    fun shouldResumeFromPlayButton(savedFeatureMs: Long): Boolean = savedFeatureMs > 0L

    /** Fresh Play starts at the official opening. Resume starts at the exact saved
     * item and timestamp, without replaying an opening that was already watched.
     * Existing server history is feature-relative, so older installations still resume correctly. */
    fun startSession(items: List<String>, current: Cursor?, savedFeatureMs: Long, resumeRequested: Boolean,
                     savedCursor: Cursor? = null): Start {
        if (current != null) {
            if (isResumeItem(current.mediaId) && current.mediaId != FEATURE && current.mediaId !in items)
                return Start(items.indexOf(FEATURE).takeIf { it >= 0 } ?: 0, 0L)
            return start(items, current, if (resumeRequested) savedFeatureMs else 0L)
        }
        if (!resumeRequested) return start(items, null, 0L)
        if (savedCursor != null) {
            val index = items.indexOf(savedCursor.mediaId)
            if (index >= 0) return Start(index, savedCursor.positionMs.coerceAtLeast(0L))
            // A removed intro has no meaningful feature-relative offset.
            return Start(items.indexOf(FEATURE).takeIf { it >= 0 } ?: 0, 0L)
        }
        return start(items, null, savedFeatureMs)
    }

    fun isResumeItem(mediaId: String?): Boolean = mediaId == BRAND || mediaId == CREATOR || mediaId == RECAP || mediaId == FEATURE

    /** Unknown durations never become zero-length segments or reset the displayed clock. */
    fun progress(segments: List<Segment>, cursor: Cursor?): Progress {
        val total = if (segments.isNotEmpty() && segments.all { (it.durationMs ?: 0L) > 0L })
            segments.sumOf { it.durationMs!! } else null
        val index = segments.indexOfFirst { it.mediaId == cursor?.mediaId }
        val position = if (cursor == null || index < 0 || segments.take(index).any { (it.durationMs ?: 0L) <= 0L }) null
        else segments.take(index).sumOf { it.durationMs!! } +
            cursor.positionMs.coerceIn(0L, segments[index].durationMs?.takeIf { it > 0L } ?: Long.MAX_VALUE)
        return Progress(position?.let { if (total != null) it.coerceAtMost(total) else it }, total)
    }

    /** Map a global slider timestamp to a precise playlist item. Never guess at an unknown boundary. */
    fun target(segments: List<Segment>, globalMs: Long): Start? {
        val total = progress(segments, null).durationMs ?: return null
        var remaining = globalMs.coerceIn(0L, total)
        segments.forEachIndexed { index, segment ->
            val length = segment.durationMs!!
            if (remaining < length || index == segments.lastIndex)
                return Start(index, remaining.coerceAtMost(length))
            remaining -= length
        }
        return null
    }

    fun start(items: List<String>, current: Cursor?, savedFeatureMs: Long): Start {
        require(items.isNotEmpty())
        val existing = current?.let { items.indexOf(it.mediaId) } ?: -1
        if (existing >= 0) return Start(existing, current!!.positionMs.coerceAtLeast(0L))
        val feature = items.indexOf(FEATURE)
        // A resumed episode must seek into the feature, not into a short opening clip.
        if (feature >= 0 && savedFeatureMs > 0L) return Start(feature, savedFeatureMs)
        // If an optional intro was removed during a retry, continue with the feature.
        if (feature >= 0 && current != null) return Start(feature, 0L)
        return Start(0, 0L)
    }

    fun canAutoAdvance(
        isCurrentSession: Boolean, open: Boolean, enabled: Boolean,
        hasNext: Boolean, mediaId: String?, actuallyEnded: Boolean, failed: Boolean
    ): Boolean = isCurrentSession && open && enabled && hasNext &&
        mediaId == FEATURE && actuallyEnded && !failed

    const val NEXT_COUNTDOWN_SECONDS = 10

    enum class Opening { RECAP, INTRO }
    data class Skip(val opening: Opening, val endMs: Long?) // null means next playlist item

    /** Separate openings use their own timeline; embedded segments use feature-relative seconds.
     * Require a known positive duration; malformed or out-of-bounds windows are ignored. */
    fun skip(mediaId: String?, positionMs: Long, durationMs: Long, introStart: Int?, introEnd: Int?,
             recapStart: Int?, recapEnd: Int?): Skip? {
        if (mediaId == RECAP) return Skip(Opening.RECAP, null)
        if (mediaId == CREATOR) return Skip(Opening.INTRO, null)
        if (mediaId != FEATURE || positionMs < 0L || durationMs <= 0L) return null
        fun range(start: Int?, end: Int?, kind: Opening): Skip? {
            val from = (start ?: 0).toLong() * 1000L
            val endMs = (end ?: return null).toLong() * 1000L
            if (from < 0 || endMs <= from || endMs > durationMs) return null
            return if (positionMs >= from && positionMs < endMs) Skip(kind, endMs) else null
        }
        return range(recapStart, recapEnd, Opening.RECAP) ?: range(introStart, introEnd, Opening.INTRO)
    }

    /** Display-only hint, recomputed from the actual feature position, never a timer. */
    fun nextHintSeconds(mediaId: String?, durationMs: Long, positionMs: Long): Int? {
        if (mediaId != FEATURE || durationMs <= 0L || positionMs < 0L) return null
        val remaining = (durationMs - positionMs).coerceAtLeast(0L)
        if (remaining > NEXT_COUNTDOWN_SECONDS * 1000L) return null
        return ((remaining + 999L) / 1000L).toInt()
    }

    // Preserve even the last few seconds on interrupted playback.
    fun isFinished(positionMs: Long, durationMs: Long): Boolean =
        durationMs > 0L && positionMs >= durationMs

    const val MAX_AUTO_RETRIES = 2
    fun retryDelayMs(attempts: Int): Long? = when (attempts) {
        0 -> 2_000L
        1 -> 4_000L
        else -> null
    }
}
