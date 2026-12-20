package com.boox.day

/** Where the open-source project lives (About and Help link here). */
object ProjectInfo {
    const val REPO_URL = "https://github.com/andrewbarbour/doodlefolio"
    const val RELEASES_URL = "$REPO_URL/releases"

    /**
     * In-app updates (Dec 2026): About's Check for Updates and a daily check look at DoodleFolio's own
     * GitHub releases (update/AppUpdateChecker). A release needs the tag `v<versionName>`, the APK as
     * `DoodleFolio-<versionName>.apk`, the same signing key and a higher versionCode.
     */
    const val UPDATES_ENABLED = true

    const val ISSUES_URL = "$REPO_URL/issues"
    const val LICENSE_URL = "$REPO_URL/blob/main/LICENSE"

    /** The app DoodleFolio is based on */
    const val BOOXDAY_URL = "https://github.com/fortolano/booxday"
    const val NOTABLE_URL = "https://github.com/olup/notable"

    /** Buy Me a Coffee page (About, What's new, Settings menu, Help); the About QR code (drawable/support_qr) holds it too */
    const val SUPPORT_URL = "https://buymeacoffee.com/booxday"

    /** DoodleFolio's own Buy Me a Coffee page (About, under the BooxDay QR code) */
    const val DOODLEFOLIO_SUPPORT_URL = "https://buymeacoffee.com/productcoach"

    /** Return page for Connect OpenRouter (gh-pages branch); OpenRouter only returns to https pages */
    const val CONNECT_PAGE_URL = "https://andrewbarbour.github.io/doodlefolio/openrouter/"
}
