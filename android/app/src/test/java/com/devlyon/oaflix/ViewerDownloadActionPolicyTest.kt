package com.devlyon.oaflix

import org.junit.Assert.*
import org.junit.Test

class ViewerDownloadActionPolicyTest {
    @Test fun onlyAvailableActionCanEnqueue() {
        assertTrue(ViewerDownloadActionPolicy.display(null, 0, false, false).canStart)
        assertTrue(ViewerDownloadActionPolicy.display("Failed", 0, false, false).canStart)
        assertFalse(ViewerDownloadActionPolicy.display(null, 0, false, true).canStart)
        assertFalse(ViewerDownloadActionPolicy.display("Queued", 0, false, false).canStart)
        assertFalse(ViewerDownloadActionPolicy.display("Waiting for Wi-Fi", 0, false, false).canStart)
        assertFalse(ViewerDownloadActionPolicy.display("Downloading", 40, true, false).canStart)
    }
    @Test fun percentageUsesRealDownloadState() {
        assertEquals(40, ViewerDownloadActionPolicy.display("Downloading", 40, true, false).percent)
        assertNull(ViewerDownloadActionPolicy.display("Downloading", 0, false, false).percent)
        assertEquals(0, ViewerDownloadActionPolicy.display("Downloading", 0, true, false).percent)
    }
    @Test fun readyIsDistinctAndDoesNotDownloadAgain() {
        val ready = ViewerDownloadActionPolicy.display("Ready", 100, true, false)
        assertEquals(DownloadDisplayPhase.READY, ready.phase)
        assertEquals("Downloaded", ready.label)
        assertFalse(ready.canStart)
    }
}
