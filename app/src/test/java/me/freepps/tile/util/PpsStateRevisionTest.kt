package me.freepps.tile.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PpsStateRevisionTest {
    @Test
    fun broadcastDuringReadInvalidatesOlderSnapshot() {
        val revision = PpsStateRevision()
        val read = revision.beginRead()

        revision.publish() // ACTION_STATE_CHANGED arrives before the shell read completes.

        assertFalse(revision.isCurrent(read))
    }

    @Test
    fun readWithoutNewerEventMayPublish() {
        val revision = PpsStateRevision()
        val read = revision.beginRead()

        assertTrue(revision.isCurrent(read))
    }
}
