package com.devlyon.oaflix

import org.junit.Assert.*
import org.junit.Test

class ViewerPlaybackPolicyTest {
    private val feature = ViewerPlaybackPolicy.FEATURE
    private val intro = "oaflix-brand-intro"
    private val creator = "oaflix-creator-intro"
    private val items = listOf(intro, creator, feature)

    @Test fun shortIntroNeverStartsCountdownOrAdvancesEpisode() {
        assertNull(ViewerPlaybackPolicy.nextHintSeconds(intro, 8_000L, 7_999L))
        assertNull(ViewerPlaybackPolicy.nextHintSeconds(creator, 5_000L, 5_000L))
        assertFalse(ViewerPlaybackPolicy.canAutoAdvance(true, true, true, true, intro, true, false))
        assertFalse(ViewerPlaybackPolicy.canAutoAdvance(true, true, true, true, ViewerPlaybackPolicy.TRAILER, true, false))
    }

    @Test fun bufferingFailureOrStaleCallbackCannotAdvance() {
        assertFalse(ViewerPlaybackPolicy.canAutoAdvance(true, true, true, true, feature, false, false))
        assertFalse(ViewerPlaybackPolicy.canAutoAdvance(true, true, true, true, feature, true, true))
        assertFalse(ViewerPlaybackPolicy.canAutoAdvance(false, true, true, true, feature, true, false))
        assertFalse(ViewerPlaybackPolicy.canAutoAdvance(true, false, true, true, feature, true, false))
        assertFalse(ViewerPlaybackPolicy.canAutoAdvance(true, true, false, true, feature, true, false))
        assertFalse(ViewerPlaybackPolicy.canAutoAdvance(true, true, true, false, feature, true, false))
        assertTrue(ViewerPlaybackPolicy.canAutoAdvance(true, true, true, true, feature, true, false))
    }

