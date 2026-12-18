package com.devlyon.oaflix

/** A published series is a catalogue parent; only its episodes have a main video. */
internal object MovieDetailPolicy {
    fun canPlayFeature(movie: Movie, hasOfflineVideo: Boolean = false): Boolean =
        movie.isAvailable && movie.contentType != "series" &&
            (hasOfflineVideo || !movie.videoPath.isNullOrBlank() || !movie.video.isNullOrBlank() ||
                movie.playbackSources.any { it.path.isNotBlank() })

    fun canPlayTrailer(movie: Movie): Boolean =
        movie.isTrailerAvailable && (!movie.trailerPath.isNullOrBlank() || !movie.trailer.isNullOrBlank())

    fun canPrepare(movie: Movie, playingTrailer: Boolean, hasOfflineVideo: Boolean = false): Boolean =
        if (playingTrailer) canPlayTrailer(movie) else canPlayFeature(movie, hasOfflineVideo)

    /** Landscape banner without title first; a titled poster is the safe fallback. */
    fun artwork(movie: Movie): String? =
        movie.backdrop?.takeIf { it.isNotBlank() && it != "null" }
            ?: movie.poster?.takeIf { it.isNotBlank() && it != "null" }
}
