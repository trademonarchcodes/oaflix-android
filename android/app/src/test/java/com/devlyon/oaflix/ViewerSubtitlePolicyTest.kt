package com.devlyon.oaflix

import androidx.media3.common.MimeTypes
import org.junit.Assert.*
import org.junit.Test

class ViewerSubtitlePolicyTest {
    private val english = ViewerSubtitle("English", "english", "a.vtt")
    private val french = ViewerSubtitle("French", "fr-FR", "b.SRT")
    private val yoruba = ViewerSubtitle("Yoruba", "yo", "c.vtt")
    private val tracks = listOf(french, english, yoruba)

    @Test fun autoRecognizesLegacyLanguageNamesAndLocale() {
        assertEquals(english, ViewerSubtitlePolicy.choose(tracks, "auto", "en-NG", false))
        assertEquals(french, ViewerSubtitlePolicy.choose(tracks, "auto", "fr", false))
        assertEquals(yoruba, ViewerSubtitlePolicy.choose(tracks, "auto", "yo", false))
    }
    @Test fun autoFallsBackToEnglishThenAvailableSubtitle() {
        assertEquals(english, ViewerSubtitlePolicy.choose(tracks, "auto", "ha", false))
        assertEquals(french, ViewerSubtitlePolicy.choose(listOf(french), "auto", "ha", false))
    }
    @Test fun offTrailerAndExplicitChoicesAreRespected() {
        assertNull(ViewerSubtitlePolicy.choose(tracks, "off", "en", false))
        assertNull(ViewerSubtitlePolicy.choose(tracks, "auto", "en", true))
        assertNull(ViewerSubtitlePolicy.choose(emptyList(), "auto", "en", false))
        assertEquals(french, ViewerSubtitlePolicy.choose(tracks, "b.SRT", "en", false))
    }
    @Test fun dialoguePreservesAuthoredLineBreaksAndStacksSimultaneousSpeakers() {
        assertEquals("First line\nSecond line\n— Another speaker",
            ViewerSubtitlePolicy.centeredDialogue(listOf("First line\nSecond line", "— Another speaker")))
        assertEquals("Ẹ káàárọ̀", ViewerSubtitlePolicy.centeredDialogue(listOf("  Ẹ káàárọ̀  ")))
    }

    @Test fun emptyCaptionsClearAndControlsReserveExtraBottomSpace() {
        assertNull(ViewerSubtitlePolicy.centeredDialogue(emptyList()))
        assertNull(ViewerSubtitlePolicy.centeredDialogue(listOf(" ", "\n")))
        assertEquals(0.08f, ViewerSubtitlePolicy.bottomPaddingFraction(false), 0.001f)
        assertEquals(0.25f, ViewerSubtitlePolicy.bottomPaddingFraction(true), 0.001f)
    }

    @Test fun mimeUsesStoragePathRatherThanSignedUrlQuery() {
        assertEquals(MimeTypes.APPLICATION_SUBRIP, ViewerSubtitlePolicy.mimeType("path/English.SRT?token=x"))
        assertEquals(MimeTypes.TEXT_VTT, ViewerSubtitlePolicy.mimeType("path/subtitle.vtt"))
    }
}
