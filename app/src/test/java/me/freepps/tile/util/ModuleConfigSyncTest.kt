package me.freepps.tile.util

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import me.freepps.tile.data.AppPreferences.LoadResult
import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.model.TaskAction
import me.freepps.tile.model.TaskTrigger
import me.freepps.tile.model.TaskUiModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleConfigSyncTest {
    @Test
    fun revertingDuringAnInFlightExportResubmitsTheOriginalConfig() = runBlocking {
        val workerScope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val started = CompletableDeferred<Unit>()
            val finishFirst = CompletableDeferred<Unit>()
            val confirmedLast = CompletableDeferred<Unit>()
            val written = mutableListOf<String>()
            val errors = mutableListOf<String>()
            var confirmed = "off"
            var pending = false
            val worker = ConfigSyncWorker(
                scope = workerScope,
                isConfirmed = { it == confirmed && !pending },
                begin = { pending = true; true },
                export = { config, _ ->
                    if (config.travelMode) {
                        started.complete(Unit)
                        finishFirst.await()
                    }
                    written += config.key
                    Result.success(ModuleConfigExporter.ExportOutcome(applied = true))
                },
                confirm = { key ->
                    confirmed = key
                    pending = false
                    if (key == "off") confirmedLast.complete(Unit)
                    true
                },
                reportError = { errors += it },
            )

            worker.submit(ModuleConfigSync.Config("on", emptyList(), emptyList(), true))
            withTimeout(5_000) { started.await() }
            worker.submit(ModuleConfigSync.Config("off", emptyList(), emptyList(), false))
            finishFirst.complete(Unit)
            withTimeout(5_000) { confirmedLast.await() }
            assertEquals(listOf("on", "off"), written)
            assertEquals("off", confirmed)
            assertEquals(emptyList<String>(), errors)
        } finally {
            workerScope.cancel()
        }
    }

    @Test
    fun pendingTravelChoiceSurvivesBootstrapRetryIncludingExplicitOff() {
        assertTrue(ModuleConfigSync.bootstrapTravelMode(imported = false, pending = true))
        assertFalse(ModuleConfigSync.bootstrapTravelMode(imported = true, pending = false))
        assertTrue(ModuleConfigSync.bootstrapTravelMode(imported = true, pending = null))
        assertFalse(ModuleConfigSync.bootstrapTravelMode(imported = null, pending = null))
    }

    @Test
    fun staleDebugRetryCannotReuseTasksAfterLocalEdits() {
        val task = TaskUiModel(1L, "上班", true, TaskTrigger.TIME, emptySet(), "08:00", null, TaskAction.LOCK)
        val places = LoadResult(emptyList<PlaceUiModel>())
        val tasks = LoadResult(listOf(task))
        val request = ModuleConfigSync.Config("old", places.items, tasks.items, false)
        assertTrue(request.matchesStored(places, tasks, false))
        assertFalse(request.matchesStored(places, LoadResult(listOf(task.copy(time = "09:00"))), false))
        assertFalse(request.matchesStored(places, tasks, true))
        assertFalse(request.matchesStored(places.copy(corrupted = true), tasks, false))
        assertFalse(request.matchesStored(places, tasks.copy(corrupted = true), false))
    }

    @Test
    fun temporaryFailureStopsAfterThreeAttempts() = verifyFailedExport(retryable = true, expectedAttempts = 3)

    @Test
    fun invalidConfigurationStopsImmediately() = verifyFailedExport(retryable = false, expectedAttempts = 1)

    private fun verifyFailedExport(retryable: Boolean, expectedAttempts: Int) = runBlocking {
        val workerScope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            var attempts = 0
            val failure = CompletableDeferred<String>()
            val worker = ConfigSyncWorker(
                scope = workerScope,
                isConfirmed = { false },
                begin = { true },
                export = { _, _ ->
                    attempts++
                    Result.failure(ModuleConfigExporter.ExportFailure("提交失败", retryable))
                },
                confirm = { error("不能确认失败的写入") },
                reportError = { failure.complete(it) },
            )
            worker.submit(ModuleConfigSync.Config("pending", emptyList(), emptyList(), false))
            assertEquals("提交失败", withTimeout(5_000) { failure.await() })
            assertEquals(expectedAttempts, attempts)
        } finally {
            workerScope.cancel()
        }
    }

    @Test
    fun bssidsFromAnotherPlaceOrAnotherNetworkAreExcluded() {
        val place = PlaceUiModel(
            id = "office",
            name = "Office",
            ssid = "SameWiFi",
            bssids = listOf("02:00:00:00:00:01"),
            bssidCheck = true,
        )
        val modulePlaces = listOf(
            ModuleConfigExporter.ModulePlace("home", "SameWiFi", listOf("02:00:00:00:00:02")),
            ModuleConfigExporter.ModulePlace("office", "OldWiFi", listOf("02:00:00:00:00:03")),
            ModuleConfigExporter.ModulePlace("office", "SameWiFi", listOf("02:00:00:00:00:04")),
        )
        assertEquals(
            listOf("02:00:00:00:00:01", "02:00:00:00:00:04"),
            ModuleConfigExporter.unionBssids(place.id, place, modulePlaces),
        )
    }
}
