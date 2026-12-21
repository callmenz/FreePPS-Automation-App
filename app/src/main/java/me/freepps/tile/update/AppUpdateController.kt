package me.freepps.tile.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.freepps.tile.data.AppPreferences
import me.freepps.tile.util.ReleaseVersion
import me.freepps.tile.util.RootUtils
import me.freepps.tile.util.UpdateClient
import me.freepps.tile.util.UpdateParser
import me.freepps.tile.util.UpdateRelease
import me.freepps.tile.util.UpdateTarget
import java.io.File
import java.time.LocalDate

sealed interface UpdateOutcome {
    data object Idle : UpdateOutcome
    data object Checking : UpdateOutcome
    data object UpToDate : UpdateOutcome
    data class Ignored(val release: UpdateRelease) : UpdateOutcome
    data class Available(val release: UpdateRelease) : UpdateOutcome
    data class Downloading(
        val release: UpdateRelease,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateOutcome {
        /** Null indicates that a determinate percentage cannot be calculated safely. */
        val progressPercent: Int?
            get() = if (totalBytes <= 0L) {
                null
            } else {
                ((downloadedBytes.coerceAtLeast(0L).toDouble() / totalBytes.toDouble()) * 100.0)
                    .toInt()
                    .coerceIn(0, 100)
            }
    }
    data class Verifying(val release: UpdateRelease) : UpdateOutcome
    data class Downloaded(val release: UpdateRelease, val file: File) : UpdateOutcome
    data class AwaitingStoragePermission(val release: UpdateRelease, val file: File) : UpdateOutcome
    data class AwaitingSafLocation(val release: UpdateRelease, val file: File) : UpdateOutcome
    data class AwaitingInstallPermission(val release: UpdateRelease, val file: File) : UpdateOutcome
    data class InstallerLaunched(val release: UpdateRelease) : UpdateOutcome
    data class Exported(val release: UpdateRelease, val uri: Uri, val displayName: String) : UpdateOutcome
    data class Failed(val release: UpdateRelease?, val message: String) : UpdateOutcome
}

data class UpdateUiState(
    val app: UpdateOutcome = UpdateOutcome.Idle,
    val module: UpdateOutcome = UpdateOutcome.Idle,
    val selectedTarget: UpdateTarget = UpdateTarget.APP,
    val currentVersions: Map<UpdateTarget, ReleaseVersion> = emptyMap(),
)

/** Android boundary for checking releases, safe installs, and user-mediated module ZIP export. */
class AppUpdateController(
    context: Context,
    private val client: UpdateClient = UpdateClient(),
    private val today: () -> LocalDate = LocalDate::now,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutableState = MutableStateFlow(UpdateUiState())
    val state: StateFlow<UpdateUiState> = mutableState.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private var operationGeneration = 0L

    fun close() {
        scope.cancel()
    }

    /** Claim first, then check both targets. A failed claim is still consumed for this day. */
    fun checkAutomatically(): Boolean {
        val localDay = today().toString()
        if (!AppPreferences.claimAutomaticUpdateCheck(appContext, localDay)) return false
        startCheck()
        return true
    }

    /** Manual checks bypass the limit and remain available for retrying transport failures. */
    fun checkManually() {
        // A manual check satisfies today's automatic check and avoids a second foreground fetch.
        AppPreferences.claimAutomaticUpdateCheck(appContext, today().toString())
        startCheck()
    }

    fun selectTarget(target: UpdateTarget) {
        mutableState.value = mutableState.value.copy(selectedTarget = target)
    }

    fun ignoreCurrentVersion(target: UpdateTarget) {
        val release = (outcome(target) as? UpdateOutcome.Available)?.release ?: return
        AppPreferences.saveIgnoredUpdateTag(appContext, target, release.tagName)
        setOutcome(target, UpdateOutcome.Ignored(release))
    }

    fun download(target: UpdateTarget) {
        val current = outcome(target)
        val release = when (current) {
            is UpdateOutcome.Available -> current.release
            is UpdateOutcome.Failed -> current.release
            else -> return
        } ?: return
        val asset = release.asset
        if (asset == null || asset.sizeBytes <= 0L ||
            (asset.sha256.isNullOrBlank() && asset.checksumUrl.isNullOrBlank())
        ) {
            setOutcome(target, UpdateOutcome.Failed(release, "此版本缺少可验证的文件或 SHA-256，无法安全下载。"))
            return
        }

        downloadJob?.cancel()
        val generation = ++operationGeneration
        downloadJob = scope.launch {
            setOutcome(target, UpdateOutcome.Downloading(release, 0L, asset.sizeBytes))
            try {
                val file = client.download(
                    release = release,
                    directory = File(appContext.cacheDir, "updates"),
                ) { downloaded, total ->
                    if (generation == operationGeneration) {
                        setOutcome(
                            target,
                            UpdateOutcome.Downloading(
                                release,
                                downloaded.coerceAtLeast(0L),
                                total.takeIf { it > 0L } ?: asset.sizeBytes,
                            ),
                        )
                    }
                }
                if (generation != operationGeneration) return@launch
                setOutcome(target, UpdateOutcome.Verifying(release))
                if (!isOwnedUpdateCacheFile(file) || !client.isVerifiedCache(release, file)) {
                    throw IllegalStateException("下载缓存校验失败，请重新检查更新。")
                }
                if (target == UpdateTarget.APP) {
                    verifyApk(release, file)
                    setOutcome(target, UpdateOutcome.Downloaded(release, file))
                } else {
                    exportModuleZip(release, file, generation)
                }
            } catch (cancelled: CancellationException) {
                if (generation == operationGeneration) {
                    setOutcome(target, UpdateOutcome.Available(release))
                }
                throw cancelled
            } catch (error: Throwable) {
                if (generation == operationGeneration) {
                    setOutcome(target, UpdateOutcome.Failed(release, error.message ?: "更新文件处理失败。"))
                }
            }
        }
    }

    fun cancelDownload() {
        operationGeneration++
        downloadJob?.cancel()
        downloadJob = null
        val selected = mutableState.value.selectedTarget
        val current = outcome(selected)
        val release = when (current) {
            is UpdateOutcome.Downloading -> current.release
            is UpdateOutcome.Verifying -> current.release
            else -> null
        }
        if (release != null) setOutcome(selected, UpdateOutcome.Available(release))
    }

    fun onLegacyStoragePermissionResult(granted: Boolean) {
        val pending = mutableState.value.module as? UpdateOutcome.AwaitingStoragePermission ?: return
        if (!granted) {
            setOutcome(UpdateTarget.MODULE, UpdateOutcome.AwaitingSafLocation(pending.release, pending.file))
            return
        }
        val generation = ++operationGeneration
        downloadJob = scope.launch { exportModuleZip(pending.release, pending.file, generation) }
    }

    fun exportModuleToSaf(uri: Uri) {
        val pending = mutableState.value.module as? UpdateOutcome.AwaitingSafLocation ?: return
        val generation = ++operationGeneration
        downloadJob?.cancel()
        downloadJob = scope.launch {
            setOutcome(UpdateTarget.MODULE, UpdateOutcome.Verifying(pending.release))
            try {
                if (!client.isVerifiedCache(pending.release, pending.file)) {
                    throw IllegalStateException("模块压缩包校验失败，请重新下载。")
                }
                val displayName = ModuleZipExporter.copyToSaf(appContext, pending.file, uri)
                setOutcome(UpdateTarget.MODULE, UpdateOutcome.Exported(pending.release, uri, displayName))
            } catch (cancelled: CancellationException) {
                if (generation == operationGeneration) {
                    setOutcome(UpdateTarget.MODULE, UpdateOutcome.AwaitingSafLocation(pending.release, pending.file))
                }
                throw cancelled
            } catch (error: Throwable) {
                if (generation == operationGeneration) {
                    setOutcome(UpdateTarget.MODULE, UpdateOutcome.Failed(pending.release, error.message ?: "保存模块压缩包失败。"))
                }
            }
        }
    }

    fun onSafPickerCancelled() = Unit

    fun exportDownloadedModule() {
        val downloaded = mutableState.value.module as? UpdateOutcome.Downloaded ?: return
        val generation = ++operationGeneration
        downloadJob?.cancel()
        downloadJob = scope.launch { exportModuleZip(downloaded.release, downloaded.file, generation) }
    }

    fun installAppUpdate() {
        val downloaded = when (val current = mutableState.value.app) {
            is UpdateOutcome.Downloaded -> current
            is UpdateOutcome.AwaitingInstallPermission -> UpdateOutcome.Downloaded(current.release, current.file)
            else -> return
        }
        scope.launch {
            val (release, file) = downloaded
            setOutcome(UpdateTarget.APP, UpdateOutcome.Verifying(release))
            try {
                if (!isOwnedUpdateCacheFile(file) || !client.isVerifiedCache(release, file)) {
                    throw IllegalStateException("更新包校验失败，请重新下载。")
                }
                verifyApk(release, file)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    !appContext.packageManager.canRequestPackageInstalls()
                ) {
                    setOutcome(UpdateTarget.APP, UpdateOutcome.AwaitingInstallPermission(release, file))
                    openUnknownSourcesSettings()
                } else {
                    launchInstaller(file)
                    setOutcome(UpdateTarget.APP, UpdateOutcome.InstallerLaunched(release))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                setOutcome(UpdateTarget.APP, UpdateOutcome.Failed(release, error.message ?: "无法安装此更新。"))
            }
        }
    }

    /** Called on foreground return after the user changes the unknown-apps setting. */
    fun onForeground() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            !appContext.packageManager.canRequestPackageInstalls()
        ) return
        val pending = mutableState.value.app as? UpdateOutcome.AwaitingInstallPermission ?: return
        scope.launch {
            try {
                if (!client.isVerifiedCache(pending.release, pending.file)) {
                    throw IllegalStateException("更新包校验失败，请重新下载。")
                }
                verifyApk(pending.release, pending.file)
                launchInstaller(pending.file)
                setOutcome(UpdateTarget.APP, UpdateOutcome.InstallerLaunched(pending.release))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                setOutcome(UpdateTarget.APP, UpdateOutcome.Failed(pending.release, error.message ?: "无法安装此更新。"))
            }
        }
    }

    fun openReleasePage(target: UpdateTarget) {
        val release = when (val value = outcome(target)) {
            is UpdateOutcome.Available -> value.release
            is UpdateOutcome.Ignored -> value.release
            is UpdateOutcome.Downloading -> value.release
            is UpdateOutcome.Verifying -> value.release
            is UpdateOutcome.Failed -> value.release
            is UpdateOutcome.Downloaded -> value.release
            is UpdateOutcome.AwaitingStoragePermission -> value.release
            is UpdateOutcome.AwaitingSafLocation -> value.release
            is UpdateOutcome.AwaitingInstallPermission -> value.release
            is UpdateOutcome.InstallerLaunched -> value.release
            is UpdateOutcome.Exported -> value.release
            else -> null
        } ?: return
        runCatching {
            appContext.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(release.pageUrl))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { setOutcome(target, UpdateOutcome.Failed(release, it.message ?: "无法打开发布页面。")) }
    }

    fun openExportedModule() {
        val exported = mutableState.value.module as? UpdateOutcome.Exported ?: return
        if (exported.uri.scheme == "file") {
            runCatching {
                appContext.startActivity(
                    Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            return
        }
        runCatching {
            appContext.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(exported.uri, "application/zip")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
        }.onFailure {
            runCatching {
                appContext.startActivity(
                    Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }

    private fun startCheck() {
        checkJob?.cancel()
        mutableState.value = mutableState.value.copy(currentVersions = emptyMap())
        setOutcome(UpdateTarget.APP, UpdateOutcome.Checking)
        setOutcome(UpdateTarget.MODULE, UpdateOutcome.Checking)
        checkJob = scope.launch {
            kotlinx.coroutines.coroutineScope {
                UpdateTarget.entries.map { target ->
                    async { checkTarget(target) }
                }.awaitAll()
            }
            val appAvailable = mutableState.value.app is UpdateOutcome.Available
            val moduleAvailable = mutableState.value.module is UpdateOutcome.Available
            if (appAvailable && !moduleAvailable) selectTarget(UpdateTarget.APP)
            if (!appAvailable && moduleAvailable) selectTarget(UpdateTarget.MODULE)
        }
    }

    private suspend fun checkTarget(target: UpdateTarget) {
        try {
            val latest = client.latest(target)
            if (latest == null) {
                setOutcome(target, UpdateOutcome.UpToDate)
                return
            }
            val installed = withContext(Dispatchers.IO) { installedVersion(target) }
            setCurrentVersion(target, installed)
            if (!UpdateParser.isNewer(latest, installed)) {
                setOutcome(target, UpdateOutcome.UpToDate)
            } else if (AppPreferences.loadIgnoredUpdateTag(appContext, target) == latest.tagName) {
                setOutcome(target, UpdateOutcome.Ignored(latest))
            } else {
                setOutcome(target, UpdateOutcome.Available(latest))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            setOutcome(target, UpdateOutcome.Failed(null, error.message ?: "检查更新失败。"))
        }
    }

    private fun installedVersion(target: UpdateTarget): ReleaseVersion = when (target) {
        UpdateTarget.APP -> {
            val info = packageInfo(appContext.packageName)
                ?: throw IllegalStateException("无法读取当前 App 版本。")
            ReleaseVersion(info.versionName.orEmpty(), info.versionCodeCompat())
        }
        UpdateTarget.MODULE -> {
            val properties = RootUtils.runRootCommand(
                "cat /data/adb/modules/FreePPS/module.prop",
                timeoutSeconds = 6,
            ).getOrThrow()
            UpdateParser.parseModuleVersion(properties)
                ?: throw IllegalStateException("无法读取已安装模块版本。")
        }
    }

    private suspend fun exportModuleZip(release: UpdateRelease, file: File, generation: Long) {
        if (generation != operationGeneration) return
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P && !ModuleZipExporter.hasLegacyStoragePermission(appContext)) {
            setOutcome(
                UpdateTarget.MODULE,
                UpdateOutcome.AwaitingStoragePermission(release, file),
            )
            return
        }
        setOutcome(UpdateTarget.MODULE, UpdateOutcome.Verifying(release))
        try {
            if (!client.isVerifiedCache(release, file)) {
                throw IllegalStateException("模块压缩包校验失败，请重新下载。")
            }
            val (uri, name) = withContext(Dispatchers.IO) {
                ModuleZipExporter.exportToDownloads(appContext, file, release.asset?.name.orEmpty())
            }
            if (generation == operationGeneration) {
                setOutcome(UpdateTarget.MODULE, UpdateOutcome.Exported(release, uri, name))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            if (generation == operationGeneration) {
                setOutcome(UpdateTarget.MODULE, UpdateOutcome.Failed(release, error.message ?: "保存模块压缩包失败。"))
            }
        }
    }

    private suspend fun verifyApk(release: UpdateRelease, file: File) = withContext(Dispatchers.IO) {
        val info = packageInfo(file.absolutePath, archive = true)
            ?: throw IllegalStateException("下载文件不是有效的 APK。")
        if (info.packageName != appContext.packageName) {
            throw IllegalStateException("APK 包名与当前安装版本不一致。")
        }
        val installed = packageInfo(appContext.packageName)
            ?: throw IllegalStateException("无法读取当前 App 签名与版本。")
        val archiveVersionCode = info.versionCodeCompat()
        val installedVersionCode = installed.versionCodeCompat()
        if (archiveVersionCode <= installedVersionCode) {
            throw IllegalStateException("APK 版本号未高于当前安装版本。")
        }
        if (info.versionName != release.version.name) {
            throw IllegalStateException("APK 版本名称与发布信息不一致。")
        }
        release.version.code?.let { expected ->
            if (archiveVersionCode != expected) {
                throw IllegalStateException("APK 版本号与发布信息不一致。")
            }
        }
        if (!signaturesMatch(installed, info)) {
            throw IllegalStateException("APK 签名与当前安装版本不兼容。")
        }
    }

    private fun signaturesMatch(installed: PackageInfo, archive: PackageInfo): Boolean {
        val installedSignatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            installed.signingInfo?.signingCertificateHistory?.toList().orEmpty()
        } else {
            @Suppress("DEPRECATION")
            installed.signatures?.toList().orEmpty()
        }
        val archivedSignatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archive.signingInfo?.apkContentsSigners?.toList().orEmpty()
        } else {
            @Suppress("DEPRECATION")
            archive.signatures?.toList().orEmpty()
        }
        return archivedSignatures.isNotEmpty() && archivedSignatures.all { archived ->
            installedSignatures.any { installedSignature ->
                archived.toByteArray().contentEquals(installedSignature.toByteArray())
            }
        }
    }

    private fun packageInfo(packageName: String, archive: Boolean = false): PackageInfo? {
        val manager = appContext.packageManager
        @Suppress("DEPRECATION")
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        return if (archive) {
            if (Build.VERSION.SDK_INT >= 33) {
                manager.getPackageArchiveInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(flags.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                manager.getPackageArchiveInfo(packageName, flags)
            }
        } else {
            if (Build.VERSION.SDK_INT >= 33) {
                manager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(flags.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                manager.getPackageInfo(packageName, flags)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun PackageInfo.versionCodeCompat(): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) longVersionCode else versionCode.toLong()

    private fun isOwnedUpdateCacheFile(file: File): Boolean = runCatching {
        val root = File(appContext.cacheDir, "updates").canonicalFile.toPath()
        val candidate = file.canonicalFile.toPath()
        candidate.startsWith(root) && candidate.toFile().isFile
    }.getOrDefault(false)

    private fun launchInstaller(file: File) {
        val uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = android.content.ClipData.newRawUri("FreePPS update", uri)
        appContext.startActivity(intent)
    }

    private fun openUnknownSourcesSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(intent)
    }

    private fun outcome(target: UpdateTarget): UpdateOutcome = when (target) {
        UpdateTarget.APP -> mutableState.value.app
        UpdateTarget.MODULE -> mutableState.value.module
    }

    private fun setOutcome(target: UpdateTarget, outcome: UpdateOutcome) {
        mutableState.value = when (target) {
            UpdateTarget.APP -> mutableState.value.copy(app = outcome)
            UpdateTarget.MODULE -> mutableState.value.copy(module = outcome)
        }
    }

    private fun setCurrentVersion(target: UpdateTarget, version: ReleaseVersion) {
        mutableState.value = mutableState.value.copy(
            currentVersions = mutableState.value.currentVersions + (target to version),
        )
    }
}
