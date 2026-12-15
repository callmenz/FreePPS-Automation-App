package me.freepps.tile.util

import android.content.Context
import android.util.AtomicFile
import java.io.File

object DebugCommandStore {
    private fun write(context: Context, text: String): Boolean = runCatching {
        val result = AtomicFile(File(context.filesDir, "debug_cli/result.txt"))
        val output = result.startWrite()
        try {
            output.write(text.toByteArray(Charsets.UTF_8))
            result.finishWrite(output)
        } catch (e: Exception) {
            result.failWrite(output)
            throw e
        }
        true
    }.getOrDefault(false)

    fun begin(context: Context, command: String): Boolean =
        write(context, "RUNNING|v2|$command\n")

    fun writeResult(
        context: Context,
        command: String,
        lines: List<String>,
        success: Boolean,
        errorCode: String? = null,
        durationMs: Long = 0,
    ) {
        write(context, buildString {
            if (success) {
                append("OK|v2|").append(command).append('\n')
                lines.forEach { append(it).append('\n') }
            } else {
                val message = lines.firstOrNull().orEmpty().replace('\n', ' ').replace('\r', ' ')
                append("ERR|").append(errorCode ?: "UNKNOWN").append('|').append(message).append('\n')
            }
            append("END|").append(if (success) "OK" else "ERR").append('|').append(durationMs).append('\n')
        })
    }

    fun writeError(context: Context, command: String, code: String, message: String) {
        writeResult(context, command, listOf(message), success = false, errorCode = code)
    }
}
