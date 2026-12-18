package com.devlyon.oaflix

import org.junit.Assert.*
import org.junit.Test

class MovieDetailPolicyTest {
    private val base = Movie("title-id", "The series", null, "titled-poster", null)

    @Test fun seriesParentNeverAttemptsMainPlaybackOrDownload() {
        val parent = base.copy(contentType = "series")
        assertFalse(MovieDetailPolicy.canPlayFeature(parent))
        assertFalse(MovieDetailPolicy.canPrepare(parent, false))
        assertFalse(MovieDetailPolicy.canPrepare(parent.copy(videoPath = "unexpected.mp4"), false, true))
        assertTrue(MovieDetailPolicy.canPrepare(parent.copy(trailerPath = "trailer.mp4"), true))
    }

    @Test fun upcomingTitlesDoNotPrepareEvenWhenMediaPathExists() {
        val upcoming = base.copy(isAvailable = false, isTrailerAvailable = false, videoPath = "movie.mp4", trailerPath = "trailer.mp4")
        assertFalse(MovieDetailPolicy.canPrepare(upcoming, false))
        assertFalse(MovieDetailPolicy.canPrepare(upcoming, true))
        val approvedTrailer = upcoming.copy(isTrailerAvailable = true)
        assertTrue(MovieDetailPolicy.canPrepare(approvedTrailer, true))
        assertFalse(MovieDetailPolicy.canPrepare(approvedTrailer, false))
    }

    @Test fun releasedEpisodesAndFilmsPrepareOnlyWhenMediaExists() {
        val episode = base.copy(contentType = "episode")
        assertFalse(MovieDetailPolicy.canPrepare(episode, false))
        assertTrue(MovieDetailPolicy.canPrepare(episode.copy(videoPath = "episode.mp4"), false))
        assertTrue(MovieDetailPolicy.canPrepare(episode.copy(playbackSources = listOf(PlaybackRendition("720p", 720, "rendition.mp4"))), false))
        assertTrue(MovieDetailPolicy.canPrepare(episode, false, true))
        assertTrue(MovieDetailPolicy.canPrepare(base.copy(video = "https://example.invalid/movie.mp4"), false))
    }

    @Test fun episodesPreferCleanLandscapeArtworkAndFallBackToTitledPoster() {
        assertEquals("clean-banner", MovieDetailPolicy.artwork(base.copy(backdrop = "clean-banner")))
        assertEquals("titled-poster", MovieDetailPolicy.artwork(base.copy(backdrop = "")))
        assertNull(MovieDetailPolicy.artwork(base.copy(poster = null, backdrop = null)))
    }
}
