package me.freepps.tile.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RootStatusTest {

    @Test
    fun classifyWhoamiRoot() {
        assertEquals(RootStatus.GRANTED, RootUtils.classifyWhoami("root\n"))
        assertEquals(RootStatus.GRANTED, RootUtils.classifyWhoami("ROOT"))
        assertEquals(RootStatus.GRANTED, RootUtils.classifyWhoami("0"))
    }

    @Test
    fun classifyWhoamiDeniedOrNonRootUser() {
        assertEquals(RootStatus.DENIED, RootUtils.classifyWhoami("shell"))
        assertEquals(RootStatus.DENIED, RootUtils.classifyWhoami("u0_a123"))
        assertEquals(RootStatus.DENIED, RootUtils.classifyWhoami("u0_a123\n"))
        assertEquals(RootStatus.DENIED, RootUtils.classifyWhoami("Permission denied"))
        assertEquals(RootStatus.DENIED, RootUtils.classifyWhoami("not allowed"))
    }

    @Test
    fun classifyWhoamiEmptyOrUnknownIsError() {
        assertEquals(RootStatus.ERROR, RootUtils.classifyWhoami(""))
        assertEquals(RootStatus.ERROR, RootUtils.classifyWhoami("   "))
        assertEquals(RootStatus.ERROR, RootUtils.classifyWhoami("something unexpected"))
    }

    @Test
    fun permissionDeniedOutputsAreRecognised() {
        assertTrue(RootUtils.isPermissionDeniedOutput("Permission denied"))
        assertTrue(RootUtils.isPermissionDeniedOutput("sh: Access Denied"))
        assertTrue(RootUtils.isPermissionDeniedOutput("root access not allowed"))
        assertTrue(RootUtils.isPermissionDeniedOutput("Operation not permitted"))
        assertFalse(RootUtils.isPermissionDeniedOutput("ERR|module_missing"))
        assertFalse(RootUtils.isPermissionDeniedOutput("free=1 disabled=0"))
    }

    @Test
    fun everyFailureStatusHasTitleSummaryAndActionableGuidance() {
        for (status in RootStatus.values()) {
            assertTrue(status.title.isNotBlank())
            assertTrue(status.summary.isNotBlank())
            assertTrue(status.guidance.isNotBlank())
            assertEquals("${status.title}：${status.guidance}", status.message)
        }
        assertEquals("Root 权限已授予", RootStatus.GRANTED.title)
        assertEquals("未获取 Root 权限", RootStatus.NOT_ROOTED.title)
        assertTrue(RootStatus.NOT_ROOTED.guidance.contains("su"))
        assertTrue(RootStatus.NOT_ROOTED.guidance.contains("KernelSU"))
        assertEquals("Root 授权被拒绝", RootStatus.DENIED.title)
        assertTrue(RootStatus.DENIED.guidance.contains("允许"))
        assertEquals("等待 Root 授权", RootStatus.TIMEOUT.title)
        assertTrue(RootStatus.TIMEOUT.guidance.contains("解锁屏幕"))
        assertEquals("Root 权限检测失败", RootStatus.ERROR.title)
    }
}
