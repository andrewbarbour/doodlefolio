package com.boox.day.update

import com.boox.day.ProjectInfo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeFalse
import org.junit.Test

/** DoodleFolio has no releases yet: BooxDay's are never asked for, so never offered (Dec 2026). */
class UpdatesOffTest {
    @Test
    fun nothingIsCheckedWhileUpdatesAreOff() = runBlocking {
        assumeFalse(ProjectInfo.UPDATES_ENABLED)
        assertEquals(AppUpdateChecker.Result.Failed("Updates are off"), AppUpdateChecker.check("0.0.1"))
        assertNull(AppUpdateChecker.releaseNotesFor("1.1.8"))
    }
}
