package com.devlyon.oaflix

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@OptIn(UnstableApi::class)
object ShortVideoWatermarker {
    suspend fun export(context: Context, source: Uri): File =
        suspendCancellableCoroutine { continuation ->
            val output = File(context.cacheDir, "oaflix-short-${System.currentTimeMillis()}.mp4")
            val logo = BitmapFactory.decodeResource(context.resources, R.drawable.oaflix_logo)
            if (logo == null) {
                continuation.resumeWithException(IllegalStateException("OAFLIX logo could not be loaded."))
                return@suspendCancellableCoroutine
            }
            val placement = StaticOverlaySettings.Builder()
                .setAlphaScale(0.88f)
                .setScale(0.20f, 0.20f)
                .setBackgroundFrameAnchor(0.88f, -0.88f)
                .setOverlayFrameAnchor(1f, -1f)
                .build()
            val logoOverlay = BitmapOverlay.createStaticBitmapOverlay(logo, placement)
            val effects = Effects(emptyList(), listOf(OverlayEffect(listOf(logoOverlay))))
            val edited = EditedMediaItem.Builder(MediaItem.fromUri(source))
                .setEffects(effects)
                .build()
            val transformer = Transformer.Builder(context)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (continuation.isActive) continuation.resume(output)
                        logo.recycle()
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        output.delete()
                        if (continuation.isActive) continuation.resumeWithException(exportException)
                        logo.recycle()
                    }
                })
                .build()
            continuation.invokeOnCancellation {
                transformer.cancel()
                output.delete()
                if (!logo.isRecycled) logo.recycle()
            }
            try {
                transformer.start(edited, output.absolutePath)
            } catch (error: Exception) {
                output.delete()
                if (continuation.isActive) continuation.resumeWithException(error)
                if (!logo.isRecycled) logo.recycle()
            }
        }
}
