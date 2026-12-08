package me.freepps.tile.model

data class WifiConnectionInfo(
    val ssid: String = "",
    val bssid: String = "",
    val state: String = "",
    val connected: Boolean = false,
) {
    val stateLabel: String
        get() = when {
            connected -> "已连接"
            state.equals("disabled", ignoreCase = true) -> "WiFi 已关闭"
            state.equals("enabled", ignoreCase = true) -> "未连接"
            state.isBlank() -> "未知"
            else -> state
        }

    val displaySsid: String get() = ssid.ifBlank { if (connected) "未知网络" else "—" }
    val displayBssid: String get() = bssid.ifBlank { "—" }
}
