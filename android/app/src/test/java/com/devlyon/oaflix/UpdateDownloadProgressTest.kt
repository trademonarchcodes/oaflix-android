package com.devlyon.oaflix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateDownloadProgressTest {
    @Test fun followsActualDownloadedBytes() {
        assertEquals(0, UpdateDownloadProgress(0, 200_000_000).percent)
        assertEquals(12, UpdateDownloadProgress(25_000_000, 200_000_000).percent)
        assertEquals(50, UpdateDownloadProgress(100_000_000, 200_000_000).percent)
        assertEquals(29, UpdateDownloadProgress(29, 100).percent)
        assertEquals(99, UpdateDownloadProgress(Long.MAX_VALUE - 1, Long.MAX_VALUE).percent)
        assertEquals(0.5, UpdateDownloadProgress(100_000_000, 200_000_000).fraction!!, 0.0)
        assertEquals(99, UpdateDownloadProgress(199_999_999, 200_000_000).percent)
        assertEquals(100, UpdateDownloadProgress(200_000_000, 200_000_000).percent)
    }

    @Test fun unknownCountersDoNotInventPercentage() {
        assertNull(UpdateDownloadProgress(1000L, -1L).percent)
        assertNull(UpdateDownloadProgress(0L, 0L).fraction)
        assertNull(UpdateDownloadProgress(-1L, 1000L).percent)
    }

    @Test fun successfulDownloadIsCompleteEvenWithoutContentLength() {
        assertEquals(100, UpdateDownloadProgress(1500L, -1L, true).percent)
        assertEquals(1.0, UpdateDownloadProgress(1500L, -1L, true).fraction!!, 0.0)
    }

    @Test fun resumedAndRestartedCountersAreNotEstimated() {
        assertEquals(31, UpdateDownloadProgress(310L, 1000L).percent)
        assertEquals(31, UpdateDownloadProgress(310L, 1000L).percent)
        assertEquals(7, UpdateDownloadProgress(70L, 1000L).percent)
        assertEquals(100, UpdateDownloadProgress(Long.MAX_VALUE, 1L).percent)
    }
}
