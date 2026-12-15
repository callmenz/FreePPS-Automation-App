package me.freepps.tile.util

import android.app.NotificationManager
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationStateTest {
    @Test
    fun missingRuntimePermissionOrAppWideBlockTakePrecedenceOverTheChannel() {
        val blocked = NotificationManager.IMPORTANCE_NONE
        assertEquals(NotificationAccess.PERMISSION_REQUIRED, NotificationState.classifyAccess(false, false, blocked))
        assertEquals(NotificationAccess.APP_BLOCKED, NotificationState.classifyAccess(true, false, blocked))
    }

    @Test
    fun blockedChannelAndNotYetCreatedChannelHaveDifferentOutcomes() {
        assertEquals(NotificationAccess.CHANNEL_BLOCKED, NotificationState.classifyAccess(true, true, NotificationManager.IMPORTANCE_NONE))
        assertEquals(NotificationAccess.ALLOWED, NotificationState.classifyAccess(true, true, null))
        assertEquals(NotificationAccess.ALLOWED, NotificationState.classifyAccess(true, true, NotificationManager.IMPORTANCE_LOW))
    }
}
