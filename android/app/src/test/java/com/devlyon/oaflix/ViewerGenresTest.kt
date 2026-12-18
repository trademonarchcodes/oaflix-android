package com.devlyon.oaflix

import org.junit.Assert.*
import org.junit.Test

class ViewerGenresTest {
    @Test fun arbitraryGenresGroupAndMatchInAnyCase() {
        assertEquals(listOf("Faith-based", "Science Fiction"), ViewerGenres.unique(listOf(" Faith-based ", "FAITH-BASED", "Science  Fiction", "")))
        assertTrue(ViewerGenres.contains(listOf("Faith-based", "Science Fiction"), "faith-based"))
        assertTrue(ViewerGenres.contains(listOf("SCIENCE  FICTION"), "Science Fiction"))
        assertFalse(ViewerGenres.contains(listOf("Drama"), "Action"))
    }
}
