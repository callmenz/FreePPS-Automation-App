package me.freepps.tile.util

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CompletionService
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.ConcurrentMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONException

class UpdateClient private constructor(
    private val connectionFactory: (URL) -> HttpURLConnection,
    private val routeOverride: ((URL) -> List<URL>)?,
    @Suppress("UNUSED_PARAMETER") marker: Unit,
) {
    private val resolvedDigests: ConcurrentMap<String, String> = ConcurrentHashMap()

    constructor() : this(
        connectionFactory = { url -> url.openConnection() as HttpURLConnection },
        routeOverride = null,
        marker = Unit,
    )

    internal constructor(connectionFactory: (URL) -> HttpURLConnection) : this(connectionFactory, null, Unit)

    internal constructor(
        connectionFactory: (URL) -> HttpURLConnection,
        routeOverride: (URL) -> List<URL>,
    ) : this(connectionFactory, routeOverride as ((URL) -> List<URL>)?, Unit)

    suspend fun latest(target: UpdateTarget): UpdateRelease? = onNetworkThread { operation ->
        latestBlocking(target, operation)
    }

    suspend fun download(
        release: UpdateRelease,
        directory: File,
        onProgress: (Long, Long) -> Unit,
    ): File = onNetworkThread { operation ->
        val asset = release.asset ?: throw UpdateException("该版本没有可下载的安装包")
        val digest = resolveDigest(release, asset, operation)
        val targetDirectory = ensureDirectory(directory)
        val destination = cacheFile(targetDirectory, release, asset, digest)

        if (destination.exists()) {
            if (isValidFile(destination, asset.sizeBytes, digest)) return@onNetworkThread destination
            throw UpdateException("更新缓存已损坏，请先清理该更新缓存后重试")
        }

        var temp = File.createTempFile(".freepps-update-${UUID.randomUUID()}-", ".part", targetDirectory)
        operation.setTemporaryFile(temp)
        try {
            onProgress(0, asset.sizeBytes)
            val candidates = prioritizedRoutes(URL(asset.downloadUrl), release.target, operation)
            var lastError: Throwable? = null
            for (candidate in candidates) {
                operation.checkActive()
                try {
                    downloadFrom(candidate, temp, release, asset, digest, operation, onProgress)
                    operation.checkActive()
                    if (destination.exists()) {
                        if (isValidFile(destination, asset.sizeBytes, digest)) return@onNetworkThread destination
                        throw UpdateException("更新缓存路径已被占用")
                    }
                    if (!temp.renameTo(destination)) throw UpdateException("无法保存已校验的更新文件")
                    operation.clearTemporaryFile(temp)
                    return@onNetworkThread destination
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    lastError = error
                    if (temp.exists() && !temp.delete()) {
                        throw UpdateException("下载失败且无法清理临时文件", error)
                    }
                    val nextTemp = File.createTempFile(".freepps-update-${UUID.randomUUID()}-", ".part", targetDirectory)
                    operation.replaceTemporaryFile(temp, nextTemp)
                    temp = nextTemp
                }
            }
            throw UpdateException("更新文件下载失败，请检查网络后重试", lastError)
        } finally {
            operation.deleteTemporaryFile()
        }
    }

    /** Rechecks both the exact release size and trusted SHA-256 before the installer is launched. */
    suspend fun isVerifiedCache(release: UpdateRelease, file: File): Boolean = onNetworkThread { operation ->
        val asset = release.asset ?: return@onNetworkThread false
        try {
            val digest = resolveDigest(release, asset, operation)
            val expectedPath = cacheFile(file.parentFile ?: return@onNetworkThread false, release, asset, digest)
            file.canonicalFile == expectedPath.canonicalFile && isValidFile(file, asset.sizeBytes, digest)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }

    private fun latestBlocking(target: UpdateTarget, operation: NetworkOperation): UpdateRelease? {
        val apiUrl = URL("https://api.github.com/repos/${target.repository}/releases/latest")
        val routes = prioritizedRoutes(apiUrl, target, operation)
        var allNotFound = routes.isNotEmpty()

        for (route in routes) {
            var retryCount = 0
            while (true) {
                operation.checkActive()
                try {
                    val response = openResponse(
                        startUrl = route,
                        target = target,
                        operation = operation,
                        method = "GET",
                        connectTimeoutMs = API_CONNECT_TIMEOUT_MS,
                        readTimeoutMs = API_READ_TIMEOUT_MS,
                        headers = mapOf(
                            "Accept" to "application/vnd.github+json",
                            "X-GitHub-Api-Version" to GITHUB_API_VERSION,
                        ),
                        followRedirects = true,
                    )
                    response.use { result ->
                        when {
                            result.status == HttpURLConnection.HTTP_NOT_FOUND -> {
                                break
                            }
                            result.status == HttpURLConnection.HTTP_OK -> {
                                allNotFound = false
                                val text = readText(result.connection, MAX_JSON_BYTES, operation)
                                if (text.trimStart().startsWith('<')) {
                                    throw UpdateException("GitHub 返回了非 JSON 更新信息")
                                }
                                val parsed = try {
                                    UpdateParser.parseRelease(text, target)
                                } catch (error: JSONException) {
                                    throw UpdateException("无法解析 GitHub Release 信息", error)
                                }
                                if (parsed == null) {
                                    throw UpdateException("GitHub 最新 Release 的版本信息无效")
                                }
                                return enrichChecksum(parsed, operation)
                            }
                            else -> {
                                allNotFound = false
                                if (isTransient(result.status) && retryCount < MAX_TRANSIENT_RETRIES) {
                                    retryCount++
                                    continue
                                }
                                break
                            }
                        }
                    }
                    // The response was a 404. Give the other route a chance before deciding no release exists.
                    break
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    allNotFound = false
                    if (retryCount < MAX_TRANSIENT_RETRIES && isTransient(error)) {
                        retryCount++
                        continue
                    }
                    break
                }
            }
        }
        if (allNotFound) return null

        // The fallback endpoint either returns a verified same-repository release,
        // confirms there is no stable release, or throws a transport/HTTP error.
        return latestRedirect(target, operation)
    }

    private fun latestRedirect(target: UpdateTarget, operation: NetworkOperation): UpdateRelease? {
        val latestPage = URL("https://github.com/${target.repository}/releases/latest")
        val routes = prioritizedRoutes(latestPage, target, operation)
        var lastError: Throwable? = null
        for (route in routes) {
            operation.checkActive()
            try {
                val response = openResponse(
                    startUrl = route,
                    target = target,
                    operation = operation,
                    method = "HEAD",
                    connectTimeoutMs = API_CONNECT_TIMEOUT_MS,
                    readTimeoutMs = API_READ_TIMEOUT_MS,
                    headers = mapOf("Accept" to "text/html"),
                    followRedirects = false,
                )
                response.use { result ->
                    val location = result.connection.getHeaderField("Location")
                    val release = UpdateParser.parseRedirect(location, target)
                    if (release != null) return release
                    if (result.status == HttpURLConnection.HTTP_NOT_FOUND ||
                        isReleaseListingRedirect(location, target)
                    ) return null
                    lastError = httpError("读取最新 Release 标签", result.status)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                lastError = error
            }
        }
        if (lastError != null) throw UpdateException("无法读取 GitHub 最新 Release 标签", lastError)
        return null
    }

    /** GitHub points /releases/latest back to /releases when no stable release exists. */
    private fun isReleaseListingRedirect(location: String?, target: UpdateTarget): Boolean {
        if (location.isNullOrBlank()) return false
        val uri = runCatching { URI(location) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.host.equals("github.com", ignoreCase = true) &&
            (uri.port == -1 || uri.port == 443) &&
            uri.userInfo == null &&
            uri.query == null &&
            uri.fragment == null &&
            uri.path.trimEnd('/') == "/${target.repository}/releases"
    }

    private fun enrichChecksum(release: UpdateRelease, operation: NetworkOperation): UpdateRelease {
        val asset = release.asset ?: return release
        if (asset.sha256 != null || asset.checksumUrl == null) return release
        val digest = try {
            fetchChecksum(release, asset, operation)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        return if (digest == null) release else release.copy(asset = asset.copy(sha256 = digest))
    }

    private fun resolveDigest(
        release: UpdateRelease,
        asset: UpdateAsset,
        operation: NetworkOperation,
    ): String {
        asset.sha256?.let { digest ->
            if (isSha256(digest)) return digest.lowercase(Locale.ROOT)
            throw UpdateException("Release 的 SHA-256 格式无效")
        }
        val key = digestCacheKey(release, asset)
        resolvedDigests[key]?.let { return it }
        if (asset.checksumUrl.isNullOrBlank()) {
            throw UpdateException("Release 未提供可验证的 SHA-256，已阻止下载")
        }
        val digest = fetchChecksum(release, asset, operation)
            ?: throw UpdateException("Release 校验文件不包含与 ${asset.name} 匹配的 SHA-256")
        resolvedDigests[key] = digest
        return digest
    }

    private fun digestCacheKey(release: UpdateRelease, asset: UpdateAsset): String =
        "${release.target.name}|${release.tagName}|${asset.name}|${asset.checksumUrl.orEmpty()}"

    private fun fetchChecksum(
        release: UpdateRelease,
        asset: UpdateAsset,
        operation: NetworkOperation,
    ): String? {
        val checksumUrl = asset.checksumUrl ?: return null
        validateReleaseAssetUrl(checksumUrl, release.target, release.tagName)
        val url = URL(checksumUrl)
        val routes = prioritizedRoutes(url, release.target, operation)
        var lastError: Throwable? = null
        for (route in routes) {
            operation.checkActive()
            try {
                val response = openResponse(
                    startUrl = route,
                    target = release.target,
                    operation = operation,
                    method = "GET",
                    connectTimeoutMs = DOWNLOAD_CONNECT_TIMEOUT_MS,
                    readTimeoutMs = DOWNLOAD_READ_TIMEOUT_MS,
                    headers = mapOf("Accept" to "text/plain, application/octet-stream;q=0.9, */*;q=0.5"),
                    followRedirects = true,
                )
                response.use { result ->
                    if (result.status !in 200..299) throw httpError("读取 SHA-256", result.status)
                    rejectHtml(result.connection, "SHA-256")
                    val body = readText(result.connection, MAX_CHECKSUM_BYTES, operation)
                    return UpdateParser.parseChecksum(body, asset.name)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                lastError = error
            }
        }
        if (lastError != null) throw UpdateException("无法读取 Release SHA-256 校验文件", lastError)
        return null
    }

    private fun downloadFrom(
        url: URL,
        tempFile: File,
        release: UpdateRelease,
        asset: UpdateAsset,
        expectedDigest: String,
        operation: NetworkOperation,
        onProgress: (Long, Long) -> Unit,
    ) {
        validateReleaseAssetUrl(asset.downloadUrl, release.target, release.tagName)
        val response = openResponse(
            startUrl = url,
            target = release.target,
            operation = operation,
            method = "GET",
            connectTimeoutMs = DOWNLOAD_CONNECT_TIMEOUT_MS,
            readTimeoutMs = DOWNLOAD_READ_TIMEOUT_MS,
            headers = mapOf("Accept" to "application/octet-stream"),
            followRedirects = true,
        )
        response.use { result ->
            if (result.status !in 200..299) throw httpError("下载更新文件", result.status)
            validateArtifactContentType(result.connection, release.target)
            val announcedSize = result.connection.contentLengthLong
            if (announcedSize >= 0 && announcedSize != asset.sizeBytes) {
                throw UpdateException("服务器文件大小与 Release 元数据不一致")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            var received = 0L
            result.connection.inputStream.use { input ->
                tempFile.outputStream().buffered().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        operation.checkActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        received += count
                        if (received > asset.sizeBytes || received > maxDownloadBytes(release.target)) {
                            throw UpdateException("下载文件超过 Release 声明大小")
                        }
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                        onProgress(received, asset.sizeBytes)
                    }
                }
            }
            if (received != asset.sizeBytes) throw UpdateException("下载文件大小校验失败")
            val actualDigest = digest.digest().toHexString()
            if (!actualDigest.equals(expectedDigest, ignoreCase = true)) {
                throw UpdateException("下载文件 SHA-256 校验失败")
            }
        }
    }

    private fun readText(connection: HttpURLConnection, maxBytes: Int, operation: NetworkOperation): String {
        val declared = connection.contentLengthLong
        if (declared > maxBytes) throw UpdateException("服务器返回的元数据超出大小限制")
        val out = ByteArrayOutputStream(minOf(maxBytes, maxOf(256, declared.toIntSafe())))
        connection.inputStream.use { input ->
            val buffer = ByteArray(4096)
            var countTotal = 0
            while (true) {
                operation.checkActive()
                val count = input.read(buffer)
                if (count < 0) break
                countTotal += count
                if (countTotal > maxBytes) throw UpdateException("服务器返回的元数据超出大小限制")
                out.write(buffer, 0, count)
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun openResponse(
        startUrl: URL,
        target: UpdateTarget,
        operation: NetworkOperation,
        method: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        headers: Map<String, String>,
        followRedirects: Boolean,
    ): OpenResponse {
        var current = startUrl
        repeat(MAX_REDIRECTS + 1) { hop ->
            operation.checkActive()
            validateUrl(current, target)
            val connection = connectionFactory(current)
            operation.register(connection)
            try {
                connection.instanceFollowRedirects = false
                connection.requestMethod = method
                connection.connectTimeout = connectTimeoutMs
                connection.readTimeout = readTimeoutMs
                connection.useCaches = false
                connection.setRequestProperty("User-Agent", USER_AGENT)
                headers.forEach { (key, value) -> connection.setRequestProperty(key, value) }
                val status = connection.responseCode
                if (followRedirects && isRedirect(status)) {
                    val location = connection.getHeaderField("Location")
                        ?: throw UpdateException("GitHub 重定向缺少目标地址")
                    if (hop == MAX_REDIRECTS) throw UpdateException("GitHub 重定向次数超出限制")
                    val next = URI(current.toExternalForm()).resolve(location).toURL()
                    validateUrl(next, target)
                    closeConnection(connection, operation)
                    current = next
                } else {
                    return OpenResponse(connection, status, current, operation)
                }
            } catch (error: Throwable) {
                closeConnection(connection, operation)
                throw error
            }
        }
        throw UpdateException("GitHub 重定向次数超出限制")
    }

    private fun prioritizedRoutes(url: URL, target: UpdateTarget, operation: NetworkOperation): List<URL> {
        routeOverride?.let { override ->
            val routes = override(url)
            if (routes.isEmpty()) throw UpdateException("没有可用的更新下载通道")
            routes.forEach { validateUrl(it, target) }
            return routes.distinctBy(URL::toExternalForm)
        }
        val candidates = buildList {
            add(url)
            if (url.host.equals("api.github.com", true) || url.host.equals("github.com", true)) {
                add(URL("https://gh-proxy.com/${url.toExternalForm()}"))
            }
        }.distinctBy(URL::toExternalForm)
        if (candidates.size < 2) return candidates

        val executor = Executors.newFixedThreadPool(candidates.size) { runnable ->
            Thread(runnable, "freepps-route-probe").apply { isDaemon = true }
        }
        val completion: CompletionService<Pair<URL, Boolean>> = ExecutorCompletionService(executor)
        val childOperations = ConcurrentHashMap<URL, NetworkOperation>()
        val futures = candidates.map { candidate ->
            val child = NetworkOperation()
            childOperations[candidate] = child
            operation.registerChild(child)
            completion.submit(Callable {
                try {
                    candidate to probe(candidate, target, child)
                } finally {
                    operation.removeChild(child)
                }
            })
        }
        var winner: URL? = null
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(PROBE_TIMEOUT_MS.toLong())
        repeat(candidates.size) {
            if (winner != null) return@repeat
            val remaining = deadline - System.nanoTime()
            if (remaining <= 0) return@repeat
            val future = completion.poll(remaining, TimeUnit.NANOSECONDS) ?: return@repeat
            val result = runCatching { future.get() }.getOrNull()
            if (result?.second == true) winner = result.first
        }
        futures.forEach { it.cancel(true) }
        childOperations.values.forEach { child ->
            child.cancel()
            operation.removeChild(child)
        }
        executor.shutdownNow()
        if (winner == null) return candidates
        return listOf(winner) + candidates.filterNot { it == winner }
    }

    private fun probe(url: URL, target: UpdateTarget, operation: NetworkOperation): Boolean {
        return try {
            val response = openResponse(
                startUrl = url,
                target = target,
                operation = operation,
                method = "GET",
                connectTimeoutMs = PROBE_TIMEOUT_MS,
                readTimeoutMs = PROBE_TIMEOUT_MS,
                headers = mapOf("Range" to "bytes=0-0", "Accept" to "application/vnd.github+json, */*;q=0.5"),
                followRedirects = true,
            )
            response.use { result ->
                val reachable = result.status in 200..499 && result.status != HttpURLConnection.HTTP_PROXY_AUTH
                if (reachable && result.status in 200..299) {
                    runCatching { result.connection.inputStream.use { it.read() } }
                }
                reachable
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun validateUrl(url: URL, target: UpdateTarget) {
        val uri = runCatching { URI(url.toExternalForm()) }.getOrElse { throw UpdateException("更新地址格式无效", it) }
        if (!uri.scheme.equals("https", true) || uri.userInfo != null ||
            (uri.port != -1 && uri.port != 443) || uri.fragment != null
        ) throw UpdateException("拒绝非安全的更新地址")

        val host = uri.host?.lowercase(Locale.ROOT) ?: throw UpdateException("更新地址缺少主机名")
        val path = uri.path.orEmpty()
        val hostAllowed = when (host) {
            "api.github.com" -> path.startsWith("/repos/${target.repository}/")
            "github.com" -> path.startsWith("/${target.repository}/")
            "gh-proxy.com" -> {
                val proxied = path.removePrefix("/")
                proxied.startsWith("https://api.github.com/repos/${target.repository}/") ||
                    proxied.startsWith("https://github.com/${target.repository}/")
            }
            "objects.githubusercontent.com", "release-assets.githubusercontent.com" -> true
            else -> false
        }
        if (!hostAllowed) throw UpdateException("拒绝非官方 GitHub 主机或仓库")
    }

    private fun validateReleaseAssetUrl(rawUrl: String, target: UpdateTarget, tag: String) {
        val url = runCatching { URL(rawUrl) }.getOrElse { throw UpdateException("Release 文件地址无效", it) }
        validateUrl(url, target)
        if (!url.host.equals("github.com", true)) throw UpdateException("Release 文件必须来自对应 GitHub 仓库")
        val expectedPrefix = "/${target.repository}/releases/download/"
        if (!url.path.startsWith(expectedPrefix)) throw UpdateException("Release 文件不属于指定仓库")
        val rest = url.path.removePrefix(expectedPrefix).split('/', limit = 2)
        if (rest.size != 2 || decodePathSegment(rest[0]) != tag) {
            throw UpdateException("Release 文件与更新标签不匹配")
        }
    }

    private fun validateArtifactContentType(connection: HttpURLConnection, target: UpdateTarget) {
        rejectHtml(connection, "更新文件")
        val contentType = connection.contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (contentType.isEmpty() || contentType in ALLOWED_BINARY_CONTENT_TYPES) return
        if (contentType == "application/zip" && target == UpdateTarget.MODULE) return
        throw UpdateException("服务器返回了非预期的文件类型")
    }

    private fun rejectHtml(connection: HttpURLConnection, label: String) {
        val contentType = connection.contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (contentType == "text/html" || contentType == "application/xhtml+xml") {
            throw UpdateException("服务器返回了 HTML 页面，不是有效的 $label")
        }
    }

    private fun ensureDirectory(directory: File): File {
        if (!directory.exists() && !directory.mkdirs()) throw UpdateException("无法创建更新缓存目录")
        val canonical = directory.canonicalFile
        if (!canonical.isDirectory) throw UpdateException("更新缓存路径不是目录")
        return canonical
    }

    private fun cacheFile(directory: File, release: UpdateRelease, asset: UpdateAsset, digest: String): File {
        val safeTag = safeFileSegment(release.tagName, 48)
        val safeName = safeFileSegment(asset.name, 100)
        val outputName = "${release.target.name.lowercase(Locale.ROOT)}-$safeTag-$safeName-${digest.lowercase(Locale.ROOT)}"
        val expected = File(directory, outputName).canonicalFile
        if (expected.parentFile != directory.canonicalFile) throw UpdateException("更新缓存路径无效")
        return expected
    }

    private fun safeFileSegment(value: String, maxChars: Int): String {
        val safe = value.map { char -> if (char in "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789._-") char else '_' }
            .joinToString("")
            .trim('.', '_')
            .take(maxChars)
        return safe.ifBlank { "release" }
    }

    private fun isValidFile(file: File, expectedSize: Long, expectedDigest: String): Boolean {
        if (!file.isFile || expectedSize <= 0 || file.length() != expectedSize) return false
        return runCatching { sha256(file).equals(expectedDigest, ignoreCase = true) }.getOrDefault(false)
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        }
        return digest.digest().toHexString()
    }

    private fun isTransient(status: Int): Boolean = status == 408 || status == 425 || status in 500..599

    private fun isTransient(error: Throwable): Boolean =
        error is IOException && error !is UpdateException

    private fun httpError(action: String, status: Int) = UpdateException("${action}失败（HTTP $status）")

    private fun closeConnection(connection: HttpURLConnection, operation: NetworkOperation) {
        operation.remove(connection)
        runCatching { connection.disconnect() }
    }

    private suspend fun <T> onNetworkThread(block: (NetworkOperation) -> T): T =
        suspendCancellableCoroutine { continuation ->
            val operation = NetworkOperation()
            val worker = Thread({
                try {
                    operation.checkActive()
                    val result = block(operation)
                    continuation.resumeWith(Result.success(result))
                } catch (error: Throwable) {
                    continuation.resumeWith(Result.failure(error))
                } finally {
                    operation.deleteTemporaryFile()
                }
            }, "freepps-update-network").apply { isDaemon = true }
            continuation.invokeOnCancellation {
                operation.cancel()
                worker.interrupt()
            }
            worker.start()
        }

    private class OpenResponse(
        val connection: HttpURLConnection,
        val status: Int,
        val finalUrl: URL,
        private val operation: NetworkOperation,
    ) : AutoCloseable {
        override fun close() {
            operation.remove(connection)
            runCatching { connection.disconnect() }
        }
    }

    internal class NetworkOperation {
        private val cancelled = AtomicBoolean(false)
        private val connections = ConcurrentHashMap.newKeySet<HttpURLConnection>()
        private val children = ConcurrentHashMap.newKeySet<NetworkOperation>()
        @Volatile private var temporaryFile: File? = null

        fun checkActive() {
            if (cancelled.get() || Thread.currentThread().isInterrupted) {
                throw CancellationException("Update operation cancelled")
            }
        }

        fun register(connection: HttpURLConnection) {
            checkActive()
            connections += connection
            if (cancelled.get()) {
                connections -= connection
                connection.disconnect()
                checkActive()
            }
        }

        fun remove(connection: HttpURLConnection) {
            connections -= connection
        }

        fun registerChild(child: NetworkOperation) {
            checkActive()
            children += child
            if (cancelled.get()) {
                children -= child
                child.cancel()
                checkActive()
            }
        }

        fun removeChild(child: NetworkOperation) {
            children -= child
        }

        fun setTemporaryFile(file: File) {
            temporaryFile = file
            if (cancelled.get()) deleteTemporaryFile()
            checkActive()
        }

        fun replaceTemporaryFile(old: File, new: File) {
            if (temporaryFile == old) temporaryFile = new
            if (cancelled.get()) {
                if (temporaryFile == new) {
                    deleteTemporaryFile()
                } else {
                    // Cancellation may have cleared the old path before this replacement arrived.
                    deleteOwnedTemporaryFile(new)
                }
            }
        }

        fun clearTemporaryFile(file: File) {
            if (temporaryFile == file) temporaryFile = null
        }

        fun deleteTemporaryFile() {
            val file = temporaryFile
            temporaryFile = null
            deleteOwnedTemporaryFile(file)
        }

        private fun deleteOwnedTemporaryFile(file: File?) {
            if (file != null && file.name.startsWith(".freepps-update-") && file.name.endsWith(".part")) {
                runCatching { file.delete() }
            }
        }

        fun cancel() {
            if (!cancelled.compareAndSet(false, true)) return
            children.toList().forEach(NetworkOperation::cancel)
            connections.toList().forEach { connection ->
                connections -= connection
                runCatching { connection.disconnect() }
            }
            deleteTemporaryFile()
        }
    }

    companion object {
        private const val USER_AGENT = "FreePPS-Android-Updater"
        private const val GITHUB_API_VERSION = "2022-11-28"
        private const val MAX_REDIRECTS = 5
        private const val MAX_TRANSIENT_RETRIES = 1
        private const val MAX_JSON_BYTES = 2 * 1024 * 1024
        private const val MAX_CHECKSUM_BYTES = 4096
        private const val PROBE_TIMEOUT_MS = 5000
        private const val API_CONNECT_TIMEOUT_MS = 5000
        private const val API_READ_TIMEOUT_MS = 8000
        private const val DOWNLOAD_CONNECT_TIMEOUT_MS = 10_000
        private const val DOWNLOAD_READ_TIMEOUT_MS = 30_000
        private val ALLOWED_BINARY_CONTENT_TYPES = setOf(
            "application/octet-stream",
            "application/vnd.android.package-archive",
            "application/x-zip-compressed",
            "application/zip",
            "binary/octet-stream",
        )

        internal fun maxDownloadBytes(target: UpdateTarget): Long = when (target) {
            UpdateTarget.APP -> 128L * 1024 * 1024
            UpdateTarget.MODULE -> 256L * 1024 * 1024
        }

        private fun isSha256(value: String): Boolean =
            value.length == 64 && value.all { it in "0123456789abcdefABCDEF" }

        private fun decodePathSegment(value: String): String = runCatching {
            java.net.URLDecoder.decode(value.replace("+", "%2B"), Charsets.UTF_8.name())
        }.getOrDefault(value)

        private fun isRedirect(status: Int): Boolean = status in setOf(301, 302, 303, 307, 308)

        private fun Long.toIntSafe(): Int = if (this > Int.MAX_VALUE) Int.MAX_VALUE else if (this < 0) 0 else toInt()

        private fun ByteArray.toHexString(): String = joinToString("") { byte -> "%02x".format(byte) }
    }
}

class UpdateException(message: String, cause: Throwable? = null) : IOException(message, cause)
