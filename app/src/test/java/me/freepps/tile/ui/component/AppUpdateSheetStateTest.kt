package me.freepps.tile.ui.component

import me.freepps.tile.update.UpdateOutcome
import me.freepps.tile.update.UpdateUiState
import me.freepps.tile.util.ReleaseVersion
import me.freepps.tile.util.UpdateRelease
import me.freepps.tile.util.UpdateTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateSheetStateTest {
    @Test
    fun keepsTargetSelectorAfterOneReleaseIsIgnored() {
        val appRelease = release(UpdateTarget.APP)
        val moduleRelease = release(UpdateTarget.MODULE)
        val state = UpdateUiState(
            app = UpdateOutcome.Ignored(appRelease),
            module = UpdateOutcome.Available(moduleRelease),
        )

        assertTrue(state.shouldShowTargetSelector())
    }

    @Test
    fun hidesTargetSelectorWhileAnUpdateOperationIsInProgress() {
        val appRelease = release(UpdateTarget.APP)
        val moduleRelease = release(UpdateTarget.MODULE)
        val state = UpdateUiState(
            app = UpdateOutcome.Downloading(appRelease, downloadedBytes = 2, totalBytes = 10),
            module = UpdateOutcome.Available(moduleRelease),
        )

        assertFalse(state.shouldShowTargetSelector())
    }

    @Test
    fun retainsCurrentVersionsForBothUpdateTargets() {
        val appVersion = ReleaseVersion("1.7.6", 2026121705)
        val moduleVersion = ReleaseVersion("1.7.5", 2026121603)
        val state = UpdateUiState(
            currentVersions = mapOf(
                UpdateTarget.APP to appVersion,
                UpdateTarget.MODULE to moduleVersion,
            ),
        )

        assertEquals(appVersion, state.currentVersions[UpdateTarget.APP])
        assertEquals(moduleVersion, state.currentVersions[UpdateTarget.MODULE])
        assertNull(UpdateUiState().currentVersions[UpdateTarget.APP])
    }

    @Test
    fun progressPercentageIsBoundedAndUnknownForInvalidTotals() {
        val release = release(UpdateTarget.APP)

        assertEquals(0, UpdateOutcome.Downloading(release, 0, 100).progressPercent)
        assertEquals(45, UpdateOutcome.Downloading(release, 45, 100).progressPercent)
        assertEquals(100, UpdateOutcome.Downloading(release, 120, 100).progressPercent)
        assertNull(UpdateOutcome.Downloading(release, 10, 0).progressPercent)
        assertNull(UpdateOutcome.Downloading(release, 10, -1).progressPercent)
    }

    private fun release(target: UpdateTarget) = UpdateRelease(
        target = target,
        tagName = "2026121801-1.0.1",
        version = ReleaseVersion("1.0.1", 2026121801),
        publishedAt = "",
        pageUrl = "https://github.com/${target.repository}/releases/tag/2026121801-1.0.1",
        notes = "",
        asset = null,
    )
}
