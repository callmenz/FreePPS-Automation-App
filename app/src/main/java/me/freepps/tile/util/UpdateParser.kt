package me.freepps.tile.util

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

enum class UpdateTarget(val repository: String) {
    APP("callmenz/FreePPS-Automation-App"),
    MODULE("callmenz/FreePPS-Automation"),
}

data class ReleaseVersion(val name: String, val code: Long? = null)

data class UpdateAsset(
    val name: String,
    val sizeBytes: Long,
    val downloadUrl: String,
    val sha256: String? = null,
    val checksumUrl: String? = null,
)

data class UpdateRelease(
    val target: UpdateTarget,
    val tagName: String,
    val version: ReleaseVersion,
    val publishedAt: String,
    val pageUrl: String,
    val notes: String,
    val asset: UpdateAsset?,
)

/** Normalizes GitHub release payloads once, before they cross into UI/controller code. */
object UpdateParser {
    private val taggedVersion = Regex("^(\\d+)-v?([0-9]+(?:\\.[0-9]+){1,4})$")
    private val plainVersion = Regex("^v?([0-9]+(?:\\.[0-9]+){1,4})$")
    private val embeddedVersion = Regex("(?<![A-Za-z0-9])v?([0-9]+(?:\\.[0-9]+){1,4})(?![A-Za-z0-9])")
    private val safeTag = Regex("^[A-Za-z0-9][A-Za-z0-9._+~-]{0,127}$")
    private val shaLine = Regex("^([0-9a-fA-F]{64})(?:[ \\t]+\\*?(.+?))?[ \\t]*$")

    fun parseRelease(json: String, target: UpdateTarget): UpdateRelease? {
        val root = JSONObject(json)
        if (root.optBoolean("draft", false) || root.optBoolean("prerelease", false)) return null

        val tagName = root.optString("tag_name").trim()
        if (!safeTag.matches(tagName)) return null
        val title = root.optString("name").trim()
        val assetsJson = root.optJSONArray("assets") ?: JSONArray()
        val candidateAsset = findAsset(assetsJson, target)
        val version = parseVersion(tagName)
            ?: parseVersion(title)
            ?: candidateAsset?.let { parseVersion(it.first) }
            ?: return null

        val rawPageUrl = root.optString("html_url").takeIf { it.isNotBlank() }
        val pageUrl = rawPageUrl?.takeIf { isReleasePage(it, target, tagName) }
            ?: canonicalReleasePage(target, tagName)

        val asset = candidateAsset?.let { (name, jsonAsset) ->
            val size = jsonAsset.optLong("size", -1L)
            val rawUrl = jsonAsset.optString("browser_download_url")
            val expectedPrefix = "https://github.com/${target.repository}/releases/download/"
            if (size <= 0 || size > UpdateClient.maxDownloadBytes(target) ||
                !isSafeAssetName(name, target) || !rawUrl.startsWith(expectedPrefix) ||
                !isReleaseAssetUrl(rawUrl, target, tagName, name)
            ) {
                null
            } else {
                val digest = jsonAsset.optString("digest")
                    .takeIf { it.startsWith("sha256:", ignoreCase = true) }
                    ?.substringAfter(':')
                    ?.takeIf(::isSha256)
                    ?.lowercase(Locale.ROOT)
                val checksum = findChecksumAsset(assetsJson, name, target, tagName)
                UpdateAsset(
                    name = name,
                    sizeBytes = size,
                    downloadUrl = rawUrl,
                    sha256 = digest,
                    checksumUrl = checksum,
                )
            }
        }

        return UpdateRelease(
            target = target,
            tagName = tagName,
            version = version,
            publishedAt = root.optString("published_at"),
            pageUrl = pageUrl,
            notes = root.optString("body").take(MAX_NOTES_CHARS),
            asset = asset,
        )
    }

