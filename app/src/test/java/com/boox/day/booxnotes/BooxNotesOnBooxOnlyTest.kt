package com.boox.day.booxnotes

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Boox Notes shows only on BOOX tablets; elsewhere the Settings row is Handwriting Search (Dec 2026). */
class BooxNotesOnBooxOnlyTest {
    @After
    fun reset() { BooxNotesAccess.overrideForTests = null }

    @Test
    fun otherTabletsGetHandwritingSearchOnly() {
        BooxNotesAccess.overrideForTests = false
        assertEquals("Handwriting Search", BooxNotesAccess.settingsName)
        assertEquals("Settings → Handwriting Search", BooxNotesAccess.handwritingSearchPath)
    }

    @Test
    fun booxTabletsKeepBothPages() {
        BooxNotesAccess.overrideForTests = true
        assertEquals("Boox Notes & Search", BooxNotesAccess.settingsName)
        assertEquals("Settings → Boox Notes & Search → Handwriting Search", BooxNotesAccess.handwritingSearchPath)
    }

    @Test
    fun testMachineIsNotABooxTablet() = assertFalse(BooxNotesAccess.onThisTablet)
}
