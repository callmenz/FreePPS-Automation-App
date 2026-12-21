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
    CHECKING,
}

/**
 * PPS 状态与切换入口。复用原 App 的模块 control.sh。
 */
object PpsController {
    private const val MODULE_DIR = "/data/adb/modules/FreePPS"
    private const val CONTROL = "$MODULE_DIR/control.sh"
    private const val MODULE_MISSING_MARK = "__FREEPPS_MODULE_MISSING__"
    private const val ACTION_REFRESH_TILE = "me.freepps.tile.FREEPPS_REFRESH_STATE"

    /** 一次状态读取的结果：失败时保留异常，以便把“Root 被拒绝 / 超时”与脚本异常区分开。 */
    private data class ReadOutcome(
        val state: PpsState,
        val error: Throwable? = null,
    )

    suspend fun read(): PpsState = withContext(Dispatchers.IO) { readBlocking().state }

    suspend fun toggle(): Result<PpsState> = withContext(Dispatchers.IO) {
        val read = readBlocking()
        when (read.state) {
            PpsState.MODULE_MISSING -> Result.failure(
                IllegalStateException("未检测到 FreePPS 模块，请安装并启用模块后重试"),
            )
            PpsState.ROOT_UNAVAILABLE -> Result.failure(
                read.error ?: IllegalStateException(RootStatus.ERROR.message),
            )
            PpsState.DISABLED -> Result.failure(
                IllegalStateException("模块已被管理器禁用，请在 KernelSU / Magisk 中启用后重试"),
            )
            else -> {
                RootUtils.controlAction("TOGGLE").mapCatching { output ->
                    when {
                        output.startsWith("OK|TOGGLE|1|") -> PpsState.LOCKED
                        output.startsWith("OK|TOGGLE|0|") -> PpsState.PAUSED
                        output.startsWith("ERR|disabled") ->
                            throw IllegalStateException("模块已被管理器禁用，请在 KernelSU / Magisk 中启用后重试")
                        output.startsWith("ERR|module_missing") ->
                            throw IllegalStateException("未检测到 FreePPS 模块，请安装并启用模块后重试")
                        else -> throw IllegalStateException(output.ifBlank { "写入 PPS 状态失败，请稍后重试" })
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

    private fun parseState(output: String): PpsState = when {
        output.contains(MODULE_MISSING_MARK) -> PpsState.MODULE_MISSING
        output.contains("disabled=1") -> PpsState.DISABLED
        output.contains("free=1") -> PpsState.LOCKED
        output.contains("free=0") -> PpsState.PAUSED
        else -> PpsState.UNKNOWN
    }

    private fun readBlocking(): ReadOutcome {
        val result = RootUtils.runRootCommand(
            command = "if [ -f $CONTROL ]; then sh $CONTROL state; else echo $MODULE_MISSING_MARK; fi",
            timeoutSeconds = 6,
        )
        return result.fold(
            onSuccess = { output -> ReadOutcome(parseState(output)) },
            onFailure = { error ->
                when (error) {
                    // Root 未授权 / su 缺失 / 授权超时：保留 RootAccessException 的具体提示
                    is RootUtils.RootAccessException -> ReadOutcome(PpsState.ROOT_UNAVAILABLE, error)
                    // 脚本自身报错（非权限原因）：不要伪装成“需要 Root 权限”
                    else -> ReadOutcome(PpsState.UNKNOWN, error)
                }
            },
        )
    }
}
