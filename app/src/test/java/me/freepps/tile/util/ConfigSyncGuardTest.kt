package me.freepps.tile.util

import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.model.TaskAction
import me.freepps.tile.model.TaskTrigger
import me.freepps.tile.model.TaskUiModel
import me.freepps.tile.util.ModuleConfigExporter.ExportFailure
import me.freepps.tile.util.ModuleConfigExporter.ModuleSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigSyncGuardTest {
    private val original = ModuleSnapshot(
        tasksRaw = "1|1|TIME||08:00||LOCK|上班\n",
        placesRaw = "office|公司|Work|02:00:00:00:00:01|0\n",
        settingsRaw = "travel_mode=0\nmanual_protect=60\n",
        version = 3,
    )
    private val target = original.copy(tasksRaw = original.tasksRaw.replace("08:00", "09:00"))

    @Test
    fun concurrentEditsStopBeforeAnotherWrite() {
        val changes = listOf(
            original.copy(tasksRaw = original.tasksRaw.replace("LOCK", "PAUSE")),
            original.copy(placesRaw = original.placesRaw.replace("Work", "Guest")),
            original.copy(settingsRaw = "travel_mode=1\nmanual_protect=60\n"),
            original.copy(placesRaw = original.placesRaw.replace("02:00:00:00:00:01", "")),
        )
        for (changed in changes) {
            val error = assertThrows(ExportFailure::class.java) {
                ConfigSyncGuard(original.syncStamp, target.syncStamp).needsWrite(changed, target)
            }
            assertFalse(error.retryable)
        }
    }

    @Test
    fun autoCollectedBssidAndProtectionChangeAreSafeToMerge() {
        val changed = original.copy(
            placesRaw = original.placesRaw.replace("01|0", "01,02:00:00:00:00:02|0"),
            settingsRaw = "travel_mode=0\nmanual_protect=120\n",
            version = 5,
        )
        val desired = changed.copy(tasksRaw = target.tasksRaw)
        assertTrue(ConfigSyncGuard(original.syncStamp, null).needsWrite(changed, desired))
        assertFalse(ConfigSyncGuard(original.syncStamp, target.syncStamp).needsWrite(desired, desired))
    }

    @Test
    fun strictBssidChangesRequireResolution() {
        val strict = original.copy(placesRaw = original.placesRaw.replace("|0\n", "|1\n"))
        val changed = strict.copy(placesRaw = strict.placesRaw.replace("01|1", "01,02:00:00:00:00:02|1"))
        assertThrows(ExportFailure::class.java) {
            ConfigSyncGuard(strict.syncStamp, null).needsWrite(changed, target)
        }
    }

    @Test
    fun lostReceiptConfirmsIdenticalContentWithoutPublishingAnotherRevision() {
        val recovered = ConfigSyncGuard(original.syncStamp, target.syncStamp)
        assertFalse(recovered.needsWrite(target.copy(version = 17), target))
        // 上一次写入已经落盘，此时用户又把时间改回原值。
        assertTrue(recovered.needsWrite(target.copy(version = 17), original))
        // 上一次写入未落盘，仍可以按原始基线重试。
        assertTrue(recovered.needsWrite(original, target))
    }

    @Test
    fun upgradeFromLocalSignaturePreservesEscapesAndExcludesDisabledOrphans() {
        val place = PlaceUiModel("office", "公司", "楼上|WiFi:🏢", emptyList(), false)
        val task = TaskUiModel(1L, "上班", true, TaskTrigger.TIME, emptySet(), "08:00", null, TaskAction.LOCK)
        val orphan = task.copy(id = 2L, enabled = false, time = "", trigger = TaskTrigger.WIFI_CONNECT)
        val key = configSignature(listOf(place), listOf(task, orphan), false)
        val expected = original.copy(placesRaw = "office|公司|楼上%7CWiFi:🏢||0\n")
        assertEquals(expected.syncStamp, legacyModuleBase(key))
        assertEquals("0:0:5:false", configSignature(emptyList(), emptyList(), false))
        assertEquals(ModuleSnapshot("", "", "").syncStamp, legacyModuleBase("0:0:5:false"))
        val guard = ConfigSyncGuard(legacyModuleBase(key), null)
        val learned = expected.copy(placesRaw = expected.placesRaw.replace("||0", "|02:00:00:00:00:01|0"))
        assertTrue(guard.needsWrite(learned, target))
        assertThrows(ExportFailure::class.java) { guard.needsWrite(original, target) }
    }

    @Test
    fun invalidOrMissingBaselineCannotSilentlyOverwriteStoredContent() {
        val error = assertThrows(ExportFailure::class.java) { legacyModuleBase("5:short") }
        assertFalse(error.retryable)
        val guard = ConfigSyncGuard(null, null)
        assertThrows(ExportFailure::class.java) { guard.needsWrite(original, target) }
        assertTrue(guard.needsWrite(ModuleSnapshot("", "", "", 0), target))
        assertFalse(guard.needsWrite(target, target))
    }

    @Test
    fun missingStoredConfigurationIsDifferentFromAnOldUnversionedSnapshot() {
        val guard = ConfigSyncGuard(original.syncStamp, null)
        assertThrows(ExportFailure::class.java) {
            guard.needsWrite(ModuleSnapshot("", "", "", 0), target)
        }
        assertFalse(guard.needsWrite(original.copy(version = null), original))
    }

    @Test
    fun onlyAnUnsupportedCommandMayFallBackToLegacyFiles() {
        fun failed(reason: String) = RootUtils.snapshotReply(Result.failure(IllegalStateException(reason)))
        assertEquals(null, failed("ERR|unknown_command").getOrThrow())
        assertTrue(failed("ERR|module_missing").isFailure)
        assertTrue(failed("ERR|read_failed").isFailure)
        assertTrue(failed("Root 命令执行超时").isFailure)
        val empty = "tasks:\nplaces:\nsettings:\nversion:0"
        assertEquals(empty, RootUtils.snapshotReply(Result.success(empty)).getOrThrow())
    }

    @Test
    fun oldModuleIsRecheckedBeforeWritingEvenIfOnlyProtectionChanged() {
        val legacy = original.copy(version = null)
        val guard = ConfigSyncGuard(original.syncStamp, null)
        guard.verifyLegacySnapshot(legacy) { Result.success(legacy) }
        for (changed in listOf(target.copy(version = null), legacy.copy(settingsRaw = "manual_protect=120\n"))) {
            val failure = assertThrows(ExportFailure::class.java) {
                guard.verifyLegacySnapshot(legacy) { Result.success(changed) }
            }
            assertTrue(failure.retryable)
        }
        assertThrows(ExportFailure::class.java) {
            guard.verifyLegacySnapshot(legacy) { Result.failure(IllegalStateException("读取失败")) }
        }
    }

    @Test
    fun versionedModuleUsesItsLockedVersionCheckWithoutAnotherRead() {
        ConfigSyncGuard(original.syncStamp, null).verifyLegacySnapshot(original) {
            error("新版模块不应额外读取配置")
        }
    }

    @Test
    fun nonZeroExitAndExplicitErrorReceiptUseTheSamePolicy() {
        for (code in listOf("config_changed", "lock_timeout", "read_failed", "write_failed")) {
            assertTrue(ModuleConfigExporter.applyFailure("ERR|$code").retryable)
        }
        for (code in listOf("config_invalid|tasks", "payload_too_large", "disabled", "missing_kind")) {
            assertFalse(ModuleConfigExporter.applyFailure("ERR|$code").retryable)
        }
        assertEquals(false, ModuleConfigExporter.applyFailure("ERR|unknown_command").retryable)
    }
}
