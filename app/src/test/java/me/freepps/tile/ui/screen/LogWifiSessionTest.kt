package me.freepps.tile.ui.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogWifiSessionTest {
    private fun row(
        time: String,
        event: String,
        ssid: String = "KTJT",
        bssid: String = "68:dd:b7:d5:72:27",
        place: String = "place-1",
        actions: String = "",
    ) = "$time|$event|$ssid|$bssid|$place|$actions"

    @Test
    fun connectRoamsAndDisconnectBecomeOneClosedSession() {
        val lines = listOf(
            row("08:02:16", "CONNECT", bssid = "68:dd:b7:d5:5a:30"),
            row("08:02:19", "ROAM", bssid = "68:dd:b7:d5:64:16"),
            row("08:30:40", "ROAM", bssid = "68:dd:b7:d5:72:27"),
            row("08:44:30", "DISCONNECT", bssid = "68:dd:b7:d5:72:26"),
        )

        val session = buildWifiSessions(lines, mapOf("place-1" to "公司")).single()

        assertTrue(session.closed)
        assertTrue(session.startedWithConnect)
        assertFalse(session.orphan)
        assertEquals("公司", session.placeLabel)
        assertEquals(4, session.events.size)
        assertEquals("08:02:16 连接 → 08:44:30 断开", sessionTimeLine(session, isToday = true))
        assertEquals("42 分钟 · 漫游 2 次 · 无动作", sessionSummary(session))
    }

    @Test
    fun disconnectWithoutConnectBecomesOrphanCard() {
        val session = buildWifiSessions(
            listOf(row("08:44:30", "DISCONNECT")),
            mapOf("place-1" to "公司"),
        ).single()

        assertTrue(session.orphan)
        assertEquals("08:44:30 断开", sessionTimeLine(session, isToday = true))
        assertEquals("地点 公司", sessionSummary(session))
    }

    @Test
    fun roamsWithoutConnectFormImplicitSession() {
        val lines = listOf(
            row("08:02:19", "ROAM", bssid = "68:dd:b7:d5:64:16"),
            row("08:30:40", "ROAM", bssid = "68:dd:b7:d5:72:27"),
        )

        val session = buildWifiSessions(lines).single()

        assertFalse(session.startedWithConnect)
        assertFalse(session.closed)
        assertFalse(session.orphan)
        assertEquals("08:02:19 漫游 → 进行中", sessionTimeLine(session, isToday = true))
        assertEquals("08:02:19 漫游 → 未断开", sessionTimeLine(session, isToday = false))
        assertEquals("28 分钟 · 漫游 2 次 · 无动作", sessionSummary(session))
    }

    @Test
    fun newConnectClosesPreviousSessionAndNewestComesFirst() {
        val lines = listOf(
            row("07:00:00", "CONNECT", ssid = "A"),
            row("07:10:00", "CONNECT", ssid = "B"),
            row("07:20:00", "DISCONNECT", ssid = "B"),
        )

        val sessions = buildWifiSessions(lines, mapOf("place-1" to "公司"))

        assertEquals(2, sessions.size)
        assertEquals("B", sessions[0].ssid)
        assertTrue(sessions[0].closed)
        assertEquals("A", sessions[1].ssid)
        assertFalse(sessions[1].closed)
    }

    @Test
    fun actionsAreSummarizedAndDurationIsFormatted() {
        val events = listOf(
            WifiRow("raw1", "08:00:00", "CONNECT", "K", "aa", "p", "LOCK:上班,PAUSE:回家"),
            WifiRow("raw2", "08:10:00", "DISCONNECT", "K", "aa", "p", "PAUSE:回家"),
        )

        assertEquals("锁定 PPS 1 次 · 暂停 PPS 2 次", actionSummary(events))
        assertEquals("无动作", actionSummary(events.take(0)))
        assertEquals("不到 1 分钟", formatDuration(0))
        assertEquals("42 分钟", formatDuration(42))
        assertEquals("1 小时", formatDuration(60))
        assertEquals("1 小时 42 分", formatDuration(102))
    }

    @Test
    fun bssidKeepsOnlyLastTwoOctets() {
        assertEquals("…72:27", shortBssid("68:dd:b7:d5:72:27"))
        assertEquals("aa:bb", shortBssid("aa:bb"))
        assertEquals("", shortBssid(""))
    }
}
