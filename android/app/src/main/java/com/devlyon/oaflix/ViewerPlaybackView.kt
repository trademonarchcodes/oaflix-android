package com.devlyon.oaflix

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.Layout
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.media3.common.Player
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView

/**
 * Keep Media3 responsible for video, timing and track selection, but render
 * dialogue in OAFLIX's own consistent caption style inside the video frame.
 */
internal class ViewerPlaybackView(context: Context) : PlayerView(context) {
    private val dialogueView = SubtitleView(context).apply {
        setStyle(CaptionStyleCompat(
            Color.WHITE, Color.TRANSPARENT, Color.TRANSPARENT,
            CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW, Color.BLACK,
            Typeface.create("sans-serif", Typeface.NORMAL)
        ))
        setApplyEmbeddedStyles(false)
        setApplyEmbeddedFontSizes(false)
        setFractionalTextSize(0.053f)
        setBottomPaddingFraction(ViewerSubtitlePolicy.bottomPaddingFraction(false))
    }
    private var boundPlayer: Player? = null
    private val captionListener = object : Player.Listener {
        override fun onCues(cueGroup: CueGroup) {
            renderCues(cueGroup.cues)
        }
    }

    init {
        // Secure the video surface before it attaches or receives a video frame.
        // The Activity also protects the whole player window and all overlays.
        (videoSurfaceView as? SurfaceView)?.setSecure(true)
        val stock = subtitleView
        val parent = stock?.parent as? ViewGroup
        if (stock != null && parent != null) {
            // Use exactly the same content-frame bounds as Media3's native cues,
            // but hide its independently styled output to avoid duplicate captions.
            stock.visibility = View.GONE
            parent.addView(dialogueView, parent.indexOfChild(stock) + 1, stock.layoutParams)
        } else {
            addView(dialogueView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }

    fun bindViewerPlayer(next: Player?) {
        if (boundPlayer === next && player === next) return
        boundPlayer?.removeListener(captionListener)
        dialogueView.setCues(emptyList())
        player = next
        boundPlayer = next
        next?.addListener(captionListener)
        renderCues(next?.currentCues?.cues.orEmpty())
    }

    fun updateSubtitleLayout(controlsVisible: Boolean) {
        dialogueView.setBottomPaddingFraction(ViewerSubtitlePolicy.bottomPaddingFraction(controlsVisible))
    }

    private fun renderCues(cues: List<Cue>) {
        // Respect bitmap captions as supplied. Dialogue from SRT/VTT and other
        // text tracks is centered, bottom-aligned and wrapped in a safe-width box.
        val text = ViewerSubtitlePolicy.centeredDialogue(cues.mapNotNull { it.text })
        val visible = cues.filter { it.bitmap != null }.toMutableList()
        if (text != null) {
            visible += Cue.Builder()
                .setText(text)
                .setTextAlignment(Layout.Alignment.ALIGN_CENTER)
                .setPosition(0.5f)
                .setPositionAnchor(Cue.ANCHOR_TYPE_MIDDLE)
                .setSize(0.88f)
                .build()
        }
        dialogueView.setCues(visible)
    }
}
