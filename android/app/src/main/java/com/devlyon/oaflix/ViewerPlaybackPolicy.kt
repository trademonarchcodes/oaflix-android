package com.devlyon.oaflix

/** The intro playlist and the feature use different clocks. */
internal object ViewerPlaybackPolicy {
    const val FEATURE = "oaflix-feature"
    const val BRAND = "oaflix-brand-intro"
    const val TRAILER = "oaflix-trailer"

    data class Cursor(val mediaId: String, val positionMs: Long)
    data class Start(val index: Int, val positionMs: Long, val resumeFeatureAfterIntroMs: Long = 0L)

    fun shouldResumeFromPlayButton(savedFeatureMs: Long): Boolean = savedFeatureMs > 30_000L

    /** The official opening leads every new viewing session, even Resume. Restore
     * saved progress when the playlist naturally reaches the feature. A live cursor
     * always wins for retry, rendition, captions or audio changes. */
    fun startSession(items: List<String>, current: Cursor?, savedFeatureMs: Long, resumeRequested: Boolean): Start {
        val saved = if (resumeRequested) savedFeatureMs.coerceAtLeast(0L) else 0L
        val brandIndex = items.indexOf(BRAND)
        val featureIndex = items.indexOf(FEATURE)
        if (current == null && brandIndex >= 0 && featureIndex > brandIndex)
            return Start(brandIndex, 0L, saved)
        return start(items, current, saved)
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

    /** Display-only hint, recomputed from the actual feature position, never a timer. */
    fun nextHintSeconds(mediaId: String?, durationMs: Long, positionMs: Long): Int? {
        if (mediaId != FEATURE || durationMs <= 0L || positionMs < 0L) return null
        val remaining = (durationMs - positionMs).coerceAtLeast(0L)
        if (remaining > 20_000L) return null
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
