package me.freepps.tile.util

import me.freepps.tile.model.WifiConnectionInfo
import java.io.IOException
import java.util.Locale
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Root 可用性检测结果。区分原因，便于给出可操作的提示，而不是统一说“权限不可用”。
 */
enum class RootStatus(
    val title: String,
    val summary: String,
    val guidance: String,
) {
    GRANTED(
        "Root 权限已授予",
        "用于执行 PPS 切换脚本",
        "FreePPS 已获得 Root 权限，可以正常读取状态与切换 PPS。",
    ),
    NOT_ROOTED(
        "未获取 Root 权限",
        "未找到 su，请先安装 KernelSU / Magisk / APatch",
        "系统中没有可用的 su 命令。请先安装并启用 KernelSU、Magisk 或 APatch，重启手机后重新检测。",
    ),
    DENIED(
        "Root 授权被拒绝",
        "请在 Root 管理器中允许 FreePPS",
        "请在 KernelSU / Magisk / APatch 的超级用户列表中找到 FreePPS，将权限改为“允许”后重新检测。",
    ),
    TIMEOUT(
        "等待 Root 授权",
        "请解锁屏幕并在授权弹窗中点“允许”",
        "请解锁屏幕，在 Root 管理器的授权弹窗中为 FreePPS 点击“允许”，然后重新检测。",
    ),
    ERROR(
        "Root 权限检测失败",
        "请稍后重新检测",
        "请稍后重新检测；若持续失败，请检查 Root 管理器是否正常工作。",
    );

    /** 完整提示文案（标题：处理建议）。 */
    val message: String get() = "$title：$guidance"
}

object RootUtils {
    private const val MODULE_DIR = "/data/adb/modules/FreePPS"
    private const val CONTROL = "$MODULE_DIR/control.sh"
    private const val ROOT_CHECK_TIMEOUT_SECONDS = 3L

    /** Root 不可用（未安装 su / 授权被拒绝 / 等待授权超时），message 已是对用户友好的提示。 */
    class RootAccessException(
        val status: RootStatus,
        message: String = status.message,
    ) : IllegalStateException(message)

    fun isRootAvailable(): Boolean = rootStatus() == RootStatus.GRANTED

