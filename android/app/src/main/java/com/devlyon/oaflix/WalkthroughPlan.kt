package com.devlyon.oaflix

internal val viewerWalkthroughSteps = listOf(
    WalkthroughProgress.Step("viewer.home-navigation", "section-opened"),
    WalkthroughProgress.Step("viewer.featured", "featured-opened"),
    WalkthroughProgress.Step("viewer.discover", "search-returned"),
    WalkthroughProgress.Step("viewer.details", "details-loaded"),
    WalkthroughProgress.Step("viewer.playback", "playing", "paused", "seek-completed"),
    WalkthroughProgress.Step("viewer.continue-watching", "resume-playing"),
    WalkthroughProgress.Step("viewer.downloads-reminders", "downloads-opened", "reminder-saved")
)
