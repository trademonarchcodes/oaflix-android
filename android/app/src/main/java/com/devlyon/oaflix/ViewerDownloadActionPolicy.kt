package com.devlyon.oaflix

internal enum class DownloadDisplayPhase { AVAILABLE, STARTING, QUEUED, DOWNLOADING, WAITING, READY }

internal data class DownloadDisplayState(
    val phase: DownloadDisplayPhase,
    val label: String,
    val description: String,
    val percent: Int? = null
) {
    val canStart: Boolean get() = phase == DownloadDisplayPhase.AVAILABLE
}

internal object ViewerDownloadActionPolicy {
    fun display(status: String?, progress: Int, progressKnown: Boolean, starting: Boolean): DownloadDisplayState {
        val percent = progress.coerceIn(0, 100).takeIf { progressKnown }
        if (status == "Ready") return DownloadDisplayState(DownloadDisplayPhase.READY, "Downloaded", "Available offline", 100)
        if (starting && status == null) return DownloadDisplayState(DownloadDisplayPhase.STARTING, "Preparing download", "Getting your video ready")
        return when {
            status == null || status == "Failed" -> DownloadDisplayState(DownloadDisplayPhase.AVAILABLE, "Download", "Watch offline")
            status == "Downloading" -> DownloadDisplayState(DownloadDisplayPhase.DOWNLOADING, "Downloading", "Saving for offline viewing", percent)
            status.startsWith("Waiting") || status == "Paused" ->
                DownloadDisplayState(DownloadDisplayPhase.WAITING, status, "Download will resume automatically", percent)
            else -> DownloadDisplayState(DownloadDisplayPhase.QUEUED, "Queued", "Waiting to start", percent)
        }
    }
}