    @Test fun countdownTracksFeaturePositionAndDisappearsAfterRewind() {
        assertNull(ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 68_000L))
        assertNull(ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 72_999L))
        assertEquals(10, ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 73_000L))
        assertEquals(10, ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 73_001L))
        assertEquals(6, ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 77_001L))
        assertEquals(5, ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 78_000L))
        assertEquals(5, ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 78_001L))
        assertEquals(4, ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 79_000L))
        assertEquals(3, ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 80_000L))
        assertEquals(2, ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 81_000L))
        assertEquals(1, ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 82_000L))
        assertEquals(1, ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 82_999L))
        assertEquals(0, ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 83_000L))
        assertNull(ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 72_999L))
        assertNull(ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 10_000L))
        assertNull(ViewerPlaybackPolicy.nextHintSeconds(feature, -1L, 0L))
    }

    @Test fun openingSkipUsesCorrectMediaItemAndEmbeddedRange() {
        fun skip(id: String, at: Long) = ViewerPlaybackPolicy.skip(id, at, 90_000L, 15, 30, 0, 15)
        assertNull(skip(intro, 5_000L))
        assertNull(skip(ViewerPlaybackPolicy.TRAILER, 5_000L))
        assertEquals(ViewerPlaybackPolicy.Skip(ViewerPlaybackPolicy.Opening.RECAP, null), skip(ViewerPlaybackPolicy.RECAP, 2_000L))
        assertEquals(ViewerPlaybackPolicy.Skip(ViewerPlaybackPolicy.Opening.INTRO, null), skip(creator, 2_000L))
        assertEquals(ViewerPlaybackPolicy.Skip(ViewerPlaybackPolicy.Opening.RECAP, 15_000L), skip(feature, 0L))
        assertEquals(ViewerPlaybackPolicy.Skip(ViewerPlaybackPolicy.Opening.INTRO, 30_000L), skip(feature, 15_000L))
        assertNull(skip(feature, 30_000L))
        assertNull(ViewerPlaybackPolicy.skip(feature, 0L, 1000L, 0, 20, null, null))
        assertNull(ViewerPlaybackPolicy.skip(feature, 0L, 90_000L, 10, 5, null, null))
        assertTrue(ViewerPlaybackPolicy.isResumeItem(ViewerPlaybackPolicy.RECAP))
        assertNull(ViewerPlaybackPolicy.nextHintSeconds(ViewerPlaybackPolicy.RECAP, 5000L, 4999L))
    }

    @Test fun savedFeaturePositionSkipsIntro() {
        assertEquals(ViewerPlaybackPolicy.Start(2, 42_000L), ViewerPlaybackPolicy.start(items, null, 42_000L))
        assertEquals(ViewerPlaybackPolicy.Start(0, 0L), ViewerPlaybackPolicy.start(items, null, 0L))
    }

    @Test fun playAndReplayBeginWithBrandEvenWhenOldProgressExists() {
        assertEquals(ViewerPlaybackPolicy.Start(0, 0L), ViewerPlaybackPolicy.startSession(items, null, 45_000L, false))
        assertEquals(ViewerPlaybackPolicy.Start(0, 0L), ViewerPlaybackPolicy.startSession(items, null, 5_000L, false))
        assertFalse(ViewerPlaybackPolicy.shouldResumeFromPlayButton(0L))
        assertTrue(ViewerPlaybackPolicy.shouldResumeFromPlayButton(1L))
    }

    @Test fun explicitResumeReturnsToPreciseItemAndNeverReplaysWatchedOpenings() {
        assertEquals(ViewerPlaybackPolicy.Start(2, 45_123L), ViewerPlaybackPolicy.startSession(items, null, 45_123L, true))
        assertEquals(ViewerPlaybackPolicy.Start(2, 5_001L), ViewerPlaybackPolicy.startSession(items, null, 5_001L, true))
        assertEquals(ViewerPlaybackPolicy.Start(0, 2_345L), ViewerPlaybackPolicy.startSession(items, null, 2_345L, true, ViewerPlaybackPolicy.Cursor(intro, 2_345L)))
        assertEquals(ViewerPlaybackPolicy.Start(1, 3_456L), ViewerPlaybackPolicy.startSession(items, null, 3_456L, true, ViewerPlaybackPolicy.Cursor(creator, 3_456L)))
        assertEquals(ViewerPlaybackPolicy.Start(2, 0L), ViewerPlaybackPolicy.startSession(items, null, 1L, true, ViewerPlaybackPolicy.Cursor(feature, 0L)))
        assertEquals(ViewerPlaybackPolicy.Start(1, 0L), ViewerPlaybackPolicy.startSession(items.filterNot { it == creator }, null, 3_456L, true, ViewerPlaybackPolicy.Cursor(creator, 3_456L)))
        assertEquals(ViewerPlaybackPolicy.Start(0, 45_000L), ViewerPlaybackPolicy.startSession(listOf(feature), null, 45_000L, true))
        assertEquals(ViewerPlaybackPolicy.Start(2, 20_000L), ViewerPlaybackPolicy.startSession(items, ViewerPlaybackPolicy.Cursor(feature, 20_000L), 0L, false))
        assertEquals(ViewerPlaybackPolicy.Start(0, 2_000L), ViewerPlaybackPolicy.startSession(items, ViewerPlaybackPolicy.Cursor(intro, 2_000L), 0L, false))
        assertEquals(ViewerPlaybackPolicy.Start(0, 0L), ViewerPlaybackPolicy.startSession(listOf(ViewerPlaybackPolicy.TRAILER), null, 30_000L, false))
    }

    private val segments = listOf(
        ViewerPlaybackPolicy.Segment(intro, 8_000L),
        ViewerPlaybackPolicy.Segment(creator, 5_000L),
        ViewerPlaybackPolicy.Segment(feature, 83_000L)
    )

    @Test fun combinedTimelineDoesNotResetBetweenTheThreeVideos() {
        fun progress(item: String, ms: Long) = ViewerPlaybackPolicy.progress(segments, ViewerPlaybackPolicy.Cursor(item, ms))
        assertEquals(ViewerPlaybackPolicy.Progress(4_000L, 96_000L), progress(intro, 4_000L))
        assertEquals(progress(intro, 8_000L), progress(creator, 0L))
        assertEquals(progress(creator, 5_000L), progress(feature, 0L))
        assertEquals(ViewerPlaybackPolicy.Progress(55_123L, 96_000L), progress(feature, 42_123L))
        assertEquals(ViewerPlaybackPolicy.Progress(96_000L, 96_000L), progress(feature, 83_000L))
    }

    @Test fun combinedSeekFindsExactClipAtEveryBoundary() {
        assertEquals(ViewerPlaybackPolicy.Start(0, 2_345L), ViewerPlaybackPolicy.target(segments, 2_345L))
        assertEquals(ViewerPlaybackPolicy.Start(1, 0L), ViewerPlaybackPolicy.target(segments, 8_000L))
        assertEquals(ViewerPlaybackPolicy.Start(1, 4_999L), ViewerPlaybackPolicy.target(segments, 12_999L))
        assertEquals(ViewerPlaybackPolicy.Start(2, 0L), ViewerPlaybackPolicy.target(segments, 13_000L))
        assertEquals(ViewerPlaybackPolicy.Start(2, 42_123L), ViewerPlaybackPolicy.target(segments, 55_123L))
        assertEquals(ViewerPlaybackPolicy.Start(2, 83_000L), ViewerPlaybackPolicy.target(segments, Long.MAX_VALUE))
        assertEquals(ViewerPlaybackPolicy.Start(0, 0L), ViewerPlaybackPolicy.target(segments, -500L))
        for (ms in listOf(0L, 7999L, 8000L, 12999L, 13000L, 55123L, 96000L)) {
            val target = ViewerPlaybackPolicy.target(segments, ms)!!
            assertEquals(ms, ViewerPlaybackPolicy.progress(segments, ViewerPlaybackPolicy.Cursor(segments[target.index].mediaId, target.positionMs)).positionMs!!)
        }
    }

    @Test fun unknownDurationDoesNotInventASeekOrResetToTheCurrentClip() {
        val unknownCreator = listOf(segments[0], ViewerPlaybackPolicy.Segment(creator, null), segments[2])
        assertEquals(ViewerPlaybackPolicy.Progress(4_000L, null), ViewerPlaybackPolicy.progress(unknownCreator, ViewerPlaybackPolicy.Cursor(intro, 4_000L)))
        assertEquals(ViewerPlaybackPolicy.Progress(null, null), ViewerPlaybackPolicy.progress(unknownCreator, ViewerPlaybackPolicy.Cursor(feature, 5_000L)))
        assertNull(ViewerPlaybackPolicy.target(unknownCreator, 14_000L))
        assertEquals(ViewerPlaybackPolicy.Progress(18_000L, 96_000L), ViewerPlaybackPolicy.progress(segments, ViewerPlaybackPolicy.Cursor(feature, 5_000L)))
    }

    @Test fun exactZeroBookmarkIsNotMistakenForCompletedPlayback() {
        val cursor = ViewerPlaybackPolicy.Cursor(feature, 0L)
        assertEquals(1L, ViewerPlaybackPolicy.Bookmark(cursor, 83_000L, 123L, false).historyMarker)
        assertEquals(0L, ViewerPlaybackPolicy.Bookmark(cursor, 83_000L, 123L, true).historyMarker)
    }

    @Test fun retryAndStreamChangePreserveCurrentItemAndPosition() {
        assertEquals(ViewerPlaybackPolicy.Start(2, 55_000L), ViewerPlaybackPolicy.start(items, ViewerPlaybackPolicy.Cursor(feature, 55_000L), 17_000L))
        assertEquals(ViewerPlaybackPolicy.Start(1, 3_000L), ViewerPlaybackPolicy.start(items, ViewerPlaybackPolicy.Cursor(creator, 3_000L), 0L))
        assertEquals(ViewerPlaybackPolicy.Start(0, 55_000L), ViewerPlaybackPolicy.start(listOf(feature), ViewerPlaybackPolicy.Cursor(feature, 55_000L), 17_000L))
        assertEquals(ViewerPlaybackPolicy.Start(0, 0L), ViewerPlaybackPolicy.start(listOf(feature), ViewerPlaybackPolicy.Cursor(intro, 3_000L), 0L))
    }

    @Test fun interruptionNearEndDoesNotDiscardProgress() {
        assertFalse(ViewerPlaybackPolicy.isFinished(59_000L, 83_000L))
        assertFalse(ViewerPlaybackPolicy.isFinished(82_999L, 83_000L))
        assertFalse(ViewerPlaybackPolicy.isFinished(0L, 8_000L))
        assertTrue(ViewerPlaybackPolicy.isFinished(83_000L, 83_000L))
    }

    @Test fun retriesAreBounded() {
        assertEquals(2_000L, ViewerPlaybackPolicy.retryDelayMs(0))
        assertEquals(4_000L, ViewerPlaybackPolicy.retryDelayMs(1))
        assertNull(ViewerPlaybackPolicy.retryDelayMs(2))
    }
}
