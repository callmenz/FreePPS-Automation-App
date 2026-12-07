package me.freepps.tile.util

import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

object RootUtils {
    const val WIFI_PROBE_LOG_PATH = "/data/adb/modules/FreePPS/logs/wifi_probe.log"
    const val WIFI_PROBE_EXPORT_PATH = "/sdcard/Download/FreePPS_wifi_probe.log"
    private const val WIFI_PROBE_SCRIPT_PATH = "/data/adb/modules/FreePPS/wifi_probe.sh"
    private const val WIFI_PROBE_DISABLE_PATH = "/data/adb/modules/FreePPS/wifi_probe.disabled"
    private const val WIFI_PROBE_PID_PATH = "/data/adb/modules/FreePPS/wifi_probe.pid"
    private const val WIFI_PROBE_INTERVAL_PATH = "/data/adb/modules/FreePPS/wifi_probe.interval"
    const val DEFAULT_WIFI_PROBE_INTERVAL = 30

    fun isRootAvailable(): Boolean {
        return try {
            val process = ProcessBuilder("su", "-c", "whoami")
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(3, TimeUnit.SECONDS)
            if (!finished) {
                process.destroy()
                return false
            }
            val output = process.inputStream.bufferedReader().readText().trim()
            output.equals("root", ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }




    /**
     * 连续采样状态：running / disabled / stopped。
     */
    fun getWifiProbeStatus(): Result<String> {
        return runRootCommand(
            command = "if [ -f $WIFI_PROBE_DISABLE_PATH ]; then echo disabled; " +
                "elif [ -f $WIFI_PROBE_PID_PATH ] && kill -0 \$(cat $WIFI_PROBE_PID_PATH 2>/dev/null) 2>/dev/null; then echo running; " +
                "else echo stopped; fi",
            timeoutSeconds = 6,
        )
    }

    /**
     * 恢复后台连续采样。停止标记会被清除。
     */
    fun startWifiProbe(): Result<String> {
        return runRootCommand(
            command = "rm -f $WIFI_PROBE_DISABLE_PATH; " +
                "nohup sh $WIFI_PROBE_SCRIPT_PATH >/dev/null 2>&1 & " +
                "sleep 0.5; echo started",
            timeoutSeconds = 8,
        )
    }

    /**
     * 停止后台连续采样；已写入的日志保留。
     */
    fun stopWifiProbe(): Result<String> {
        return runRootCommand(
            command = "touch $WIFI_PROBE_DISABLE_PATH; " +
                "kill \$(cat $WIFI_PROBE_PID_PATH 2>/dev/null) 2>/dev/null; echo stopped",
            timeoutSeconds = 6,
        )
    }



    fun getWifiProbeInterval(): Result<Int> {
        return runRootCommand(
            command = "if [ -f $WIFI_PROBE_INTERVAL_PATH ]; then cat $WIFI_PROBE_INTERVAL_PATH; " +
                "else echo $DEFAULT_WIFI_PROBE_INTERVAL; fi",
            timeoutSeconds = 6,
        ).map { output ->
            output.trim().toIntOrNull()
                ?.coerceIn(10, 3600)
                ?: DEFAULT_WIFI_PROBE_INTERVAL
        }
    }

    fun setWifiProbeInterval(seconds: Int): Result<String> {
        val value = seconds.coerceIn(10, 3600)
        return runRootCommand(
            command = "printf '%s' $value > $WIFI_PROBE_INTERVAL_PATH && echo $value",
            timeoutSeconds = 6,
        )
    }

    /**
     * 如果连续采样正在运行，重启一次以立即应用新的采样间隔。
     */
    fun restartWifiProbeIfRunning(): Result<String> {
        val status = getWifiProbeStatus().getOrNull()?.trim()
        if (status != "running") return Result.success("not running")
        return stopWifiProbe().mapCatching {
            startWifiProbe().getOrThrow()
        }
    }

    /**
     * 清空模块 WiFi 诊断日志。
     */
    fun clearWifiProbeLog(): Result<String> {
        return runRootCommand(
            command = "printf '' > $WIFI_PROBE_LOG_PATH && echo cleared",
            timeoutSeconds = 6,
        )
    }

    /**
     * 将模块日志复制到下载目录，便于用文件管理器或 adb 取出。
     */
    fun exportWifiProbeLog(): Result<String> {
        return runRootCommand(
            command = "cp -f $WIFI_PROBE_LOG_PATH $WIFI_PROBE_EXPORT_PATH && " +
                "chmod 0644 $WIFI_PROBE_EXPORT_PATH && echo exported",
            timeoutSeconds = 10,
        )
    }

    /**
     * 读取模块采集的 WiFi 诊断日志。
     * 命令与路径固定，不接受外部输入。
     */
    fun readWifiProbeLog(maxLines: Int = 1000): Result<String> {
        val lines = maxLines.coerceIn(1, 5000)
        return runRootCommand(
            command = "tail -n $lines $WIFI_PROBE_LOG_PATH",
            timeoutSeconds = 6,
        )
    }

    /**
     * 立即触发一次模块侧 WiFi 采样，供诊断页面手动使用。
     */
    fun runWifiProbeOnce(): Result<String> {
        return runRootCommand(
            command = "sh $WIFI_PROBE_SCRIPT_PATH once",
            timeoutSeconds = 15,
        )
    }

    internal fun runRootCommand(command: String, timeoutSeconds: Long): Result<String> = runCatching {
        val process = ProcessBuilder("su", "-c", command)
            .redirectErrorStream(true)
            .start()

        // 并发读取输出，避免日志较大时管道写满导致 waitFor 超时
        val outputBuffer = StringBuilder()
        val reader = thread(isDaemon = true, name = "root-command-reader") {
            runCatching {
                process.inputStream.bufferedReader().use { stream ->
                    outputBuffer.append(stream.readText())
                }
            }
        }

        if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            process.destroy()
            reader.join(500)
            error("Root 命令执行超时")
        }
        reader.join(1500)

        val output = outputBuffer.toString().trim()
        if (process.exitValue() != 0) {
            error(output.ifBlank { "Root 命令执行失败（退出码 ${process.exitValue()}）" })
        }
        output
    }
}

