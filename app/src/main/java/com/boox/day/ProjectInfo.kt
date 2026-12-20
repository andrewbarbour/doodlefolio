package com.boox.day

/** Where the open-source project lives (About and Help link here). */
object ProjectInfo {
    const val REPO_URL = "https://github.com/andrewbarbour/doodlefolio"
    const val RELEASES_URL = "$REPO_URL/releases"

    /**
     * In-app updates are off (Dec 2026): the only releases to check are BooxDay's, which are another app
     * signed with another key. Turn this on once DoodleFolio publishes releases, after pointing
     * update/AppUpdateChecker at them.
     */
    const val UPDATES_ENABLED = false

    const val ISSUES_URL = "$REPO_URL/issues"
    const val LICENSE_URL = "$REPO_URL/blob/main/LICENSE"

    /** The app DoodleFolio is based on */
    const val BOOXDAY_URL = "https://github.com/fortolano/booxday"
    const val NOTABLE_URL = "https://github.com/olup/notable"

    /** Buy Me a Coffee page (About, What's new, Settings menu, Help); the About QR code (drawable/support_qr) holds it too */
    const val SUPPORT_URL = "https://buymeacoffee.com/booxday"

    /** Return page for Connect OpenRouter (gh-pages branch); OpenRouter only returns to https pages */
    const val CONNECT_PAGE_URL = "https://andrewbarbour.github.io/doodlefolio/openrouter/"
}
