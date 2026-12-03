package me.freepps.tile.util

import java.util.concurrent.TimeUnit

object RootUtils {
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
}
