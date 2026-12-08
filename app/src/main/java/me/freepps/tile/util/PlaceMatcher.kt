package me.freepps.tile.util

import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.model.WifiConnectionInfo

object PlaceMatcher {
    /**
     * 判断当前 WiFi 是否匹配地点。
     * - bssidCheck=true：SSID 相同且 BSSID 在列表中
     * - bssidCheck=false：仅 SSID 相同
     */
    fun matches(place: PlaceUiModel, wifi: WifiConnectionInfo): Boolean {
        if (!wifi.connected || place.ssid.isBlank() || place.ssid != wifi.ssid) return false
        if (!place.bssidCheck) return true
        return wifi.bssid.isNotBlank() && place.bssids.any { it.equals(wifi.bssid, ignoreCase = true) }
    }

    /**
     * 关闭 BSSID 校验时，若检测到列表外的新 BSSID，返回补充后的地点。
     * 开启校验或无需补充时返回 null。
     */
    fun collectBssidIfNeeded(place: PlaceUiModel, wifi: WifiConnectionInfo): PlaceUiModel? {
        if (place.bssidCheck || !wifi.connected || place.ssid != wifi.ssid) return null
        val bssid = wifi.bssid.trim()
        if (bssid.isBlank()) return null
        if (place.bssids.any { it.equals(bssid, ignoreCase = true) }) return null
        return place.copy(bssids = place.bssids + bssid)
    }
}
