package me.freepps.tile.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import me.freepps.tile.R
import me.freepps.tile.ui.theme.LocalFreePPSColors
import me.freepps.tile.update.UpdateOutcome
import me.freepps.tile.update.UpdateUiState
import me.freepps.tile.util.UpdateParser
import me.freepps.tile.util.UpdateRelease
import me.freepps.tile.util.UpdateTarget

@Composable
fun AppUpdateSheet(
    show: Boolean,
    state: UpdateUiState,
    onDismiss: () -> Unit,
    onPrimary: () -> Unit,
    onIgnore: () -> Unit,
    onSelectTarget: (UpdateTarget) -> Unit,
    onOpenRelease: () -> Unit,
) {
    if (!show) return
    val colors = LocalFreePPSColors.current
    val selectedTarget = state.selectedTarget
    val selectedOutcome = if (selectedTarget == UpdateTarget.APP) state.app else state.module
    val release = selectedOutcome.releaseOrNull()
    val showTargetSelector = state.shouldShowTargetSelector()
    val primaryText = when (selectedOutcome) {
        is UpdateOutcome.Checking -> stringResource(R.string.update_checking)
        is UpdateOutcome.Downloading -> stringResource(R.string.update_cancel_download)
        is UpdateOutcome.Verifying -> stringResource(R.string.update_verifying)
        is UpdateOutcome.Available -> if (selectedOutcome.release.isDownloadVerifiable()) {
            stringResource(R.string.update_download)
        } else {
            stringResource(R.string.update_open_release)
        }
        is UpdateOutcome.Failed -> when {
            release == null -> stringResource(R.string.update_retry_check)
            release.isDownloadVerifiable() -> stringResource(R.string.update_retry_download)
            else -> stringResource(R.string.update_open_release)
        }
        is UpdateOutcome.Downloaded -> if (selectedTarget == UpdateTarget.APP) {
            stringResource(R.string.update_install)
        } else {
            stringResource(R.string.update_save_module)
        }
        is UpdateOutcome.AwaitingStoragePermission -> stringResource(R.string.update_permission_required)
        is UpdateOutcome.AwaitingSafLocation -> stringResource(R.string.update_choose_location)
        is UpdateOutcome.AwaitingInstallPermission -> stringResource(R.string.update_install)
        is UpdateOutcome.Exported -> stringResource(R.string.update_open_saved)
        is UpdateOutcome.InstallerLaunched -> stringResource(R.string.update_close)
        else -> stringResource(R.string.update_retry_check)
    }
    val primaryEnabled = selectedOutcome !is UpdateOutcome.Checking &&
        selectedOutcome !is UpdateOutcome.Verifying &&
        selectedOutcome !is UpdateOutcome.AwaitingStoragePermission

    AppBottomSheet(show = show, onDismiss = onDismiss) {
        SheetHeader(
            title = stringResource(R.string.update_sheet_title),
            onClose = onDismiss,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            UpdateTargetSummary(
                target = UpdateTarget.APP,
                outcome = state.app,
                modifier = Modifier.weight(1f),
            )
            UpdateTargetSummary(
                target = UpdateTarget.MODULE,
                outcome = state.module,
                modifier = Modifier.weight(1f),
            )
        }

        if (showTargetSelector) {
            Row(
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                UpdateTargetChip(
                    label = stringResource(R.string.update_app),
                    selected = selectedTarget == UpdateTarget.APP,
                    onClick = { onSelectTarget(UpdateTarget.APP) },
                    modifier = Modifier.weight(1f),
                )
                UpdateTargetChip(
                    label = stringResource(R.string.update_module),
                    selected = selectedTarget == UpdateTarget.MODULE,
                    onClick = { onSelectTarget(UpdateTarget.MODULE) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            statusText(selectedOutcome)?.let { status ->
                Text(
                    text = status,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = outcomeColor(selectedOutcome, colors),
                )
            }
            when (selectedOutcome) {
                is UpdateOutcome.Failed -> selectedOutcome.message.takeIf { it.isNotBlank() }?.let {
                    Text(it, fontSize = 12.sp, color = colors.danger)
                }
                is UpdateOutcome.AwaitingSafLocation -> Text(
                    text = stringResource(R.string.update_storage_help),
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                )
                is UpdateOutcome.AwaitingInstallPermission -> Text(
                    text = stringResource(R.string.update_install_permission_help),
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                )
                else -> Unit
            }
            if (release != null) {
                Text(
                    text = stringResource(R.string.update_version, release.version.name),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                )
                val currentVersion = state.currentVersions[selectedTarget]?.name
                    ?: stringResource(R.string.update_unknown_version)
                Text(
                    text = stringResource(
                        R.string.update_version_transition,
                        currentVersion,
                        release.version.name,
                    ),
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                )
                Text(
                    text = stringResource(R.string.update_release_tag, release.tagName),
                    fontSize = 11.5.sp,
                    color = colors.textSecondary,
                )
                val publishedAt = UpdateParser.formatPublishedAt(release.publishedAt)
                Text(
                    text = stringResource(
                        R.string.update_published_at,
                        publishedAt.ifBlank { stringResource(R.string.update_unknown_time) },
                    ),
                    fontSize = 11.5.sp,
                    color = colors.textSecondary,
                )
                val releasePageDescription = stringResource(R.string.update_open_release_page)
                Box(
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onOpenRelease)
                        .semantics { contentDescription = releasePageDescription },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = releasePageDescription,
                        modifier = Modifier.padding(horizontal = 8.dp),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = TextDecoration.Underline,
                        color = colors.primary,
                    )
                }
                release.asset?.let { asset ->
                    if (asset.sizeBytes > 0L) {
                        Text(
                            text = stringResource(
                                R.string.update_file_size,
                                UpdateParser.formatSize(asset.sizeBytes),
                            ),
                            fontSize = 11.5.sp,
                            color = colors.textSecondary,
                        )
                    }
                }
                if (!release.isDownloadVerifiable()) {
                    Text(
                        text = stringResource(R.string.update_no_verified_asset),
                        fontSize = 12.sp,
                        color = colors.textSecondary,
                    )
                }
                val notes = UpdateParser.formatNotes(release.notes)
                Text(
                    text = stringResource(R.string.update_release_notes),
                    modifier = Modifier.padding(top = 4.dp),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textSecondary,
                )
                Text(
                    text = notes.ifBlank { stringResource(R.string.update_no_notes) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp)
                        .verticalScroll(rememberScrollState()),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = colors.textPrimary,
                )
            }
            if (selectedOutcome is UpdateOutcome.Downloading) {
                val percentage = selectedOutcome.progressPercent
                if (percentage == null) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.primary,
                        trackColor = colors.neutralContainer,
                    )
                    Text(
                        text = stringResource(
                            R.string.update_progress_indeterminate,
                            UpdateParser.formatSize(selectedOutcome.downloadedBytes.coerceAtLeast(0L)),
                        ),
                        fontSize = 11.sp,
                        color = colors.textSecondary,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.neutralContainer),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(percentage / 100f)
                                .height(4.dp)
                                .background(colors.primary),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${UpdateParser.formatSize(selectedOutcome.downloadedBytes.coerceAtLeast(0L))} / ${UpdateParser.formatSize(selectedOutcome.totalBytes)}",
                            fontSize = 11.sp,
                            color = colors.textSecondary,
                        )
                        Text(
                            text = stringResource(R.string.update_progress_percent, percentage),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
            if (selectedOutcome is UpdateOutcome.Exported) {
                Text(
                    text = stringResource(R.string.update_saved, selectedOutcome.displayName),
                    fontSize = 12.sp,
                    color = colors.success,
                )
                Spacer(Modifier.height(2.dp))
            }
            if (selectedOutcome is UpdateOutcome.Available) {
                val ignoreDescription = "${stringResource(R.string.update_ignore)} ${release?.version?.name.orEmpty()}"
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onIgnore)
                        .semantics { contentDescription = ignoreDescription },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = stringResource(R.string.update_ignore),
                        modifier = Modifier.padding(horizontal = 12.dp),
                        fontSize = 12.sp,
                        color = colors.textSecondary,
                    )
                }
            }
        }

        SheetActions(
            primaryText = primaryText,
            onPrimary = onPrimary,
            primaryEnabled = primaryEnabled,
            onCancel = onDismiss,
            cancelText = stringResource(R.string.update_close),
        )
    }
}

