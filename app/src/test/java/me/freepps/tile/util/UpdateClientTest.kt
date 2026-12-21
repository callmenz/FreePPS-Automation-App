package me.freepps.tile.util

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.path.createTempDirectory
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateClientTest {
    @Test
    fun cancellationDuringTemporaryFileRotationDeletesNewOwnedFile() {
        val folder = createTempDirectory("freepps-update-cancel-rotation-").toFile()
        try {
            val current = File.createTempFile(".freepps-update-current-", ".part", folder)
            val replacement = File.createTempFile(".freepps-update-replacement-", ".part", folder)
            val operation = UpdateClient.NetworkOperation()
            operation.setTemporaryFile(current)

            operation.cancel()
            operation.replaceTemporaryFile(current, replacement)

            assertFalse(current.exists())
            assertFalse(replacement.exists())
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun downloadsOnlyWhenExactSizeAndSha256MatchAndRevalidatesCache() = runTest {
        val bytes = "good".toByteArray()
        val digest = sha256(bytes)
        val releaseUrl = appAssetUrl("FreePPS-App_v1.7.6.121705.apk")
        val responses = mapOf(
            API_URL to Reply(200, releaseJson(releaseUrl, bytes.size.toLong(), digest).toByteArray(), "application/json"),
            releaseUrl to Reply(200, bytes, "application/vnd.android.package-archive"),
        )
        val client = client(responses)
        val release = client.latest(UpdateTarget.APP)!!
        val folder = createTempDirectory("freepps-update-client-test-").toFile()
        try {
            val progress = mutableListOf<Pair<Long, Long>>()
            val file = client.download(release, folder) { downloaded, total -> progress += downloaded to total }

            assertEquals(bytes.toList(), file.readBytes().toList())
            assertTrue(file.name.contains("2026121705-1.7.6.121705"))
            assertTrue(file.name.contains(digest))
            assertEquals(bytes.size.toLong() to bytes.size.toLong(), progress.last())
            assertTrue(client.isVerifiedCache(release, file))

            file.writeBytes("evil".toByteArray())
            assertFalse(client.isVerifiedCache(release, file))
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun rejectsWrongContentLengthAndLeavesNoPartialFile() = runTest {
        val bytes = "good".toByteArray()
        val releaseUrl = appAssetUrl("FreePPS-App_v1.7.6.121705.apk")
        val responses = mapOf(
            API_URL to Reply(200, releaseJson(releaseUrl, 5, sha256(bytes)).toByteArray(), "application/json"),
            releaseUrl to Reply(200, bytes, "application/octet-stream"),
        )
        val folder = createTempDirectory("freepps-update-size-test-").toFile()
        try {
            val failed = runCatching { client(responses).download(client(responses).latest(UpdateTarget.APP)!!, folder) { _, _ -> } }
            assertTrue(failed.isFailure)
            assertTrue(folder.listFiles().orEmpty().none { it.name.endsWith(".part") })
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun refusesUntrustedUrlAndHtmlArtifactWithoutLeavingTemporaryFiles() = runTest {
        val body = "good".toByteArray()
        val digest = sha256(body)
        val folder = createTempDirectory("freepps-update-host-test-").toFile()
        try {
            val forged = UpdateRelease(
                target = UpdateTarget.APP,
                tagName = "2026121705-1.7.6.121705",
                version = ReleaseVersion("1.7.6.121705", 2026121705),
                publishedAt = "",
                pageUrl = "https://github.com/callmenz/FreePPS-Automation-App/releases/tag/2026121705-1.7.6.121705",
                notes = "",
                asset = UpdateAsset("FreePPS-App_v1.7.6.121705.apk", 4, "https://example.com/evil.apk", digest),
            )
            assertTrue(runCatching { client(emptyMap()).download(forged, folder) { _, _ -> } }.isFailure)
            assertTrue(folder.listFiles().orEmpty().isEmpty())

            val releaseUrl = appAssetUrl("FreePPS-App_v1.7.6.121705.apk")
            val responses = mapOf(
                API_URL to Reply(200, releaseJson(releaseUrl, body.size.toLong(), digest).toByteArray(), "application/json"),
                releaseUrl to Reply(200, body, "text/html"),
            )
            val updateClient = client(responses)
            assertTrue(runCatching {
                updateClient.download(updateClient.latest(UpdateTarget.APP)!!, folder) { _, _ -> }
            }.isFailure)
            assertTrue(folder.listFiles().orEmpty().none { it.name.endsWith(".part") })
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun latestReturnsNullOnlyForRealNoReleaseAndThrowsOnMalformedOrUnknownVersionPayload() = runTest {
        val noRelease = client(mapOf(API_URL to Reply(404, byteArrayOf(), "application/json")))
        assertEquals(null, noRelease.latest(UpdateTarget.APP))

        val unsupportedVersionPayload = JSONObject()
            .put("tag_name", "latest")
            .put("name", "FreePPS release")
            .put("draft", false)
            .put("prerelease", false)
            .put("assets", JSONArray())
            .toString()
        for (payload in listOf("not-json", unsupportedVersionPayload)) {
            val result = runCatching {
                client(mapOf(API_URL to Reply(200, payload.toByteArray(), "application/json")))
                    .latest(UpdateTarget.APP)
            }
            assertTrue("Expected malformed latest payload to fail", result.isFailure)
        }
    }

    @Test
    fun latestTreatsGitHubReleaseListingRedirectAsNoStableReleaseOnlyForSameRepository() = runTest {
        val repository = UpdateTarget.APP.repository
        val apiUrl = "https://api.github.com/repos/$repository/releases/latest"
        val latestUrl = "https://github.com/$repository/releases/latest"
        val listingRedirect = mapOf(
            apiUrl to Reply(403, byteArrayOf(), "application/json"),
            latestUrl to Reply(
                status = 302,
                body = byteArrayOf(),
                contentType = "text/html",
                headers = mapOf("Location" to "https://github.com/$repository/releases"),
            ),
        )
        assertEquals(null, client(listingRedirect).latest(UpdateTarget.APP))

        val unrelatedRedirect = listingRedirect.toMutableMap().apply {
            put(
                latestUrl,
                Reply(
                    status = 302,
                    body = byteArrayOf(),
                    contentType = "text/html",
                    headers = mapOf("Location" to "https://github.com/$repository/login"),
                ),
            )
        }
        assertTrue(runCatching { client(unrelatedRedirect).latest(UpdateTarget.APP) }.isFailure)
    }

    @Test
    fun resolvesFilenameBoundChecksumAndFailsOverToProxyWithoutLeavingPartialFiles() = runTest {
        val bytes = "zip!".toByteArray()
        val digest = sha256(bytes)
        val tag = "2026121705-1.7.6.121705"
        val artifactName = "FreePPS-App_v1.7.6.121705.apk"
        val checksumName = "$artifactName.sha256"
        val artifactUrl = appAssetUrl(artifactName)
        val checksumUrl = artifactUrl + ".sha256"
        val proxyArtifactUrl = "https://gh-proxy.com/$artifactUrl"
        val releasePayload = JSONObject()
            .put("tag_name", tag)
            .put("name", "FreePPS 1.7.6.121705")
            .put("draft", false)
            .put("prerelease", false)
            .put("html_url", "https://github.com/callmenz/FreePPS-Automation-App/releases/tag/$tag")
            .put("assets", JSONArray()
                .put(JSONObject()
                    .put("name", artifactName)
                    .put("size", bytes.size)
                    .put("browser_download_url", artifactUrl))
                .put(JSONObject()
                    .put("name", checksumName)
                    .put("size", 80)
                    .put("browser_download_url", checksumUrl)))
            .toString()
        val responses = mapOf(
            API_URL to Reply(200, releasePayload.toByteArray(), "application/json"),
            checksumUrl to Reply(200, "$digest  $artifactName\n".toByteArray(), "text/plain"),
            artifactUrl to Reply(503, byteArrayOf(), "text/plain"),
            proxyArtifactUrl to Reply(200, bytes, "application/octet-stream"),
        )
        val client = client(responses) { url ->
            if (url.toExternalForm() == artifactUrl || url.toExternalForm() == checksumUrl) {
                listOf(url, URL("https://gh-proxy.com/${url.toExternalForm()}"))
            } else {
                listOf(url)
            }
        }
        val folder = createTempDirectory("freepps-update-route-test-").toFile()
        try {
            val release = client.latest(UpdateTarget.APP)!!
            assertEquals(digest, release.asset!!.sha256)
            val file = client.download(release, folder) { _, _ -> }
            assertEquals(bytes.toList(), file.readBytes().toList())
            assertTrue(client.isVerifiedCache(release, file))
            assertTrue(folder.listFiles().orEmpty().none { it.name.endsWith(".part") })
        } finally {
            folder.deleteRecursively()
        }
    }

    private fun client(
        responses: Map<String, Reply>,
        routeOverride: (URL) -> List<URL> = { listOf(it) },
    ): UpdateClient {
        val stableResponses = ConcurrentHashMap(responses)
        return UpdateClient(
            connectionFactory = { url ->
                val reply = stableResponses[url.toExternalForm()]
                    ?: throw IOException("Unexpected URL: ${url.toExternalForm()}")
                StubConnection(url, reply)
            },
            routeOverride = routeOverride,
        )
    }

    private fun releaseJson(url: String, size: Long, digest: String): String {
        val tag = "2026121705-1.7.6.121705"
        val name = url.substringAfterLast('/')
        return JSONObject()
            .put("tag_name", tag)
            .put("name", "FreePPS 1.7.6.121705")
            .put("draft", false)
            .put("prerelease", false)
            .put("html_url", "https://github.com/callmenz/FreePPS-Automation-App/releases/tag/$tag")
            .put("published_at", "2026-12-17T09:00:00Z")
            .put("body", "release notes")
            .put("assets", JSONArray().put(
                JSONObject()
                    .put("name", name)
                    .put("size", size)
                    .put("digest", "sha256:$digest")
                    .put("browser_download_url", url),
            ))
            .toString()
    }

    private fun appAssetUrl(name: String): String =
        "https://github.com/callmenz/FreePPS-Automation-App/releases/download/2026121705-1.7.6.121705/$name"

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { "%02x".format(it) }

    private fun runTest(block: suspend () -> Unit) = kotlinx.coroutines.runBlocking { block() }

    private data class Reply(
        val status: Int,
        val body: ByteArray,
        val contentType: String,
        val headers: Map<String, String> = emptyMap(),
    )

    private class StubConnection(url: URL, private val reply: Reply) : HttpURLConnection(url) {
        override fun disconnect() = Unit
        override fun usingProxy(): Boolean = false
        override fun connect() = Unit
        override fun getResponseCode(): Int = reply.status
        override fun getContentType(): String = reply.contentType
        override fun getContentLengthLong(): Long = reply.body.size.toLong()
        override fun getHeaderField(name: String?): String? = reply.headers.entries
            .firstOrNull { it.key.equals(name, ignoreCase = true) }
            ?.value
        override fun getInputStream() = if (reply.status in 200..299) {
            ByteArrayInputStream(reply.body)
        } else {
            throw IOException("HTTP ${reply.status}")
        }
    }

    companion object {
        private const val API_URL = "https://api.github.com/repos/callmenz/FreePPS-Automation-App/releases/latest"
    }
}
