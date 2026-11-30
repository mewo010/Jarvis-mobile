package com.example

import com.example.update.AppUpdateChecker
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdateCheckerTest {

    @Test
    fun `normalizeRepoSlug accepts owner-repo and full github urls`() {
        assertEquals("omri/jarvis-mobile", AppUpdateChecker.normalizeRepoSlug("omri/jarvis-mobile"))
        assertEquals("omri/jarvis-mobile", AppUpdateChecker.normalizeRepoSlug("https://github.com/omri/jarvis-mobile"))
        assertEquals("omri/jarvis-mobile", AppUpdateChecker.normalizeRepoSlug("https://github.com/omri/jarvis-mobile/releases/latest"))
        assertEquals("omri/jarvis-mobile", AppUpdateChecker.normalizeRepoSlug("git@github.com:omri/jarvis-mobile.git"))
        assertNull(AppUpdateChecker.normalizeRepoSlug("not-a-valid-repo"))
        assertNull(AppUpdateChecker.normalizeRepoSlug("   "))
    }

    @Test
    fun `isRemoteNewer compares build numbers and semver accurately`() {
        assertTrue(AppUpdateChecker.isRemoteNewer(1, "1.0", "v1.0-build-2"))
        assertTrue(AppUpdateChecker.isRemoteNewer(5, "1.0-build-5", "v1.0-build-6"))
        assertFalse(AppUpdateChecker.isRemoteNewer(5, "1.0-build-5", "v1.0-build-5"))
        assertFalse(AppUpdateChecker.isRemoteNewer(6, "1.0-build-6", "v1.0-build-4"))
        assertTrue(AppUpdateChecker.isRemoteNewer(99, "1.0-build-99", "v1.1.0"))
        assertFalse(AppUpdateChecker.isRemoteNewer(2, "2.0-build-2", "v1.9.9"))
    }

    @Test
    fun `parseReleaseJson extracts apk asset and release metadata`() {
        val json = JSONObject(
            """
            {
              "tag_name": "v1.0-build-12",
              "name": "Jarvis Mobile v1.0 (Build #12)",
              "body": "Upgraded streaming voice pipeline and self-update checker.",
              "published_at": "2026-11-30T12:00:00Z",
              "html_url": "https://github.com/omri/jarvis-mobile/releases/tag/v1.0-build-12",
              "assets": [
                {
                  "name": "checksums.txt",
                  "size": 128,
                  "browser_download_url": "https://github.com/omri/jarvis-mobile/releases/download/v1.0-build-12/checksums.txt"
                },
                {
                  "name": "jarvis-mobile-debug.apk",
                  "size": 18500000,
                  "browser_download_url": "https://github.com/omri/jarvis-mobile/releases/download/v1.0-build-12/jarvis-mobile-debug.apk"
                }
              ]
            }
            """.trimIndent()
        )

        val release = AppUpdateChecker.parseReleaseJson(json)
        assertEquals("v1.0-build-12", release.tagName)
        assertEquals(12, release.buildNumber)
        assertEquals("Jarvis Mobile v1.0 (Build #12)", release.title)
        assertEquals("2026-11-30", release.publishedAt)
        assertEquals("jarvis-mobile-debug.apk", release.apkFileName)
        assertEquals(18500000L, release.apkSizeBytes)
        assertEquals(
            "https://github.com/omri/jarvis-mobile/releases/download/v1.0-build-12/jarvis-mobile-debug.apk",
            release.apkDownloadUrl
        )
    }

    @Test
    fun `buildInstallIntent uses fileprovider uri and cleanupPendingApks removes temp files`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val updatesDir = AppUpdateChecker.getUpdatesDir(context).apply { mkdirs() }
        val tempPart = java.io.File(updatesDir, "jarvis-update-v1.0.apk.tmp").apply { writeText("partial") }
        val tempApk = java.io.File(updatesDir, "jarvis-update-v1.0.apk").apply { writeText("PKdummy") }

        val intent = AppUpdateChecker.buildInstallIntent(context, tempApk)
        assertEquals(android.content.Intent.ACTION_VIEW, intent.action)
        assertEquals("application/vnd.android.package-archive", intent.type)
        assertTrue(intent.data.toString().contains("com.aistudio.jarvismobile.jrv4xk.fileprovider"))

        val deletedCount = AppUpdateChecker.cleanupPendingApks(context)
        assertEquals(2, deletedCount)
        assertFalse(tempPart.exists())
        assertFalse(tempApk.exists())
    }
}
