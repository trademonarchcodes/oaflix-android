package com.devlyon.oaflix

/** A snapshot of Android DownloadManager's actual byte counters, not a timer. */
data class UpdateDownloadProgress(val downloadedBytes: Long, val totalBytes: Long, val completed: Boolean = false) {
    val fraction: Double?
        get() = when {
            completed -> 1.0
            downloadedBytes < 0L || totalBytes <= 0L -> null
            else -> (downloadedBytes.toDouble() / totalBytes.toDouble()).coerceIn(0.0, 1.0)
        }

    val percent: Int?
        get() = when {
            completed -> 100
            downloadedBytes < 0L || totalBytes <= 0L -> null
            downloadedBytes >= totalBytes -> 100
            // Integer math avoids both floating-point rounding and Long overflow.
            else -> java.math.BigInteger.valueOf(downloadedBytes)
                .multiply(java.math.BigInteger.valueOf(100L))
                .divide(java.math.BigInteger.valueOf(totalBytes)).toInt()
        }
}
