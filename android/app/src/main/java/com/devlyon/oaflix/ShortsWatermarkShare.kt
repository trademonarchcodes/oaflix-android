package com.devlyon.oaflix

import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.DrawableOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.OverlaySettings
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

internal object ShortsWatermarkShare {
    @OptIn(UnstableApi::class)
    suspend fun export(context: Context, source: Uri): File = suspendCancellableCoroutine { continuation ->
        val drawable = ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground)
        if (drawable == null || drawable.intrinsicWidth <= 0 || drawable.intrinsicHeight <= 0) {
            continuation.resumeWithException(IOException("MANIFEST watermark could not be loaded."))
            return@suspendCancellableCoroutine
        }
        drawable.setBounds(0, 0, drawable.intrinsicWidth, drawable.intrinsicHeight)
        val settings = OverlaySettings.Builder()
            .setScale(0.14f, 0.14f)
            .setOverlayFrameAnchor(1f, -1f)
            .setBackgroundFrameAnchor(0.88f, -0.88f)
            .setAlphaScale(0.92f)
            .build()
        val watermark = DrawableOverlay.createStaticDrawableOverlay(drawable, settings)
        val effects = Effects(emptyList(), listOf(OverlayEffect(listOf(watermark))))
        val edited = EditedMediaItem.Builder(MediaItem.fromUri(source)).setEffects(effects).build()
        val directory = File(context.cacheDir, "shared-shorts")
        if (!directory.exists() && !directory.mkdirs()) {
            continuation.resumeWithException(IOException("Could not prepare the share folder."))
            return@suspendCancellableCoroutine
        }
        val output = File(directory, "oaflix-short-${System.currentTimeMillis()}.mp4")
        val transformer = Transformer.Builder(context).addListener(object : Transformer.Listener {
            override fun onCompleted(composition: androidx.media3.transformer.Composition, result: ExportResult) {
                if (continuation.isActive) {
                    if (output.exists() && output.length() > 0L) continuation.resume(output)
                    else continuation.resumeWithException(IOException("Watermarked video export returned an empty file."))
                }
            }

            override fun onError(composition: androidx.media3.transformer.Composition, result: ExportResult, exception: ExportException) {
                output.delete()
                if (continuation.isActive) continuation.resumeWithException(IOException("Could not prepare the watermarked video: ${exception.message ?: "export failed"}", exception))
            }
        }).build()
        continuation.invokeOnCancellation {
            transformer.cancel()
            output.delete()
        }
        try {
            transformer.start(edited, output.absolutePath)
        } catch (error: Exception) {
            output.delete()
            if (continuation.isActive) continuation.resumeWithException(error)
        }
    }
}
