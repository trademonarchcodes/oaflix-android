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
        assertEquals(15, ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 68_000L))
        assertEquals(15, ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 68_000L))
        assertNull(ViewerPlaybackPolicy.nextHintSeconds(feature, 83_000L, 10_000L))
        assertNull(ViewerPlaybackPolicy.nextHintSeconds(feature, -1L, 0L))
    }

    @Test fun savedFeaturePositionSkipsIntro() {
        assertEquals(ViewerPlaybackPolicy.Start(2, 42_000L), ViewerPlaybackPolicy.start(items, null, 42_000L))
        assertEquals(ViewerPlaybackPolicy.Start(0, 0L), ViewerPlaybackPolicy.start(items, null, 0L))
    }

    @Test fun playAndReplayBeginWithBrandEvenWhenOldProgressExists() {
        assertEquals(ViewerPlaybackPolicy.Start(0, 0L), ViewerPlaybackPolicy.startSession(items, null, 45_000L, false))
        assertEquals(ViewerPlaybackPolicy.Start(0, 0L), ViewerPlaybackPolicy.startSession(items, null, 5_000L, false))
        assertFalse(ViewerPlaybackPolicy.shouldResumeFromPlayButton(30_000L))
        assertTrue(ViewerPlaybackPolicy.shouldResumeFromPlayButton(30_001L))
    }

    @Test fun explicitResumeShowsBrandThenKeepsFeatureProgress() {
        assertEquals(ViewerPlaybackPolicy.Start(0, 0L, 45_000L), ViewerPlaybackPolicy.startSession(items, null, 45_000L, true))
        assertEquals(ViewerPlaybackPolicy.Start(0, 0L, 5_000L), ViewerPlaybackPolicy.startSession(items, null, 5_000L, true))
        assertEquals(ViewerPlaybackPolicy.Start(0, 45_000L), ViewerPlaybackPolicy.startSession(listOf(feature), null, 45_000L, true))
        assertEquals(ViewerPlaybackPolicy.Start(2, 20_000L), ViewerPlaybackPolicy.startSession(items, ViewerPlaybackPolicy.Cursor(feature, 20_000L), 0L, false))
        assertEquals(ViewerPlaybackPolicy.Start(0, 2_000L), ViewerPlaybackPolicy.startSession(items, ViewerPlaybackPolicy.Cursor(intro, 2_000L), 0L, false))
        assertEquals(ViewerPlaybackPolicy.Start(0, 0L), ViewerPlaybackPolicy.startSession(listOf(ViewerPlaybackPolicy.TRAILER), null, 30_000L, false))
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
