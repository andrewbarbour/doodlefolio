package com.boox.day.io

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

/** "Save Doodle" (Dec 2026): names and messages. */
class DoodlesTest {
    @Test
    fun namesSortByDateAndAvoidUnsafeCharacters() {
        val name = Doodles.fileName(LocalDateTime.of(2026, 12, 21, 9, 4, 7))
        assertEquals("Doodle 2026-12-21 09.04.07.png", name)
        assert(name.none { it in "/\\:*?\"<>|" })
    }

    @Test
    fun theMessageSaysWhereTheDoodleWent() {
        assertEquals("Doodle saved to Pictures/DoodleFolio/Doodles and Google Drive",
            Doodles.message(Doodles.Saved.Done("x.png", uploading = true)))
        assertEquals("Doodle saved to Pictures/DoodleFolio/Doodles",
            Doodles.message(Doodles.Saved.Done("x.png", uploading = false)))
        assertEquals("Couldn't save the doodle", Doodles.message(Doodles.Saved.Failed))
    }
}
