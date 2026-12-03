package me.freepps.tile.model

enum class TaskTrigger {
    TIME,
    WIFI_CONNECT,
    WIFI_DISCONNECT,
}

enum class TaskAction {
    LOCK,
    PAUSE,
}

data class TaskUiModel(
    val id: Long,
    val name: String,
    val enabled: Boolean,
    val trigger: TaskTrigger,
    val days: Set<Int>,
    val time: String,
    val placeId: String?,
    val action: TaskAction,
)

fun TaskUiModel.daysLabel(): String {
    if (days.isEmpty() || days.size == 7) return "每天"
    if (days == (1..5).toSet()) return "周一至周五"
    if (days == (6..7).toSet()) return "周末"
    val names = listOf("一", "二", "三", "四", "五", "六", "日")
    return days.sorted().joinToString("") { names[it - 1] }.let { "周$it" }
}

fun TaskUiModel.triggerLabel(placeName: String?, placeSsid: String? = null): String = when (trigger) {
    TaskTrigger.TIME -> buildString {
        append(daysLabel())
        append(' ')
        append(time)
        if (placeName != null) {
            append(" · 在")
            append(placeName)
        }
    }
    TaskTrigger.WIFI_CONNECT -> "连接 ${placeSsid ?: placeName ?: "WiFi"} 时"
    TaskTrigger.WIFI_DISCONNECT -> "断开 ${placeSsid ?: placeName ?: "WiFi"} 时"
}

fun TaskUiModel.actionLabel(): String = when (action) {
    TaskAction.LOCK -> "锁定 PPS"
    TaskAction.PAUSE -> "暂停 PPS"
}

fun TaskUiModel.ruleSummary(placeName: String?, placeSsid: String? = null): String =
    "${triggerLabel(placeName, placeSsid)} · ${actionLabel()}"
