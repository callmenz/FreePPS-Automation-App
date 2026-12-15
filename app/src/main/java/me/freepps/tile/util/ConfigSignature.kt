package me.freepps.tile.util

import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.model.TaskAction
import me.freepps.tile.model.TaskTrigger
import me.freepps.tile.model.TaskUiModel
import me.freepps.tile.util.ModuleConfigExporter.ExportFailure

/** 保持旧版 last_exported_key 的长度前缀格式，字段可包含分隔符和换行。 */
internal fun lengthPrefixed(parts: List<String>): String = buildString {
    parts.forEach { part -> append(part.length).append(':').append(part) }
}

internal fun placesSignature(places: List<PlaceUiModel>): String =
    lengthPrefixed(places.map { place ->
        lengthPrefixed(
            listOf(
                place.id,
                place.name,
                place.ssid,
                place.bssids.joinToString(","),
                place.bssidCheck.toString(),
            )
        )
    })

internal fun tasksSignature(tasks: List<TaskUiModel>): String =
    lengthPrefixed(tasks.map { task ->
        lengthPrefixed(
            listOf(
                task.id.toString(),
                task.name,
                task.enabled.toString(),
                task.trigger.name,
                task.days.sorted().joinToString(","),
                task.time,
                task.placeId.orEmpty(),
                task.action.name,
            )
        )
    })

internal fun configSignature(
    places: List<PlaceUiModel>,
    tasks: List<TaskUiModel>,
    travelMode: Boolean,
): String = lengthPrefixed(listOf(placesSignature(places), tasksSignature(tasks), travelMode.toString()))

private fun String.signatureFields(count: Int? = null): List<String> {
    val fields = mutableListOf<String>()
    var offset = 0
    while (offset < length) {
        val separator = indexOf(':', offset)
        require(separator > offset)
        val size = substring(offset, separator).toInt()
        offset = separator + 1
        require(size in 0..(length - offset))
        fields.add(substring(offset, offset + size))
        offset += size
    }
    require(count == null || fields.size == count)
    return fields
}

/** 旧 App 只保存过本地签名，首次编辑时用原来的数据还原上次导出的模块内容。 */
internal fun legacyModuleBase(key: String): String = try {
    val (placesKey, tasksKey, travel) = key.signatureFields(3)
    val places = placesKey.signatureFields().map { row ->
        val (id, name, ssid, addresses, strict) = row.signatureFields(5)
        PlaceUiModel(id, name, ssid, addresses.split(',').filter { it.isNotEmpty() }, strict.toBooleanStrict())
    }
    val tasks = tasksKey.signatureFields().map { row ->
        val fields = row.signatureFields(8)
        TaskUiModel(
            id = fields[0].toLong(), name = fields[1], enabled = fields[2].toBooleanStrict(),
            trigger = TaskTrigger.valueOf(fields[3]),
            days = fields[4].split(',').filter { it.isNotEmpty() }.map { it.toInt() }.toSet(),
            time = fields[5], placeId = fields[6].ifEmpty { null }, action = TaskAction.valueOf(fields[7]),
        )
    }
    // manual_protect 始终由模块提供，不参与同步签名。
    ModuleConfigExporter.buildSnapshot(places, tasks, travel.toBooleanStrict(), 60, emptyList()).syncStamp
} catch (_: IllegalArgumentException) {
    throw ExportFailure("无法核对旧版同步记录，已保留本地修改并暂停同步", retryable = false)
}
