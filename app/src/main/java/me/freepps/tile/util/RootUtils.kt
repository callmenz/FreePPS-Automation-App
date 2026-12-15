package me.freepps.tile.util

import me.freepps.tile.model.WifiConnectionInfo
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

object RootUtils {
    private const val MODULE_DIR = "/data/adb/modules/FreePPS"
    private const val CONTROL = "$MODULE_DIR/control.sh"

    fun isRootAvailable(): Boolean {
        return try {
            val process = ProcessBuilder("su", "-c", "whoami")
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(3, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return false
            }
            val output = process.inputStream.bufferedReader().readText().trim()
            output.equals("root", ignoreCase = true)
        } catch (_: Exception) {
            false
        }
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

    private fun executeRootCommand(command: String, input: String?, timeoutSeconds: Long): String {
        val process = ProcessBuilder("su", "-c", command)
            .redirectErrorStream(true)
            .start()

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
            error("Root 命令执行超时（${timeoutSeconds}s）")
        }
        writer?.join(2000)
        reader.join(3000)
        if (reader.isAlive) {
            error("Root 命令输出读取超时")
        }

        val output = readOutput.get()
        val exitCode = process.exitValue()
        if (exitCode != 0) {
            error(output.trim().ifBlank { "Root 命令执行失败（退出码 $exitCode）" })
        }
        return output
    }
}
