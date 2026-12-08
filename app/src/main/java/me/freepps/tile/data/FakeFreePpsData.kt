package me.freepps.tile.data

import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.model.TaskUiModel

/**
 * 首次安装的默认配置：不导入任何示例地点或任务。
 * 自动任务必须由用户明确创建后才参与调度。
 */
object FakeFreePpsData {
    fun places(): List<PlaceUiModel> = emptyList()

    fun tasks(): List<TaskUiModel> = emptyList()
}
