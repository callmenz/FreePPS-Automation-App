package me.freepps.tile.util

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogExportTest {
    private val date = LocalDate.of(2026, 12, 15)
    private val generatedAt = LocalDateTime.of(2026, 12, 15, 14, 20, 31)
    private val store = ModuleLogStore { _, _ -> Result.success("") }

    private fun dayLogs(
        date: LocalDate,
        task: List<String> = emptyList(),
        wifi: List<String> = emptyList(),
    ): DayLogs = DayLogs(
        date = date,
        taskLines = task.map { RawLogLine(it, LogPaths.parseTime(it)) },
        wifiLines = wifi.map { RawLogLine(it, LogPaths.parseTime(it)) },
    )

    @Test
    fun singleDayExportContainsTitleCountsAndRawLines() {
        val taskRaw = "2026-12-15 08:30:12|上班|TIME|EXECUTED|LOCK|scheduled"
        val wifiRaw = "2026-12-15 08:31:00|CONNECT|Home|aa:bb:cc:dd:ee:ff|room|LOCK"
        val text = store.buildExport(
            date,
            dayLogs(date, listOf(taskRaw), listOf(wifiRaw)),
            generatedAt,
        )

        assertTrue(text.startsWith("FreePPS 日志 2026-12-15\n"))
        assertTrue(text.contains("生成时间：2026-12-15 14:20:31"))
        assertTrue(text.contains("[执行历史] 1 条"))
        assertTrue(text.contains(taskRaw))
        assertTrue(text.contains("[WiFi 事件] 1 条"))
        assertTrue(text.contains(wifiRaw))
    }

    @Test
    fun emptyTypeIsWrittenAsNoRecords() {
        val text = store.buildExport(date, dayLogs(date), generatedAt)

        assertTrue(text.contains("[执行历史] 0 条\n无记录"))
        assertTrue(text.contains("[WiFi 事件] 0 条\n无记录"))
        assertEquals(2, Regex("无记录").findAll(text).count())
    }

    @Test
    fun multiDayExportIsOrderedByDateAndKeepsBothSections() {
        val older = date.minusDays(2)
        val text = store.buildExport(
            listOf(date, older),
            mapOf(
                older to dayLogs(older, listOf("2026-12-13 10:00:00|旧|TIME|EXECUTED|LOCK|x")),
                date to dayLogs(date, wifi = listOf("2026-12-15 08:31:00|CONNECT|Home|||")),
            ),
            generatedAt,
        )

        assertTrue(text.startsWith("FreePPS 日志 2026-12-13 至 2026-12-15\n"))
        assertTrue(text.indexOf("===== 2026-12-13 =====") < text.indexOf("===== 2026-12-15 ====="))
        assertTrue(text.contains("[执行历史] 1 条"))
        assertTrue(text.contains("[WiFi 事件] 0 条\n无记录"))
        assertTrue(Regex("\\[WiFi 事件] 1 条").findAll(text).count() == 1)
    }
}
