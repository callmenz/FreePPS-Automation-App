package me.freepps.tile.ui.screen

import me.freepps.tile.ui.theme.LogAccent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleLogScreenTest {
    @Test
    fun logAccentRolesMatchStatusBars() {
        val executed = buildLogView("07:00|上班|TIME|EXECUTED|LOCK|", isTask = true)
        val skipped = buildLogView("07:01|上班|TIME|SKIPPED|LOCK|already", isTask = true)
        val connect = buildLogView("07:02|CONNECT|OfficeWiFi|||", isTask = false)
        val roam = buildLogView("07:03|ROAM|OfficeWiFi|||", isTask = false)
        val disconnect = buildLogView("07:04|DISCONNECT|OfficeWiFi|||", isTask = false)

        assertEquals(LogAccent.SUCCESS, executed.accent)
        assertEquals(LogAccent.NEUTRAL, skipped.accent)
        assertEquals(LogAccent.SUCCESS, connect.accent)
        assertEquals(LogAccent.INFO, roam.accent)
        assertEquals(LogAccent.NEUTRAL, disconnect.accent)
    }

    @Test
    fun wifiFieldsDecodeOnceAndLongPressKeepsTheOriginalLine() {
        val older = "07:00|DISCONNECT|旧网络|||"
        val newest = "07:01|CONNECT|办公%7C访客%25%257C|02:00:00:00:00:01|office|LOCK:日%7C常"
        val rows = parseLogLines("$older\n$newest\n", isTask = false)

        assertEquals(listOf(newest, older), rows.map { it.raw })
        assertEquals("办公|访客%%7C", rows.first().title)
        assertTrue(rows.first().detail.endsWith("LOCK:日|常"))
    }

    @Test
    fun taskNameAndDetailsUseTheModuleEscapes() {
        val raw = "07:02|名称%7C%25|WIFI_CONNECT|EXECUTED|PAUSE|第一行%0D%0A第二行"
        val task = parseLogLines(raw, isTask = true).single()
        assertEquals("名称|%", task.title)
        assertEquals("连接 WiFi · 暂停 PPS · 第一行\r\n第二行", task.detail)
        assertEquals(raw, task.raw)
    }

    @Test
    fun malformedOrNewResultsAreNotReportedAsSkipped() {
        val raw = "格式不完整"
        val unknown = "07:02|任务|TIME|PENDING|LOCK|queued"
        val skipped = "07:03|任务|TIME|SKIPPED|LOCK|manual_protect"
        val rows = parseLogLines("$raw\n$unknown\n$skipped", isTask = true)
        assertEquals(listOf("已跳过", "PENDING", "原文"), rows.map { it.badge })
        assertTrue(rows.first().detail.contains("手动保护期内"))
        assertEquals(raw, rows.last().detail)
    }

    @Test
    fun failedRefreshKeepsLastSuccessAndSuccessfulEmptyReadClearsIt() {
        val rows = parseLogLines("07:01|ROAM|WiFi|||", isTask = false)
        val log = LogEntries().refreshed(Result.success(rows))
        val failed = log.refreshed(Result.failure(IllegalStateException("Root unavailable")))
        assertTrue(failed.readFailed)
        assertEquals(rows, failed.rows)

        val empty = failed.refreshed(Result.success(emptyList()))
        assertFalse(empty.readFailed)
        assertTrue(empty.rows.isEmpty())
    }
}