    /**
     * 检测 Root 并区分原因：未安装 su、授权被拒绝、等待授权超时、其他异常。
     * 不抛异常；调用方按 RootStatus 展示对应的处理建议。
     */
    fun rootStatus(): RootStatus {
        var process: Process? = null
        return try {
            process = ProcessBuilder("su", "-c", "whoami")
                .redirectErrorStream(true)
                .start()
            if (!process.waitFor(ROOT_CHECK_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                process.waitFor(1, TimeUnit.SECONDS)
                RootStatus.TIMEOUT
            } else {
                val output = process.inputStream.bufferedReader().use { it.readText() }
                classifyWhoami(output)
            }
        } catch (_: IOException) {
            RootStatus.NOT_ROOTED
        } catch (_: Exception) {
            RootStatus.ERROR
        } finally {
            process?.let { proc ->
                runCatching { proc.inputStream.close() }
                runCatching { proc.errorStream.close() }
                runCatching { proc.outputStream.close() }
            }
        }
    }

    internal fun classifyWhoami(output: String): RootStatus {
        val clean = output.trim()
        return when {
            clean.equals("root", ignoreCase = true) || clean == "0" -> RootStatus.GRANTED
            clean.isBlank() -> RootStatus.ERROR
            clean.equals("shell", ignoreCase = true) ||
                clean.matches(Regex("""u\d+(_a\d+)?""")) -> RootStatus.DENIED
            clean.contains("denied", ignoreCase = true) ||
                clean.contains("not allowed", ignoreCase = true) ||
                clean.contains("permission", ignoreCase = true) -> RootStatus.DENIED
            else -> RootStatus.ERROR
        }
    }

    internal fun isPermissionDeniedOutput(output: String): Boolean {
        val text = output.lowercase(Locale.ROOT)
        return text.contains("permission denied") ||
            text.contains("access denied") ||
            text.contains("not allowed") ||
            text.contains("operation not permitted") ||
            text.contains("not permitted")
    }

    /**
     * 读取当前 WiFi 连接信息。仅执行固定的系统命令，不接受外部输入。
     */
    fun getCurrentWifiInfo(): Result<WifiConnectionInfo> {
        return runRootCommand(command = "cmd wifi status", timeoutSeconds = 6).map { output ->
            val ssid = extractSsid(output).replace("\r", "").replace("\n", " ")
            // 优先取带 BSSID 标签的值，避免误取输出里的其他 MAC
            val labeledBssid = Regex("""BSSID:\s*([0-9a-fA-F]{2}(:[0-9a-fA-F]{2}){5})""")
                .find(output)?.groupValues?.get(1)
            val bssid = labeledBssid
                ?: Regex("""([0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}""").find(output)?.value.orEmpty()
            val stateLine = output.lineSequence().firstOrNull().orEmpty().trim()
            val state = when {
                stateLine.contains("disabled", ignoreCase = true) -> "disabled"
                stateLine.contains("enabled", ignoreCase = true) -> "enabled"
                else -> ""
            }
            val unknown = ssid.equals("<unknown ssid>", ignoreCase = true) ||
                ssid.equals("<empty>", ignoreCase = true)
            val connected = ssid.isNotBlank() && !unknown
            WifiConnectionInfo(
                ssid = if (connected) ssid else "",
                bssid = if (connected) bssid else "",
                state = state,
                connected = connected,
            )
        }
    }

    private fun extractSsid(output: String): String {
        val quoted = Regex("""SSID:\s*"([^"]*)"""").find(output)?.groupValues?.get(1)
        if (!quoted.isNullOrBlank()) return quoted
        val plain = Regex("""SSID:\s*([^,\r\n]+)""").find(output)?.groupValues?.get(1)?.trim()
        if (!plain.isNullOrBlank()) return plain
        return Regex("""connected to "([^"]*)"""").find(output)?.groupValues?.get(1).orEmpty()
    }

    /**
     * 手动切换后记录保护时间戳，由模块 control.sh 统一写入。
     */
    fun setManualTimestamp(epochSeconds: Long): Result<String> =
        runRootCommand("sh $CONTROL set-manual $epochSeconds", timeoutSeconds = 8)

    /**
     * 通过模块唯一入口切换 PPS（读取、写入、回读与保护时间由 control.sh 完成）。
     */
    fun controlAction(action: String): Result<String> = controlAction(action, "manual")

    /**
     * 指定来源的 PPS 写入。auto 动作会由 control.sh 在锁内复查手动保护。
     */
    fun controlAction(action: String, mode: String): Result<String> {
        if (action !in setOf("LOCK", "PAUSE", "TOGGLE") || mode !in setOf("manual", "auto")) {
            return Result.failure(IllegalArgumentException("无效的 PPS 动作或来源"))
        }
        return runRootCommand("sh $CONTROL action $action $mode", timeoutSeconds = 10)
    }

    /**
     * 一次 su 提交完整配置快照（tasks/places/settings）。
     * bundle 每行为 kind:base64，由 control.sh apply-all 校验后原子替换。
     * 通过 stdin 写入，避免超过内核单个 argv 参数 128KB 的限制。
     */
    fun applyConfigBundle(bundle: String, expectedVersion: Long? = null): Result<String> =
        runRootCommandWithInput(
            command = "sh $CONTROL apply-all" + (expectedVersion?.let { " $it" } ?: ""),
            input = bundle,
            timeoutSeconds = 30,
        )

    fun readConfigSnapshot(): Result<String?> = snapshotReply(
        runRootCommand(
            command = "if [ -f $CONTROL ]; then sh $CONTROL snapshot; " +
                "else echo 'ERR|module_missing'; exit 1; fi",
            timeoutSeconds = 15,
        ),
    )

    /** 只有已安装的旧模块明确不支持 snapshot 时才读旧文件。 */
    internal fun snapshotReply(result: Result<String>): Result<String?> = result.recoverCatching { error ->
        when (error.message) {
            "ERR|unknown_command" -> null
            "ERR|module_missing" -> error("未检测到 FreePPS 模块，请安装后刷新")
            else -> throw error
        }
    }

    internal fun testModuleTask(id: String): Result<String> {
        if (id.isBlank() || id.length > 4096 || id.any { it == '\r' || it == '\n' || it == '|' }) {
            return Result.failure(IllegalArgumentException("无效的任务 ID"))
        }
        return runRootCommandWithInput("sh $CONTROL task-run", "$id\n", timeoutSeconds = 10)
    }

    internal fun recheckModuleTasks(): Result<String> =
        runRootCommand("sh $CONTROL task-recheck", timeoutSeconds = 10)

    /**
     * 通用：通过 root 读取文件末尾内容。文件不存在时返回空内容而不是失败。
     */
    fun readRootFile(path: String, maxLines: Int = 500): Result<String> {
        val lines = maxLines.coerceIn(1, 5000)
        if (path.contains('\'')) {
            return Result.failure(IllegalArgumentException("路径包含非法字符"))
        }
        return runRootCommand(
            command = "if [ -f '$path' ]; then tail -n $lines '$path'; fi; true",
            timeoutSeconds = 6,
        )
    }

    /** 按时间顺序返回两代日志合计的最后 maxLines 行，保留字段首尾空格。 */
    fun readRootFileWithRotation(path: String, maxLines: Int = 500): Result<String> {
        val lines = maxLines.coerceIn(1, 5000)
        if (path.contains('\'')) {
            return Result.failure(IllegalArgumentException("路径包含非法字符"))
        }
        return runCatching {
            val output = executeRootCommand(
                command = "for file in '$path.1' '$path'; do " +
                    "if [ -e \"\$file\" ]; then tail -n $lines \"\$file\" || exit 1; fi; done",
                input = null,
                timeoutSeconds = 8,
            )
            output.trimEnd('\r', '\n').lines().takeLast(lines).joinToString("\n")
        }
    }

    /**
     * 通过 root 以 base64 读取文件原始字节，避免 su 输出的行尾裁剪破坏首尾空格。
     * 文件不存在时返回空字符串。
     */
    fun readRootFileBase64(path: String): Result<String> {
        if (path.contains('\'')) {
            return Result.failure(IllegalArgumentException("路径包含非法字符"))
        }
        return runRootCommand(
            // 保留 base64 的失败退出码，只有确实缺少旧文件时才返回空内容。
            command = "if [ -f '$path' ]; then base64 '$path'; " +
                "elif [ -e '$path' ] || [ -L '$path' ]; then exit 1; fi",
            timeoutSeconds = 10,
        ).mapCatching { encoded ->
            val clean = encoded.filterNot { it.isWhitespace() }
            if (clean.isEmpty()) {
                ""
            } else {
                val bytes = android.util.Base64.decode(clean, android.util.Base64.DEFAULT)
                String(bytes, Charsets.UTF_8)
            }
        }
    }

    internal fun runRootCommand(command: String, timeoutSeconds: Long): Result<String> = runCatching {
        executeRootCommand(command, input = null, timeoutSeconds = timeoutSeconds).trim()
    }

    internal fun runRootCommandWithInput(
        command: String,
        input: String,
        timeoutSeconds: Long,
    ): Result<String> = runCatching {
        executeRootCommand(command, input, timeoutSeconds).trim()
    }

    private fun startRootProcess(command: String): Process = try {
        ProcessBuilder("su", "-c", command)
            .redirectErrorStream(true)
            .start()
    } catch (_: IOException) {
        // su 不存在：未安装 Root，而不是“权限被拒绝”
        throw RootAccessException(RootStatus.NOT_ROOTED)
    }

    private fun executeRootCommand(command: String, input: String?, timeoutSeconds: Long): String {
        val process = startRootProcess(command)

        // 并发读取输出，避免日志较大时管道写满导致 waitFor 超时
        val readOutput = FutureTask {
            process.inputStream.bufferedReader().use { it.readText() }
        }
        val reader = thread(isDaemon = true, name = "root-command-reader", block = readOutput::run)
        val writer = input?.let { payload ->
            thread(isDaemon = true, name = "root-command-writer") {
                runCatching {
                    process.outputStream.bufferedWriter().use { stream ->
                        stream.write(payload)
                        stream.flush()
                    }
                }
            }
        }

        if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            // 超时后强制结束 su 及其子进程，且不返回任何部分输出
            process.destroyForcibly()
            process.waitFor(2, TimeUnit.SECONDS)
            runCatching { process.inputStream.close() }
            runCatching { process.outputStream.close() }
            reader.join(1000)
            writer?.join(1000)
            throw RootAccessException(
                RootStatus.TIMEOUT,
                "Root 授权超时（${timeoutSeconds}s）：请解锁屏幕，在 Root 管理器弹窗中点击“允许”；若已授权仍超时，请稍后重试。",
            )
        }
        writer?.join(2000)
        reader.join(3000)
        if (reader.isAlive) {
            error("Root 命令输出读取超时")
        }

        val output = readOutput.get()
        val exitCode = process.exitValue()
        if (exitCode != 0) {
            val raw = output.trim()
            if (isPermissionDeniedOutput(raw)) {
                throw RootAccessException(RootStatus.DENIED)
            }
            // 保留模块脚本自己的 ERR|... 回执，上层据此区分模块缺失 / 禁用等状态
            error(raw.ifBlank { "Root 命令执行失败（退出码 $exitCode）" })
        }
        return output
    }
}
