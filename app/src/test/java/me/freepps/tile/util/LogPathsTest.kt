package me.freepps.tile.util

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogPathsTest {
    private val today = LocalDate.of(2026, 12, 15)

    @Test
    fun dailyFileNamesFollowModuleContract() {
        assertEquals(
            "/data/adb/freepps/task_history-2026-12-15.log",
            LogPaths.fileFor(LogKind.TASK_HISTORY, today),
        )
        assertEquals(
            "/data/adb/freepps/wifi_events-2026-12-15.log",
            LogPaths.fileFor(LogKind.WIFI_EVENTS, today),
        )
        assertEquals(
            listOf(
                "/data/adb/freepps/task_history.log.1",
                "/data/adb/freepps/task_history.log",
            ),
            LogPaths.legacyFiles(LogKind.TASK_HISTORY),
        )
    }

    @Test
    fun cutoffKeepsTodayAndPreviousSixDays() {
        assertEquals(LocalDate.of(2026, 12, 9), LogPaths.cutoff(today))
        val window = LogPaths.window(today)
        assertEquals(LogPaths.KEEP_DAYS, window.size)
        assertEquals(LocalDate.of(2026, 12, 9), window.first())
        assertEquals(today, window.last())
        assertEquals(window.sorted(), window)
    }

    @Test
    fun parsesOnlyValidDailyFileNames() {
        assertEquals(today, LogPaths.parseDateFromName("task_history-2026-12-15.log"))
        assertEquals(
            today,
            LogPaths.parseDateFromName("/data/adb/freepps/wifi_events-2026-12-15.log"),
        )
        assertNull(LogPaths.parseDateFromName("task_history.log"))
        assertNull(LogPaths.parseDateFromName("task_history.log.1"))
        assertNull(LogPaths.parseDateFromName("wifi_events-2026-12-15.log.1"))
        assertNull(LogPaths.parseDateFromName("task_history-2026-02-30.log"))
    }

    @Test
    fun parsesLeadingTimestampAndClockLabel() {
        val line = "2026-12-15 08:30:12|上班|TIME|EXECUTED|LOCK|scheduled"
        assertEquals(
            LocalDateTime.of(2026, 12, 15, 8, 30, 12),
            LogPaths.parseTime(line),
        )
        assertEquals("08:30:12", LogPaths.formatClock(line))
        assertNull(LogPaths.parseTime("2026-12-15 25:00:00|坏时间"))
        assertNull(LogPaths.parseTime("07:01|ROAM|WiFi|||"))
        assertNull(LogPaths.formatClock("07:01|ROAM|WiFi|||"))
    }

    @Test
    fun exportFileNameContainsDateOrRange() {
        assertEquals(
            "FreePPS-logs-2026-12-15.txt",
            LogPaths.exportFileName(listOf(today)),
        )
        assertEquals(
            "FreePPS-logs-2026-12-13_2026-12-15.txt",
            LogPaths.exportFileName(listOf(today, today.minusDays(2), today.minusDays(1))),
        )
    }
}
