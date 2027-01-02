package dev.computindo.danywhere

import dev.computindo.danywhere.update.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {
    @Test
    fun normalizesAndComparesSemverTags() {
        assertEquals("0.1.6", AppUpdater.normalizeVersion("v0.1.6"))
        assertEquals("1.2.0", AppUpdater.normalizeVersion("V1.2.0-beta1"))
        assertTrue(AppUpdater.isNewerVersion("0.1.5", "v0.1.6"))
        assertTrue(AppUpdater.isNewerVersion("0.1.9", "v0.2.0"))
        assertTrue(AppUpdater.isNewerVersion("0.1", "0.1.1"))
        assertFalse(AppUpdater.isNewerVersion("0.1.6", "v0.1.6"))
        assertFalse(AppUpdater.isNewerVersion("0.1.7", "v0.1.6"))
        assertFalse(AppUpdater.isNewerVersion("invalid", "v0.1.6"))
    }

    @Test
    fun selectsArm64ReleaseApkFromGithubJson() {
        val json = """
            {
              "tag_name": "v0.1.6",
              "html_url": "https://github.com/naufalxpro21-oss/danywhere/releases/tag/v0.1.6",
              "body": "Perbaikan unduhan IG & updater paralel.",
              "assets": [
                {
                  "name": "danywhere-debug.apk",
                  "browser_download_url": "https://github.com/naufalxpro21-oss/danywhere/releases/download/v0.1.6/danywhere-debug.apk",
                  "size": 1000
                },
                {
                  "name": "danywhere-universal-release.apk",
                  "browser_download_url": "https://github.com/naufalxpro21-oss/danywhere/releases/download/v0.1.6/danywhere-universal-release.apk",
                  "size": 2000
                },
                {
                  "name": "danywhere-arm64-v8a-release.apk",
                  "browser_download_url": "https://github.com/naufalxpro21-oss/danywhere/releases/download/v0.1.6/danywhere-arm64-v8a-release.apk",
                  "size": 3000
                }
              ]
            }
        """.trimIndent()

        val release = AppUpdater.parseLatestRelease(json)
        assertNotNull(release)
        assertEquals("v0.1.6", release!!.tagName)
        assertEquals("0.1.6", release.versionName)
        assertEquals("danywhere-arm64-v8a-release.apk", release.apkAsset.name)
        assertEquals(3000L, release.apkAsset.sizeBytes)
    }

    @Test
    fun returnsNullForMissingAssetsOrInvalidJson() {
        assertNull(AppUpdater.parseLatestRelease("not json"))
        assertNull(AppUpdater.parseLatestRelease("""{"tag_name":"v0.1.6","assets":[]}"""))
        assertNull(
            AppUpdater.parseLatestRelease(
                """{"tag_name":"v0.1.6","assets":[{"name":"notes.txt","browser_download_url":"https://example.com/notes.txt","size":10}]}""",
            ),
        )
    }

    @Test
    fun parsesLatestTagAndExpandedAssetsHtmlFallback() {
        assertEquals(
            "v0.1.7",
            AppUpdater.parseLatestTagFromLocation("https://github.com/naufalxpro21-oss/danywhere/releases/tag/v0.1.7"),
        )
        assertNull(AppUpdater.parseLatestTagFromLocation("https://github.com/naufalxpro21-oss/danywhere/releases"))

        val html = """
            <ul>
              <li><a href="/naufalxpro21-oss/danywhere/releases/download/v0.1.7/app-release.apk">app-release.apk</a></li>
              <li><a href="/naufalxpro21-oss/danywhere/archive/refs/tags/v0.1.7.zip">Source code</a></li>
            </ul>
        """.trimIndent()
        val info = AppUpdater.parseExpandedAssetsHtml("v0.1.7", html)
        assertNotNull(info)
        assertEquals("v0.1.7", info!!.tagName)
        assertEquals("0.1.7", info.versionName)
        assertEquals("app-release.apk", info.apkAsset.name)
        assertEquals(
            "https://github.com/naufalxpro21-oss/danywhere/releases/download/v0.1.7/app-release.apk",
            info.apkAsset.downloadUrl,
        )

        val wrongTagHtml = """
            <ul>
              <li><a href="/naufalxpro21-oss/danywhere/releases/download/v0.0.1/app-release.apk">app-release.apk</a></li>
            </ul>
        """.trimIndent()
        assertNull(AppUpdater.parseExpandedAssetsHtml("v0.1.7", wrongTagHtml))
    }

    @Test
    fun parsesSha256DigestFromGithubReleaseJson() {
        val digestHex = "a".repeat(64)
        val json = """
            {
              "tag_name": "v0.1.13",
              "html_url": "https://github.com/naufalxpro21-oss/danywhere/releases/tag/v0.1.13",
              "body": "Notes",
              "assets": [
                {
                  "name": "app-release.apk",
                  "browser_download_url": "https://github.com/naufalxpro21-oss/danywhere/releases/download/v0.1.13/app-release.apk",
                  "size": 12345,
                  "digest": "sha256:$digestHex"
                }
              ]
            }
        """.trimIndent()
        val info = AppUpdater.parseLatestRelease(json)
        assertNotNull(info)
        assertEquals(digestHex, info!!.apkAsset.sha256)
    }
}