@Composable
private fun UpdateTargetSummary(
    target: UpdateTarget,
    outcome: UpdateOutcome,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFreePPSColors.current
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.neutralContainer)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(if (target == UpdateTarget.APP) R.string.update_app else R.string.update_module),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.textSecondary,
        )
        Text(
            text = statusText(outcome) ?: stringResource(R.string.update_not_checked),
            fontSize = 11.5.sp,
            color = outcomeColor(outcome, colors),
            maxLines = 1,
        )
    }
}

@Composable
private fun UpdateTargetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFreePPSColors.current
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.infoSoft else colors.neutralContainer)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) colors.primary else colors.textSecondary,
        )
    }
}

@Composable
private fun statusText(outcome: UpdateOutcome): String? = when (outcome) {
    UpdateOutcome.Idle -> null
    UpdateOutcome.Checking -> stringResource(R.string.update_checking)
    UpdateOutcome.UpToDate -> stringResource(R.string.update_up_to_date)
    is UpdateOutcome.Ignored -> stringResource(R.string.update_ignored)
    is UpdateOutcome.Available -> stringResource(R.string.update_available, outcome.release.version.name)
    is UpdateOutcome.Downloading -> stringResource(R.string.update_downloading)
    is UpdateOutcome.Verifying -> stringResource(R.string.update_verifying)
    is UpdateOutcome.Downloaded -> stringResource(R.string.update_downloaded)
    is UpdateOutcome.AwaitingStoragePermission,
    is UpdateOutcome.AwaitingSafLocation,
    is UpdateOutcome.AwaitingInstallPermission -> stringResource(R.string.update_permission_required)
    is UpdateOutcome.Exported -> stringResource(R.string.update_saved, outcome.displayName)
    is UpdateOutcome.InstallerLaunched -> stringResource(R.string.update_install_opened)
    is UpdateOutcome.Failed -> stringResource(R.string.update_failed)
}

