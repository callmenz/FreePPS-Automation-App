package me.freepps.tile.util

import android.content.Context
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import me.freepps.tile.data.AppPreferences
import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.model.TaskUiModel

internal object ModuleConfigSync {
    data class Config(
        val key: String,
        val places: List<PlaceUiModel>,
        val tasks: List<TaskUiModel>,
        val travelMode: Boolean,
    ) {
        /** Debug 调用也要复核等待写锁或重试期间的本地修改。 */
        fun matchesStored(
            storedPlaces: AppPreferences.LoadResult<PlaceUiModel>,
            storedTasks: AppPreferences.LoadResult<TaskUiModel>,
            storedTravelMode: Boolean,
        ): Boolean = !storedPlaces.corrupted && !storedTasks.corrupted &&
            places == storedPlaces.items && tasks == storedTasks.items && travelMode == storedTravelMode
    }

    // 首次导入期间用户的明确选择优先。未设置 travel_mode 的模块默认关闭。
    internal fun bootstrapTravelMode(imported: Boolean?, pending: Boolean?): Boolean =
        pending ?: imported ?: false

    private val failures = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val errors = failures.asSharedFlow()
    private var worker: ConfigSyncWorker? = null

    @Synchronized
    fun submit(context: Context, config: Config?) {
        val target = worker ?: createWorker(context.applicationContext).also { worker = it }
        target.submit(config)
    }

    private fun createWorker(context: Context) = ConfigSyncWorker(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        isConfirmed = { key ->
            key == AppPreferences.loadLastExportedKey(context) &&
                !AppPreferences.hasUnconfirmedExport(context)
        },
        begin = { AppPreferences.beginConfigExport(context) },
        export = { config, isCurrent ->
            ModuleConfigExporter.export(
                context = context,
                places = config.places,
                tasks = config.tasks,
                travelMode = config.travelMode,
                isSnapshotCurrent = isCurrent,
            )
        },
        confirm = { key -> AppPreferences.confirmConfigExport(context, key) },
        reportError = { failures.tryEmit(it) },
    )
}

/** 串行提交最新配置，且在途结果由进程内的工作协程确认。 */
internal class ConfigSyncWorker(
    scope: CoroutineScope,
    private val isConfirmed: (String) -> Boolean,
    private val begin: () -> Boolean,
    private val export: suspend (ModuleConfigSync.Config, () -> Boolean) ->
        Result<ModuleConfigExporter.ExportOutcome>,
    private val confirm: (String) -> Boolean,
    private val reportError: (String) -> Unit,
) {
    private val latest = AtomicReference<ModuleConfigSync.Config?>()
    private val changes = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            for (change in changes) {
                latest.get()?.let { sync(it) }
            }
        }
    }

    fun submit(config: ModuleConfigSync.Config?) {
        latest.set(config)
        changes.trySend(Unit)
    }

    private suspend fun sync(config: ModuleConfigSync.Config) {
        val key = config.key
        if (isConfirmed(key)) return

        delay(400)
        if (latest.get()?.key != key) return

        // 进程退出或 Root 命令超时后，下次启动仍需按模块快照核对。
        if (!begin()) {
            reportError("无法保存待同步状态")
            return
        }

        repeat(3) { attempt ->
            if (latest.get()?.key != key) return
            val result = export(config) { latest.get()?.key == key }
            if (result.isSuccess) {
                // 始终记录实际确认的提交，包括写入期间已被用户改回去的版本。
                if (result.getOrThrow().applied && !confirm(key)) {
                    reportError("无法保存模块配置的同步结果")
                }
                return
            }

            val error = result.exceptionOrNull()
            val retryable = (error as? ModuleConfigExporter.ExportFailure)?.retryable ?: true
            if (!retryable || attempt == 2) {
                if (latest.get()?.key == key) {
                    reportError(error?.message ?: "未知错误")
                }
                return
            }
            delay(700)
        }
    }
}
