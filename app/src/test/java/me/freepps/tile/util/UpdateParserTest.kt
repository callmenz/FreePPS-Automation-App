package me.freepps.tile.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONArray
import org.json.JSONObject
import java.time.ZoneId
import java.util.Locale

class UpdateParserTest {
    @Test
    fun parsesStableReleaseAndExactRepositoryAsset() {
        val parsed = UpdateParser.parseRelease(
            appReleaseJson(
                name = "FreePPS-App_v1.7.6.121705.apk",
                tag = "2026121705-1.7.6.121705",
                digest = "a".repeat(64),
            ),
            UpdateTarget.APP,
        )

        assertNotNull(parsed)
        assertEquals("1.7.6.121705", parsed!!.version.name)
        assertEquals(2026121705L, parsed.version.code)
        assertEquals("a".repeat(64), parsed.asset!!.sha256)
        assertEquals("https://github.com/callmenz/FreePPS-Automation-App/releases/tag/2026121705-1.7.6.121705", parsed.pageUrl)
    }

    @Test
    fun excludesDraftAndPrereleaseAndRejectsWrongRepositoryAssetUrl() {
        assertNull(UpdateParser.parseRelease(appReleaseJson(draft = true), UpdateTarget.APP))
        assertNull(UpdateParser.parseRelease(appReleaseJson(prerelease = true), UpdateTarget.APP))

        val json = JSONObject(appReleaseJson())
            .put("assets", JSONArray().put(
                JSONObject()
                    .put("name", "FreePPS-App_v1.7.6.121705.apk")
                    .put("size", 100)
                    .put("browser_download_url", "https://github.com/someone/other/releases/download/tag/file.apk"),
            ))
            .toString()
        val parsed = UpdateParser.parseRelease(json, UpdateTarget.APP)

        assertNotNull(parsed)
        assertNull(parsed!!.asset)
    }

    @Test
    fun parsesOldTagRedirectAndRejectsOtherRepoOrInsecureLinks() {
        val oldFormat = UpdateParser.parseRedirect(
            "/callmenz/FreePPS-Automation-App/releases/tag/v1.7.6.121704",
            UpdateTarget.APP,
        )
        assertEquals("1.7.6.121704", oldFormat!!.version.name)
        assertNull(UpdateParser.parseRedirect(
            "https://github.com/other/repo/releases/tag/v1.7.6.121704",
            UpdateTarget.APP,
        ))
        assertNull(UpdateParser.parseRedirect(
            "http://github.com/callmenz/FreePPS-Automation-App/releases/tag/v1.7.6.121704",
            UpdateTarget.APP,
        ))
    }

    @Test
    fun comparesVersionCodesFirstAndFallsBackToNumericVersionSegments() {
        val release = UpdateParser.parseRelease(
            appReleaseJson(tag = "2026121705-1.7.6.121705"),
            UpdateTarget.APP,
        )!!

        assertTrue(UpdateParser.isNewer(release, ReleaseVersion("9.9.9.9", 2026121704L)))
        assertFalse(UpdateParser.isNewer(release, ReleaseVersion("1.7.6.121705", 2026121706L)))
        assertTrue(UpdateParser.isNewer(release.copy(version = ReleaseVersion("1.7.7.0")), ReleaseVersion("1.7.6.99")))
        assertFalse(UpdateParser.isNewer(release.copy(version = ReleaseVersion("1.7.6.121705")), ReleaseVersion("1.7.6.121705")))
    }

    @Test
    fun parsesModulePropertiesAndAssetSidecarChecksum() {
        val moduleVersion = UpdateParser.parseModuleVersion(
            "id=FreePPS\nversion=v1.7.7.121702\nversionCode=2026121702\n",
        )
        assertEquals(ReleaseVersion("1.7.7.121702", 2026121702L), moduleVersion)

        val hash = "0123456789abcdef".repeat(4)
        assertEquals(hash, UpdateParser.parseChecksum("$hash  FreePPS-App_v1.7.6.121705.apk\n", "FreePPS-App_v1.7.6.121705.apk"))
        assertEquals(hash, UpdateParser.parseChecksum("$hash\n", "FreePPS-App_v1.7.6.121705.apk"))
        assertNull(UpdateParser.parseChecksum("$hash  another.apk\n", "FreePPS-App_v1.7.6.121705.apk"))
        assertNull(UpdateParser.parseChecksum("$hash  other.apk\n", "FreePPS-App_v1.7.6.121705.apk"))
    }

    @Test
    fun formatsReleaseNotesAndSizesForCompactSheet() {
        val formatted = UpdateParser.formatNotes(
            "## 修复\n- **连接**问题\n1. [详情](https://example.com)\n```sh\necho hidden\n```",
        )
        assertEquals("【修复】\n• 连接问题\n• 详情 (https://example.com)", formatted)
        assertEquals("1 B", UpdateParser.formatSize(1))
        assertEquals("1.00 KB", UpdateParser.formatSize(1024))
        assertEquals("—", UpdateParser.formatSize(-1))
    }

    @Test
    fun formatsPublicationTimestampInRequestedLocalZoneAndHandlesInvalidValues() {
        val formatted = UpdateParser.formatPublishedAt(
            publishedAt = "2026-12-17T09:00:00Z",
            zoneId = ZoneId.of("America/Los_Angeles"),
            locale = Locale.US,
        )

        assertTrue(formatted.contains("1:00:00 AM"))
        assertEquals("", UpdateParser.formatPublishedAt(""))
        assertEquals("", UpdateParser.formatPublishedAt("not-a-timestamp"))
    }

    private fun appReleaseJson(
        name: String = "FreePPS-App_v1.7.6.121705.apk",
        tag: String = "2026121705-1.7.6.121705",
        digest: String? = null,
        draft: Boolean = false,
        prerelease: Boolean = false,
    ): String {
        val asset = JSONObject()
            .put("name", name)
            .put("size", 4)
            .put("browser_download_url", "https://github.com/callmenz/FreePPS-Automation-App/releases/download/$tag/$name")
        digest?.let { asset.put("digest", "sha256:$it") }
        return JSONObject()
            .put("tag_name", tag)
            .put("name", "FreePPS $tag")
            .put("draft", draft)
            .put("prerelease", prerelease)
            .put("html_url", "https://github.com/callmenz/FreePPS-Automation-App/releases/tag/$tag")
            .put("published_at", "2026-12-17T09:00:00Z")
            .put("body", "## 修复\n- Wi-Fi")
            .put("assets", JSONArray().put(asset))
            .toString()
    }
}
