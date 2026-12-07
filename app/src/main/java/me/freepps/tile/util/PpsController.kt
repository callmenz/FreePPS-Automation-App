package me.freepps.tile.util

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.freepps.tile.RunFreePPSTileService

enum class PpsState {
    LOCKED,
    PAUSED,
    MODULE_MISSING,
    ROOT_UNAVAILABLE,
    UNKNOWN,
}

/**
 * PPS 状态与切换入口。复用原 App 的模块 action.sh 与 free 文件。
 */
object PpsController {
    private const val MODULE_DIR = "/data/adb/modules/FreePPS"
    private const val FREE_FILE = "$MODULE_DIR/free"
    private const val MODULE_MISSING_MARK = "__FREEPPS_MODULE_MISSING__"
    private const val ACTION_REFRESH_TILE = "me.freepps.tile.FREEPPS_REFRESH_STATE"

    suspend fun read(): PpsState = withContext(Dispatchers.IO) { readBlocking() }

    suspend fun toggle(): Result<PpsState> = withContext(Dispatchers.IO) {
        when (val current = readBlocking()) {
            PpsState.MODULE_MISSING -> Result.failure(IllegalStateException("未检测到 FreePPS 模块"))
            PpsState.ROOT_UNAVAILABLE -> Result.failure(IllegalStateException("Root 权限不可用"))
            else -> {
                // 直接写 free 文件，避免依赖模块 action.sh 的换行/语法问题
                val target = if (current == PpsState.LOCKED) "0" else "1"
                RootUtils.runRootCommand(
                    command = "printf '$target' > $FREE_FILE && cat $FREE_FILE",
                    timeoutSeconds = 8,
                ).mapCatching { output ->
                    when (output.trim().firstOrNull()) {
                        '1' -> PpsState.LOCKED
                        '0' -> PpsState.PAUSED
                        else -> throw IllegalStateException("写入 PPS 状态失败")
                    }
                }
            }
        }
    }

    /**
     * 通知磁贴服务重新读取 free 文件，同步通知与磁贴状态。
     * 磁贴未添加时服务内部会自行捕获异常，不影响 App。
     */
    fun refreshTile(context: Context) {
        runCatching {
            context.startService(
                Intent(context, RunFreePPSTileService::class.java)
                    .setAction(ACTION_REFRESH_TILE)
            )
        }
    }

    private fun readBlocking(): PpsState {
        val result = RootUtils.runRootCommand(
            command = "if [ -f $FREE_FILE ]; then cat $FREE_FILE; else echo $MODULE_MISSING_MARK; fi",
            timeoutSeconds = 6,
        )
        return result.fold(
            onSuccess = { output ->
                val value = output.trim()
                when {
                    value.contains(MODULE_MISSING_MARK) -> PpsState.MODULE_MISSING
                    value.startsWith("1") -> PpsState.LOCKED
                    value.startsWith("0") -> PpsState.PAUSED
                    else -> PpsState.UNKNOWN
                }
            },
            onFailure = { PpsState.ROOT_UNAVAILABLE },
        )
    }
}
