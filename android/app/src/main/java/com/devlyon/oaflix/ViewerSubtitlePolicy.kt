package com.devlyon.oaflix

import androidx.media3.common.MimeTypes
import java.util.Locale

internal object ViewerSubtitlePolicy {
    // Text-only delivery captions share one centered block, preserving authored
    // line breaks and simultaneous speakers without drawing them on top of each other.
    fun centeredDialogue(cues: List<CharSequence>): String? = cues
        .map { it.toString().trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")
        .takeIf { it.isNotEmpty() }

    fun bottomPaddingFraction(controlsVisible: Boolean): Float =
        if (controlsVisible) 0.25f else 0.08f

    fun languageCode(language: String): String {
        val base = language.trim().lowercase(Locale.ROOT).replace('_', '-').substringBefore('-')
        return when (base) {
            "english", "eng" -> "en"
            "french", "fra", "fre" -> "fr"
            "yoruba", "yor", "yorùbá" -> "yo"
            "spanish", "spa" -> "es"
            else -> base.ifBlank { "und" }
        }
    }

    fun choose(tracks: List<ViewerSubtitle>, selection: String, locale: String, trailer: Boolean): ViewerSubtitle? {
        if (trailer || selection == "off") return null
        val available = tracks.filter { it.path.isNotBlank() }
        if (selection != "auto") return available.firstOrNull { it.path == selection }
        val preferred = languageCode(locale)
        return available.firstOrNull { languageCode(it.language) == preferred }
            ?: available.firstOrNull { languageCode(it.language) == "en" }
            ?: available.firstOrNull()
    }

    fun mimeType(path: String): String =
        if (path.substringBefore('?').substringBefore('#').endsWith(".srt", ignoreCase = true)) MimeTypes.APPLICATION_SUBRIP
        else MimeTypes.TEXT_VTT
}