private fun UpdateOutcome.releaseOrNull(): UpdateRelease? = when (this) {
    is UpdateOutcome.Ignored -> release
    is UpdateOutcome.Available -> release
    is UpdateOutcome.Downloading -> release
    is UpdateOutcome.Verifying -> release
    is UpdateOutcome.Downloaded -> release
    is UpdateOutcome.AwaitingStoragePermission -> release
    is UpdateOutcome.AwaitingSafLocation -> release
    is UpdateOutcome.AwaitingInstallPermission -> release
    is UpdateOutcome.Exported -> release
    is UpdateOutcome.InstallerLaunched -> release
    is UpdateOutcome.Failed -> release
    else -> null
}

internal fun UpdateUiState.shouldShowTargetSelector(): Boolean {
    val bothTargetsHaveRelease = app.releaseOrNull() != null && module.releaseOrNull() != null
    val operationInProgress = listOf(app, module).any { outcome ->
        outcome is UpdateOutcome.Checking ||
            outcome is UpdateOutcome.Downloading ||
            outcome is UpdateOutcome.Verifying
    }
    return bothTargetsHaveRelease && !operationInProgress
}

private fun UpdateRelease.isDownloadVerifiable(): Boolean {
    val currentAsset = asset ?: return false
    return currentAsset.sizeBytes > 0L &&
        (!currentAsset.sha256.isNullOrBlank() || !currentAsset.checksumUrl.isNullOrBlank())
}

@Composable
private fun outcomeColor(outcome: UpdateOutcome, colors: me.freepps.tile.ui.theme.FreePPSSemanticColors) =
    when (outcome) {
        is UpdateOutcome.Failed -> colors.danger
        is UpdateOutcome.Available -> colors.primary
        is UpdateOutcome.Ignored -> colors.textTertiary
        UpdateOutcome.UpToDate -> colors.success
        else -> colors.textSecondary
    }
