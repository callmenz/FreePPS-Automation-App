package me.freepps.tile.data

import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.model.TaskAction
import me.freepps.tile.model.TaskTrigger
import me.freepps.tile.model.TaskUiModel

object FakeFreePpsData {
    const val currentSsid = "MyHome"
    const val currentBssid = "aa:bb:cc:dd:ee:01"

    fun places(): List<PlaceUiModel> = listOf(
        PlaceUiModel(
            id = "home",
            name = "家",
            ssid = "MyHome",
            bssids = listOf("aa:bb:cc:dd:ee:01", "aa:bb:cc:dd:ee:02"),
        ),
        PlaceUiModel(
            id = "office",
            name = "公司",
            ssid = "CorpWiFi",
            bssids = listOf("11:22:33:44:55:66"),
        ),
    )

    fun tasks(): List<TaskUiModel> = listOf(
        TaskUiModel(
            id = 1,
            name = "工作日早上开启",
            enabled = true,
            trigger = TaskTrigger.TIME,
            days = setOf(1, 2, 3, 4, 5),
            time = "07:00",
            placeId = null,
            action = TaskAction.LOCK,
        ),
        TaskUiModel(
            id = 2,
            name = "晚上在家关闭",
            enabled = true,
            trigger = TaskTrigger.TIME,
            days = setOf(1, 2, 3, 4, 5, 6, 7),
            time = "22:30",
            placeId = "home",
            action = TaskAction.PAUSE,
        ),
        TaskUiModel(
            id = 3,
            name = "到家自动开启",
            enabled = true,
            trigger = TaskTrigger.WIFI_CONNECT,
            days = setOf(1, 2, 3, 4, 5, 6, 7),
            time = "",
            placeId = "home",
            action = TaskAction.LOCK,
        ),
        TaskUiModel(
            id = 4,
            name = "离开公司关闭",
            enabled = false,
            trigger = TaskTrigger.WIFI_DISCONNECT,
            days = setOf(1, 2, 3, 4, 5, 6, 7),
            time = "",
            placeId = "office",
            action = TaskAction.PAUSE,
        ),
    )
}
