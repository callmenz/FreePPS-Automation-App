package me.freepps.tile.util

import me.freepps.tile.util.ModuleConfigExporter.ListenerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenerStatusTest {
    @Test
    fun knownStatesDoNotRequireAnotherRootCommand() {
        val states = mapOf(
            "running" to ListenerStatus.RUNNING,
            "disabled" to ListenerStatus.DISABLED,
            "stopped" to ListenerStatus.STOPPED,
            "stale" to ListenerStatus.STOPPED,
            "missing" to ListenerStatus.MODULE_MISSING,
        )
        for ((reply, expected) in states) {
            val result = ModuleConfigExporter.listenerStatus(Result.success(reply)) {
                error("已有有效回执，不应再次调用 Root")
            }
            assertEquals(expected, result.getOrThrow())
        }
    }

    @Test
    fun readFailureIsNotTreatedAsAStoppedListenerOrAMissingModule() {
        val failure = Result.failure<String>(IllegalStateException("读取超时"))
        assertEquals(
            ListenerStatus.ROOT_UNAVAILABLE,
            ModuleConfigExporter.listenerStatus(failure) { false }.getOrThrow(),
        )
        assertTrue(ModuleConfigExporter.listenerStatus(failure) { true }.isFailure)
        assertTrue(ModuleConfigExporter.listenerStatus(Result.success("")) { true }.isFailure)
    }
}
