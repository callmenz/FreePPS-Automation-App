package me.freepps.tile.ui.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogRoamingMergeTest {
    private fun roam(time: String, ssid: String = "KTJT", bssid: String = "aa:bb", place: String = "office") =
        "$time|ROAM|$ssid|$bssid|$place|"

    @Test
    fun consecutiveRoamsMergeWithoutTimeLimit() {
        // 输入按文件顺序（最旧在前），解析结果最新在前
        val rows = parseLogLines(
            listOf(
                roam("08:00:01", bssid = "aa:01"),
                roam("08:02:11", bssid = "aa:02"),
                roam("09:47:30", bssid = "aa:03"),
            ).joinToString("\n"),
            isTask = false,
        )

        val merged = rows.single()
        assertEquals("漫游 ×3", merged.badge)
        assertEquals("08:00:01 – 09:47:30", merged.time)
        assertEquals(3, merged.mergedLines)
        // 复制内容保持原始文件顺序（最旧在前）
        assertEquals(
            listOf(roam("08:00:01", bssid = "aa:01"), roam("08:02:11", bssid = "aa:02"), roam("09:47:30", bssid = "aa:03")),
            merged.raw.lines(),
        )
        assertTrue(merged.detail.contains("aa:01 → aa:03"))
    }

    @Test
    fun differentSsidBreaksTheGroup() {
        val rows = parseLogLines(
            listOf(roam("08:00:01"), roam("08:01:00", ssid = "HomeWiFi", bssid = "bb:01")).joinToString("\n"),
            isTask = false,
        )

        assertEquals(2, rows.size)
        assertEquals("漫游", rows.last().badge)
    }

    @Test
    fun differentPlaceBreaksTheGroup() {
        val rows = parseLogLines(
            listOf(roam("08:00:01", place = "office"), roam("08:01:00", place = "home")).joinToString("\n"),
            isTask = false,
        )

        assertEquals(2, rows.size)
    }

    @Test
    fun connectBetweenRoamsBreaksTheGroup() {
        val rows = parseLogLines(
            listOf(
                roam("08:00:01"),
                "08:05:00|CONNECT|KTJT|aa:bb|office|",
                roam("08:10:00"),
            ).joinToString("\n"),
            isTask = false,
        )

        assertEquals(3, rows.size)
        assertEquals("连接", rows[1].badge)
        assertEquals("漫游", rows[0].badge)
        assertEquals("漫游", rows[2].badge)
    }

    @Test
    fun singleRoamKeepsSingleCardAndRawLine() {
        val raw = roam("07:01")
        val rows = parseLogLines(raw, isTask = false)

        assertEquals(1, rows.size)
        assertEquals("漫游", rows.single().badge)
        assertEquals(raw, rows.single().raw)
        assertEquals(1, rows.single().mergedLines)
    }

    @Test
    fun screenEntryPointMergesRoamingToo() {
        // 日志页实际调用 buildLogRows（输入按文件顺序），这里锁定该入口，
        // 防止只改 parseLogLines 而页面仍逐条展示（真实回归）。
        val rows = buildLogRows(
            listOf(roam("08:00:01", bssid = "aa:01"), roam("09:00:00", bssid = "aa:02")),
            isTask = false,
        )

        assertEquals(1, rows.size)
        assertEquals("漫游 ×2", rows.single().badge)
    }
}
