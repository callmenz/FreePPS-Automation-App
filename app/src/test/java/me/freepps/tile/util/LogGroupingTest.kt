package me.freepps.tile.util

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogGroupingTest {
    private val today = LocalDate.of(2026, 12, 15)

    private fun store(output: String = ""): ModuleLogStore =
        ModuleLogStore { _, _ -> Result.success(output) }

    @Test
    fun groupsByLeadingDateAndFallsBackToSourceFileDate() {
        val output = buildString {
            appendLine("@@/data/adb/freepps/task_history-2026-12-15.log")
            appendLine("2026-12-15 08:30:12|上班|TIME|EXECUTED|LOCK|scheduled")
            appendLine("2026-12-14 23:10:00|昨天|TIME|SKIPPED|LOCK|already")
            appendLine("无日期前缀")
            appendLine("07:05:00|只有时间")
            appendLine("@@/data/adb/freepps/wifi_events-2026-12-15.log")
            appendLine("2026-12-15 08:31:00|CONNECT|Home|aa:bb:cc:dd:ee:ff|room|LOCK")
            appendLine("@@/data/adb/freepps/task_history.log")
            appendLine("2026-12-13 10:00:00|旧文件|TIME|EXECUTED|PAUSE|x")
            appendLine("2026-12-08 10:00:00|窗口外|TIME|EXECUTED|PAUSE|x")
            appendLine("无法解析的旧行")
        }

        val logs = store(output).load(today).getOrThrow()

        assertEquals(setOf(LocalDate.of(2026, 12, 13), LocalDate.of(2026, 12, 14), today), logs.keys)
        val todayLogs = logs.getValue(today)
        assertEquals(3, todayLogs.taskLines.size)
        assertEquals(1, todayLogs.wifiLines.size)
        assertEquals(
            listOf("07:05:00|只有时间", "2026-12-15 08:30:12|上班|TIME|EXECUTED|LOCK|scheduled", "无日期前缀"),
            todayLogs.taskLines.map { it.raw },
        )
        assertNull(todayLogs.taskLines.last().time)
        assertEquals(1, logs.getValue(LocalDate.of(2026, 12, 14)).taskLines.size)
        assertEquals(
            "2026-12-13 10:00:00|旧文件|TIME|EXECUTED|PAUSE|x",
            logs.getValue(LocalDate.of(2026, 12, 13)).taskLines.single().raw,
        )
    }

    @Test
    fun loadReadsDailyAndLegacyFilesInOneRootCommand() {
        var captured = ""
        val store = ModuleLogStore { command, _ ->
            captured = command
            Result.success("")
        }
        assertTrue(store.load(today).isSuccess)

        assertTrue(captured.contains("@@"))
        assertTrue(captured.contains("task_history.log.1"))
        assertTrue(captured.contains("task_history.log"))
        assertTrue(captured.contains("task_history-2026-12-15.log"))
        assertTrue(captured.contains("wifi_events-2026-12-09.log"))
        assertTrue(captured.contains("cat \"\$f\""))
    }

    @Test
    fun deleteScriptRemovesDailyFilesAndFiltersLegacyFiles() {
        val script = store().buildDeleteScript(
            listOf(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 15)),
        )

        assertTrue(script.contains("rm -f '/data/adb/freepps/task_history-2026-12-14.log'"))
        assertTrue(script.contains("rm -f '/data/adb/freepps/wifi_events-2026-12-15.log'"))
        assertTrue(script.contains("task_history.log.1"))
        assertTrue(script.contains("wifi_events.log.1"))
        assertTrue(script.contains("awk -v items=\"\$DATES\""))
        assertTrue(script.contains("mv -f \"\$tmp\" \"\$f\""))
        assertTrue(script.contains("[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]"))
        assertTrue(script.contains("DATES='2026-12-14 2026-12-15'"))
    }

    @Test
    fun pruneCommandComparesFileNameDateWithCutoff() {
        var captured = ""
        val store = ModuleLogStore { command, _ ->
            captured = command
            Result.success("")
        }
        store.prune(LocalDate.of(2026, 12, 9)).getOrThrow()

        assertTrue(captured.contains("find /data/adb/freepps"))
        assertTrue(captured.contains("task_history-*.log"))
        assertTrue(captured.contains("wifi_events-*.log"))
        assertTrue(captured.contains("'2026-12-09'"))
        assertTrue(captured.contains("rm -f"))
    }
}
