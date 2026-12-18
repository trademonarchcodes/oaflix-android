package com.devlyon.oaflix

import java.util.Locale

internal object ViewerGenres {
    private fun clean(value: String) = value.trim().replace(Regex("\\s+"), " ")
    fun key(value: String) = clean(value).lowercase(Locale.ROOT)
    fun unique(values: List<String>): List<String> = values.map(::clean).filter { it.isNotBlank() }.distinctBy(::key)
    fun contains(values: List<String>, genre: String): Boolean = values.any { key(it) == key(genre) }
    fun filter(movies: List<Movie>, genre: String?): List<Movie> =
        if (genre == null) movies else movies.filter { contains(it.genres, genre) }
}
