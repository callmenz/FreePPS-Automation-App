package me.freepps.tile.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticUpdateCheckTest {
    @Test
    fun oneAutomaticCheckIsAllowedPerPersistedLocalDay() {
        assertTrue(AppPreferences.shouldClaimAutomaticUpdateCheck(null, "2026-12-18"))
        assertFalse(AppPreferences.shouldClaimAutomaticUpdateCheck("2026-12-18", "2026-12-18"))
        assertTrue(AppPreferences.shouldClaimAutomaticUpdateCheck("2026-12-17", "2026-12-18"))
    }

    @Test
    fun blankDayCannotConsumeTheDailyClaim() {
        assertFalse(AppPreferences.shouldClaimAutomaticUpdateCheck(null, ""))
    }
}