    /** Parses the tag from GitHub's same-repository /releases/latest redirect. */
    fun parseRedirect(location: String?, target: UpdateTarget): UpdateRelease? {
        if (location.isNullOrBlank()) return null
        val uri = runCatching { URI("https://github.com/${target.repository}/releases/latest").resolve(location) }
            .getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true) ||
            !uri.host.equals("github.com", ignoreCase = true) ||
            uri.userInfo != null || (uri.port != -1 && uri.port != 443)
        ) return null

        val prefix = "/${target.repository}/releases/tag/"
        if (!uri.path.startsWith(prefix)) return null
        val rawTag = uri.path.removePrefix(prefix).takeIf { it.isNotBlank() } ?: return null
        val tag = runCatching {
            URLDecoder.decode(rawTag.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }.getOrNull() ?: return null
        if (!safeTag.matches(tag)) return null
        val version = parseVersion(tag) ?: return null
        return UpdateRelease(
            target = target,
            tagName = tag,
            version = version,
            publishedAt = "",
            pageUrl = canonicalReleasePage(target, tag),
            notes = "",
            asset = null,
        )
    }

    fun isNewer(release: UpdateRelease, current: ReleaseVersion): Boolean {
        val releaseCode = release.version.code
        val currentCode = current.code
        if (releaseCode != null && currentCode != null) return releaseCode > currentCode
        val nextParts = numericVersionParts(release.version.name) ?: return false
        val currentParts = numericVersionParts(current.name) ?: return false
        val count = maxOf(nextParts.size, currentParts.size)
        for (index in 0 until count) {
            val comparison = nextParts.getOrElse(index) { 0L }
                .compareTo(currentParts.getOrElse(index) { 0L })
            if (comparison != 0) return comparison > 0
        }
        return false
    }

    fun parseModuleVersion(properties: String): ReleaseVersion? {
        val values = properties.lineSequence()
            .map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith('#') && !it.startsWith('!') }
            .mapNotNull { line ->
                val separator = line.indexOf('=')
                if (separator <= 0) null else line.substring(0, separator).trim() to line.substring(separator + 1).trim()
            }
            .toMap()
        val name = values["version"]?.removePrefix("v")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val code = values["versionCode"]?.toLongOrNull()?.takeIf { it > 0L }
        val parsed = parseVersion(name)
        return ReleaseVersion(name = parsed?.name ?: name, code = code ?: parsed?.code)
    }

    fun formatNotes(markdown: String): String {
        val out = ArrayList<String>()
        var inFence = false
        markdown.lineSequence().forEach { rawLine ->
            var line = rawLine.trim()
            if (line.startsWith("```") || line.startsWith("~~~")) {
                inFence = !inFence
                return@forEach
            }
            if (inFence || line.isEmpty()) return@forEach
            line = when {
                line.startsWith("###### ") -> "【${line.drop(7).trim()}】"
                line.startsWith("##### ") -> "【${line.drop(6).trim()}】"
                line.startsWith("#### ") -> "【${line.drop(5).trim()}】"
                line.startsWith("### ") -> "【${line.drop(4).trim()}】"
                line.startsWith("## ") -> "【${line.drop(3).trim()}】"
                line.startsWith("# ") -> "【${line.drop(2).trim()}】"
                Regex("^[-*+]\\s+").containsMatchIn(line) -> "• ${line.replaceFirst(Regex("^[-*+]\\s+"), "")}"
                Regex("^\\d+\\.\\s+").containsMatchIn(line) -> "• ${line.replaceFirst(Regex("^\\d+\\.\\s+"), "")}"
                else -> line
            }
            line = line
                .replace(Regex("!\\[([^]]*)]\\([^)]*\\)"), "$1")
                .replace(Regex("\\[([^]]+)]\\(([^)]+)\\)"), "$1 ($2)")
                .replace(Regex("<https?://([^>]+)>"), "$1")
                .replace(Regex("<[^>]+>"), "")
                .replace(Regex("\\*\\*(.+?)\\*\\*|__(.+?)__"), "$1$2")
                .replace(Regex("(?<!\\*)\\*([^*]+)\\*(?!\\*)|(?<!_)_([^_]+)_(?!_)"), "$1$2")
                .replace(Regex("~~(.+?)~~"), "$1")
                .replace("`", "")
                .trim()
            if (line.isNotEmpty()) out += line
        }
        return out.joinToString("\n")
    }

    fun formatSize(bytes: Long): String {
        if (bytes < 0) return "—"
        val unit = when {
            bytes >= 1024L * 1024L * 1024L -> "GB" to (1024.0 * 1024 * 1024)
            bytes >= 1024L * 1024L -> "MB" to (1024.0 * 1024)
            bytes >= 1024L -> "KB" to 1024.0
            else -> return "$bytes B"
        }
        return String.format(Locale.ROOT, "%.2f %s", bytes / unit.second, unit.first)
    }

    /** Formats GitHub's ISO-8601 publication timestamp in the requested local zone and locale. */
    fun formatPublishedAt(
        publishedAt: String,
        zoneId: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        if (publishedAt.isBlank()) return ""
        val timestamp = publishedAt.trim()
        val instant = runCatching { OffsetDateTime.parse(timestamp).toInstant() }
            .recoverCatching { Instant.parse(timestamp) }
            .getOrNull() ?: return ""
        return runCatching {
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
                .withLocale(locale)
                .format(instant.atZone(zoneId))
        }.getOrDefault("")
    }

    /** Accepts sha256sum output, a filename-bound digest, or a single bare digest. */
    fun parseChecksum(text: String, assetName: String): String? {
        if (text.length > MAX_CHECKSUM_CHARS) return null
        val lines = text.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        if (lines.size == 1 && isSha256(lines.single())) return lines.single().lowercase(Locale.ROOT)
        return lines.asSequence().mapNotNull { line ->
            val match = shaLine.matchEntire(line) ?: return@mapNotNull null
            val filename = match.groupValues.getOrNull(2).orEmpty().trim()
            if (filename != assetName) null else match.groupValues[1].lowercase(Locale.ROOT)
        }.firstOrNull()
    }

    internal fun parseVersion(candidate: String): ReleaseVersion? {
        val value = candidate.trim().removeSurrounding("`", "`")
        taggedVersion.matchEntire(value)?.let { match ->
            val code = match.groupValues[1].toLongOrNull() ?: return null
            return ReleaseVersion(match.groupValues[2], code)
        }
        plainVersion.matchEntire(value)?.let { match -> return ReleaseVersion(match.groupValues[1]) }
        embeddedVersion.find(value)?.let { match -> return ReleaseVersion(match.groupValues[1]) }
        return null
    }

    private fun findAsset(assets: JSONArray, target: UpdateTarget): Pair<String, JSONObject>? {
        for (index in 0 until assets.length()) {
            val item = assets.optJSONObject(index) ?: continue
            val name = item.optString("name").trim()
            if (isSafeAssetName(name, target) && isExpectedArtifact(name, target)) return name to item
        }
        return null
    }

    private fun findChecksumAsset(
        assets: JSONArray,
        assetName: String,
        target: UpdateTarget,
        tag: String,
    ): String? {
        val exactNames = setOf("$assetName.sha256", "${assetName.substringBeforeLast('.')}.sha256")
        for (index in 0 until assets.length()) {
            val item = assets.optJSONObject(index) ?: continue
            val name = item.optString("name").trim()
            if (name !in exactNames) continue
            val url = item.optString("browser_download_url")
            if (isSafeAssetName(name, target) && isReleaseAssetUrl(url, target, tag, name)) return url
        }
        return null
    }

    private fun isExpectedArtifact(name: String, target: UpdateTarget): Boolean = when (target) {
        UpdateTarget.APP -> name.endsWith(".apk", ignoreCase = true) && name.startsWith("FreePPS-App")
        UpdateTarget.MODULE -> name.endsWith(".zip", ignoreCase = true) && name.startsWith("FreePPS_v")
    }

    private fun isSafeAssetName(name: String, target: UpdateTarget): Boolean {
        if (name.isBlank() || name.length > 180 || name == "." || name == "..") return false
        if (name.any { it !in "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789._-" }) return false
        return when (target) {
            UpdateTarget.APP -> name.endsWith(".apk.sha256", true) || name.endsWith(".apk", true)
            UpdateTarget.MODULE -> name.endsWith(".zip.sha256", true) || name.endsWith(".sha256", true) || name.endsWith(".zip", true)
        }
    }

    private fun isReleaseAssetUrl(url: String, target: UpdateTarget, tag: String, assetName: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", true) || !uri.host.equals("github.com", true) || uri.userInfo != null ||
            (uri.port != -1 && uri.port != 443)
        ) return false
        val prefix = "/${target.repository}/releases/download/"
        if (!uri.path.startsWith(prefix)) return false
        val suffix = uri.path.removePrefix(prefix).split('/', limit = 2)
        if (suffix.size != 2) return false
        val decodedTag = runCatching {
            URLDecoder.decode(suffix[0].replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }.getOrNull()
        val decodedName = runCatching {
            URLDecoder.decode(suffix[1].replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }.getOrNull()
        return decodedTag == tag && decodedName == assetName
    }

    private fun isReleasePage(url: String, target: UpdateTarget, tag: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", true) || !uri.host.equals("github.com", true) || uri.userInfo != null ||
            (uri.port != -1 && uri.port != 443)
        ) return false
        val expected = "/${target.repository}/releases/tag/"
        if (!uri.path.startsWith(expected)) return false
        val pageTag = uri.path.removePrefix(expected)
        return runCatching {
            URLDecoder.decode(pageTag.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }.getOrNull() == tag
    }

    private fun canonicalReleasePage(target: UpdateTarget, tag: String): String =
        "https://github.com/${target.repository}/releases/tag/${encodePathSegment(tag)}"

    private fun encodePathSegment(value: String): String =
        java.net.URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private fun numericVersionParts(version: String): List<Long>? {
        val normalized = version.trim().removePrefix("v").removePrefix("V")
        if (!Regex("\\d+(?:\\.\\d+){1,4}").matches(normalized)) return null
        return normalized.split('.').map { it.toLongOrNull() ?: return null }
    }

    private fun isSha256(value: String): Boolean = value.length == 64 && value.all { it in "0123456789abcdefABCDEF" }

    private const val MAX_NOTES_CHARS = 64 * 1024
    private const val MAX_CHECKSUM_CHARS = 4096
}
