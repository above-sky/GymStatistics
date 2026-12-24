package com.gymstatistics.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class AppUpdateCheckerTest {

    @Test
    fun comparesNumericAndPrereleaseVersionsAccurately() {
        assertEquals(0, compareVersions("1.6.8", "v1.6.8"))
        assertEquals(0, compareVersions("V1.6.0", "1.6"))
        assertTrue(isNewerVersion("1.6.8", "1.6.9"))
        assertTrue(isNewerVersion("1.6.9", "1.6.10"))
        assertTrue(isNewerVersion("1.6.9", "2.0.0"))
        assertFalse(isNewerVersion("1.6.8", "1.6.8"))
        assertFalse(isNewerVersion("1.6.10", "1.6.9"))

        // Final release is newer than a same-core prerelease tag.
        assertTrue(isNewerVersion("1.7.0-beta.1", "1.7.0"))
        assertFalse(isNewerVersion("1.7.0", "1.7.0-beta.1"))
    }

    @Test
    fun parsesGitHubLatestReleaseAndSelectsPreferredHttpsApk() {
        val body = """
            {
              "tag_name": "v1.6.9",
              "name": "GymStatistics 1.6.9",
              "body": "## 变更说明\n- 新增检查更新功能",
              "html_url": "https://github.com/above-sky/GymStatistics/releases/tag/1.6.9",
              "published_at": "2026-12-24T08:00:00Z",
              "assets": [
                {
                  "name": "notes.txt",
                  "size": 1024,
                  "browser_download_url": "https://github.com/above-sky/GymStatistics/releases/download/1.6.9/notes.txt"
                },
                {
                  "name": "other.apk",
                  "size": 1000000,
                  "browser_download_url": "http://insecure.example.com/other.apk"
                },
                {
                  "name": "GymStatistics.1.6.9.apk",
                  "size": 34614381,
                  "browser_download_url": "https://github.com/above-sky/GymStatistics/releases/download/1.6.9/GymStatistics.1.6.9.apk"
                }
              ]
            }
        """.trimIndent()

        val release = parseLatestReleaseResponse(body)
        assertEquals("1.6.9", release.versionName)
        assertEquals("v1.6.9", release.tagName)
        assertEquals("GymStatistics 1.6.9", release.title)
        assertTrue(release.notes.contains("新增检查更新功能"))
        assertEquals("https://github.com/above-sky/GymStatistics/releases/tag/1.6.9", release.htmlUrl)
        assertEquals("GymStatistics.1.6.9.apk", release.apkName)
        assertEquals(
            "https://github.com/above-sky/GymStatistics/releases/download/1.6.9/GymStatistics.1.6.9.apk",
            release.apkDownloadUrl,
        )
        assertEquals(34614381L, release.apkSizeBytes)

        val updateAvailable = evaluateUpdateCheck("1.6.8", release)
        assertTrue(updateAvailable is UpdateCheckResult.UpdateAvailable)

        val upToDate = evaluateUpdateCheck("1.6.9", release)
        assertTrue(upToDate is UpdateCheckResult.UpToDate)
    }

    @Test
    fun rejectsNonHttpsUrlsAndMalformedReleaseJson() {
        assertNull(sanitizeHttpsUrl("http://github.com/a.apk"))
        assertNull(sanitizeHttpsUrl("javascript:alert(1)"))
        assertNull(sanitizeHttpsUrl(""))
        assertEquals("https://github.com/a.apk", sanitizeHttpsUrl(" https://github.com/a.apk "))

        val insecureFallback = parseLatestReleaseResponse(
            """{"tag_name":"1.6.9","html_url":"http://example.com","assets":[{"name":"GymStatistics.apk","browser_download_url":"http://example.com/a.apk"}]}""",
        )
        assertEquals(GITHUB_RELEASES_PAGE_URL, insecureFallback.htmlUrl)
        assertNull(insecureFallback.apkDownloadUrl)

        assertThrows(IOException::class.java) {
            parseLatestReleaseResponse("""{"name":"missing tag"}""")
        }
        assertThrows(IOException::class.java) {
            parseLatestReleaseResponse("not json")
        }
    }

    @Test
    fun formatsApkSizesAndActionableErrors() {
        assertEquals("33.0 MB", formatApkSize(34614381L))
        assertEquals("512 KB", formatApkSize(512L * 1024L))
        assertNull(formatApkSize(0L))
        assertNull(formatApkSize(null))

        assertTrue(formatUpdateCheckError(403).contains("受限"))
        assertTrue(formatUpdateCheckError(404).contains("404"))
        assertTrue(formatUpdateCheckError(502).contains("异常"))
        assertTrue(formatUpdateNetworkError(SocketTimeoutException()).contains("超时"))
        assertTrue(formatUpdateNetworkError(UnknownHostException()).contains("无法连接"))
        assertTrue(formatUpdateNetworkError(SSLHandshakeException("ssl")).contains("HTTPS"))
    }
}
