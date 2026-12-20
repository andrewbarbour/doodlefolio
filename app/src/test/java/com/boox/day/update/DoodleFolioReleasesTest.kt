package com.boox.day.update

import com.boox.day.ProjectInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Updates come from DoodleFolio's own releases, tagged `v1.1.8-30` with `DoodleFolio-1.1.8-30.apk` (Dec 2026). */
class DoodleFolioReleasesTest {
    /** GitHub's answer for the first DoodleFolio release (20 Dec 2026), cut to the fields the app reads. */
    private fun release(tag: String = "v1.1.8-30", assetName: String = "DoodleFolio-1.1.8-30.apk") = """
        {
          "tag_name": "$tag",
          "draft": false,
          "prerelease": false,
          "body": "**What it adds to BooxDay**\n- Live ink on regular Android screens\n- A Highlighter pen",
          "assets": [
            {
              "name": "$assetName",
              "size": 61427481,
              "digest": "sha256:cc02127092b7e6781dd9af7b4f6f3d013d8be88da8bf403670ed91a3b6a133cb",
              "browser_download_url": "https://github.com/andrewbarbour/doodlefolio/releases/download/$tag/$assetName"
            }
          ]
        }
    """.trimIndent()

    @Test
    fun updatesAreOn() = assertTrue(ProjectInfo.UPDATES_ENABLED)

    @Test
    fun readsDoodleFolioRelease() {
        val info = AppUpdateChecker.parseRelease(release())
        assertNotNull(info)
        assertEquals("1.1.8-30", info!!.version)
        assertEquals("https://github.com/andrewbarbour/doodlefolio/releases/download/v1.1.8-30/DoodleFolio-1.1.8-30.apk", info.apkUrl)
        assertEquals(61427481L, info.sizeBytes)
        assertEquals(listOf("Live ink on regular Android screens", "A Highlighter pen"), info.notes)
    }

    @Test
    fun ignoresBooxDayNamedApks() {
        assertNull(AppUpdateChecker.parseRelease(release(assetName = "booxday-1.1.8-30.apk")))
        assertNull(AppUpdateChecker.parseRelease(release(assetName = "DoodleFolio-1.1.8-29.apk")))
    }

    @Test
    fun buildNumberCountsAsAVersionPart() {
        assertEquals(listOf(1, 1, 8, 31), AppUpdateChecker.parseVersion("v1.1.8-31"))
        assertEquals(listOf(1, 1, 8, 31), AppUpdateChecker.parseVersion("1.1.8-31-next-20.12.2026-10:00"))
        assertTrue(AppUpdateChecker.isNewer("1.1.8-32", "1.1.8-31"))
        assertTrue(AppUpdateChecker.isNewer("1.1.8-31", "1.1.8"))
        assertTrue(AppUpdateChecker.isNewer("1.1.9", "1.1.8-31"))
        assertFalse(AppUpdateChecker.isNewer("1.1.8-30", "1.1.8-31"))
        assertFalse(AppUpdateChecker.isNewer("1.1.8-31", "1.1.8-31"))
    }
}
