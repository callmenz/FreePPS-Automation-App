package me.freepps.tile.util

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.freepps.tile.RunFreePPSTileService

enum class PpsState {
    LOCKED,
    PAUSED,
    DISABLED,
    MODULE_MISSING,
    ROOT_UNAVAILABLE,
    UNKNOWN,
}

/**
 * PPS 状态与切换入口。复用原 App 的模块 action.sh 与 free 文件。
 */
object PpsController {
    private const val MODULE_DIR = "/data/adb/modules/FreePPS"
    private const val CONTROL = "$MODULE_DIR/control.sh"
    private const val MODULE_MISSING_MARK = "__FREEPPS_MODULE_MISSING__"
    private const val ACTION_REFRESH_TILE = "me.freepps.tile.FREEPPS_REFRESH_STATE"

    suspend fun read(): PpsState = withContext(Dispatchers.IO) { readBlocking() }

    suspend fun toggle(): Result<PpsState> = withContext(Dispatchers.IO) {
        when (readBlocking()) {
            PpsState.MODULE_MISSING -> Result.failure(IllegalStateException("未检测到 FreePPS 模块"))
            PpsState.ROOT_UNAVAILABLE -> Result.failure(IllegalStateException("Root 权限不可用"))
            PpsState.DISABLED -> Result.failure(IllegalStateException("模块已被管理器禁用"))
            else -> {
                RootUtils.controlAction("TOGGLE").mapCatching { output ->
                    when {
                        output.startsWith("OK|TOGGLE|1|") -> PpsState.LOCKED
                        output.startsWith("OK|TOGGLE|0|") -> PpsState.PAUSED
                        output.startsWith("ERR|disabled") ->
                            throw IllegalStateException("模块已被管理器禁用")
                        else -> throw IllegalStateException(output.ifBlank { "写入 PPS 状态失败" })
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
            command = "if [ -f $CONTROL ]; then sh $CONTROL state; else echo $MODULE_MISSING_MARK; fi",
            timeoutSeconds = 6,
        )
        return result.fold(
            onSuccess = { output ->
                when {
                    output.contains(MODULE_MISSING_MARK) -> PpsState.MODULE_MISSING
                    output.contains("disabled=1") -> PpsState.DISABLED
                    output.contains("free=1") -> PpsState.LOCKED
                    output.contains("free=0") -> PpsState.PAUSED
                    else -> PpsState.UNKNOWN
                }
            },
            onFailure = { PpsState.ROOT_UNAVAILABLE },
        )
    }
}
