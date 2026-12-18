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
    @Test fun genrePageOnlyShowsMatchingTitlesAndAllRestoresCatalogue() {
        val drama = Movie("1", "Drama title", null, null, null, genres = listOf(" Drama ", "Family"))
        val comedy = Movie("2", "Comedy title", null, null, null, genres = listOf("Comedy"))
        val both = listOf(drama, comedy)
        assertEquals(listOf(drama), ViewerGenres.filter(both, "drama"))
        assertEquals(listOf(comedy), ViewerGenres.filter(both, "Comedy"))
        assertEquals(emptyList<Movie>(), ViewerGenres.filter(both, "Christian"))
        assertEquals(both, ViewerGenres.filter(both, null))
    }
}
