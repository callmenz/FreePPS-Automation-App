package me.freepps.tile.util

import android.content.Context
import java.io.File
import java.security.MessageDigest

/**
 * CLI 调试入口的 token 与结果文件存储。
 *
 * token 保存在 App 私有目录，结果文件放在 external files dir，
 * 方便 adb shell 直接读取，无需 run-as。
 */
object DebugCommandStore {
    private const val TOKEN_DIR = "debug_cli"
    private const val TOKEN_FILE = "token"
    private const val RESULT_DIR = "debug_cli"
    private const val RESULT_FILE = "result.txt"

    private fun tokenFile(context: Context): File =
        File(context.filesDir, "$TOKEN_DIR/$TOKEN_FILE")

    private fun resultFile(context: Context): File? =
        context.getExternalFilesDir(null)?.let { File(it, "$RESULT_DIR/$RESULT_FILE") }

    fun getOrCreateToken(context: Context): Result<String> = runCatching {
        val file = tokenFile(context)
        file.parentFile?.mkdirs()
        if (!file.exists()) {
            val value = java.util.UUID.randomUUID().toString().replace("-", "")
            file.writeText(value)
            file.setReadable(false, false)
            file.setWritable(false, false)
            file.setExecutable(false, false)
            file.setReadable(true, true)
            file.setWritable(true, true)
        }
        file.readText().trim().also {
            require(it.isNotBlank()) { "debug token 为空" }
        }
    }

    fun validateToken(context: Context, supplied: String?): Boolean {
        if (supplied.isNullOrBlank()) return false
        val expected = getOrCreateToken(context).getOrNull() ?: return false
        return constantTimeEquals(supplied, expected)
    }

    fun resultPath(context: Context): String? = resultFile(context)?.absolutePath

    fun begin(context: Context, command: String): Boolean {
        val file = resultFile(context) ?: return false
        return runCatching {
            file.parentFile?.mkdirs()
            file.writeText("RUNNING|v1|$command\n")
            true
        }.getOrDefault(false)
    }

    fun writeResult(
        context: Context,
        command: String,
        lines: List<String>,
        success: Boolean,
        errorCode: String? = null,
        durationMs: Long = 0,
    ) {
        val file = resultFile(context) ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val header = if (success) {
                "OK|v1|$command"
            } else {
                "ERR|${errorCode ?: "UNKNOWN"}|${lines.firstOrNull().orEmpty()}"
            }
            val body = if (success) lines else lines.drop(1)
            file.writeText(buildString {
                append(header).append('\n')
                body.forEach { append(it).append('\n') }
                append("END|").append(if (success) "OK" else "ERR").append('|').append(durationMs).append('\n')
            })
        }
    }

    fun writeError(context: Context, command: String, code: String, message: String) {
        writeResult(
            context = context,
            command = command,
            lines = listOf(message),
            success = false,
            errorCode = code,
        )
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        val aBytes = a.toByteArray(Charsets.UTF_8)
        val bBytes = b.toByteArray(Charsets.UTF_8)
        val digestA = MessageDigest.getInstance("SHA-256").digest(aBytes)
        val digestB = MessageDigest.getInstance("SHA-256").digest(bBytes)
        var diff = digestA.size xor digestB.size
        for (i in digestA.indices) {
            diff = diff or (digestA[i].toInt() xor digestB[i].toInt())
        }
        return diff == 0
    }
}
