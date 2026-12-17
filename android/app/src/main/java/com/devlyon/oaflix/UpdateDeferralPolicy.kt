package com.devlyon.oaflix

/** Pure update-prompt policy so postponement rules can be regression-tested. */
object UpdateDeferralPolicy {
    fun requiresMandatoryUpdate(
        deferCount: Int,
        lastDeferredVersion: String?,
        availableVersion: String
    ): Boolean = deferCount >= 3 &&
        !lastDeferredVersion.isNullOrBlank() &&
        lastDeferredVersion != availableVersion
}
