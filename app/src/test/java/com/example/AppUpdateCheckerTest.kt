package com.example

import android.content.pm.PackageInstaller
import com.example.update.ApkPackageInstaller
import com.example.update.AppUpdateChecker
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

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
    fun `isRemoteNewer compares build numbers and semver accurately and blocks downgrades`() {
        assertTrue(AppUpdateChecker.isRemoteNewer(1, "1.0", "v1.0-build-2"))
        assertTrue(AppUpdateChecker.isRemoteNewer(5, "1.0-build-5", "v1.0-build-6"))
        assertFalse(AppUpdateChecker.isRemoteNewer(5, "1.0-build-5", "v1.0-build-5"))
        assertFalse(AppUpdateChecker.isRemoteNewer(6, "1.0-build-6", "v1.0-build-4"))
        assertFalse(AppUpdateChecker.isRemoteNewer(6, "1.0-build-6", "v1.1-build-4"))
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
        val tempPart = File(updatesDir, "jarvis-update-v1.0.apk.tmp").apply { writeText("partial") }
        val tempApk = File(updatesDir, "jarvis-update-v1.0.apk").apply { writeText("PKdummy") }

        val intent = AppUpdateChecker.buildInstallIntent(context, tempApk)
        assertEquals(android.content.Intent.ACTION_VIEW, intent.action)
        assertEquals("application/vnd.android.package-archive", intent.type)
        assertTrue(intent.data.toString().contains("com.aistudio.jarvismobile.jrv4xk.fileprovider"))

        val deletedCount = AppUpdateChecker.cleanupPendingApks(context)
        assertEquals(2, deletedCount)
        assertFalse(tempPart.exists())
        assertFalse(tempApk.exists())
    }

    @Test
    fun `validateApkZipStructure distinguishes real apk archives from plain zips and corrupt files`() {
        val tempDir = kotlin.io.path.createTempDirectory("apk-struct-test").toFile()
        try {
            val htmlFile = File(tempDir, "not-an-apk.apk").apply { writeText("<html>404</html>") }
            val htmlCheck = AppUpdateChecker.validateApkZipStructure(htmlFile)
            assertFalse(htmlCheck.isValidZip)
            assertFalse(htmlCheck.hasAndroidManifest)

            val plainZip = File(tempDir, "plain.zip")
            ZipOutputStream(FileOutputStream(plainZip)).use { zos ->
                zos.putNextEntry(ZipEntry("README.md"))
                zos.write("hello".toByteArray())
                zos.closeEntry()
            }
            val plainCheck = AppUpdateChecker.validateApkZipStructure(plainZip)
            assertTrue(plainCheck.isValidZip)
            assertFalse(plainCheck.hasAndroidManifest)

            val apkZip = File(tempDir, "valid.apk")
            ZipOutputStream(FileOutputStream(apkZip)).use { zos ->
                zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
                zos.write(byteArrayOf(0x03, 0x00, 0x08, 0x00))
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("classes.dex"))
                zos.write(byteArrayOf(0x64, 0x65, 0x78))
                zos.closeEntry()
            }
            val apkCheck = AppUpdateChecker.validateApkZipStructure(apkZip)
            assertTrue(apkCheck.isValidZip)
            assertTrue(apkCheck.hasAndroidManifest)
            assertTrue(apkCheck.hasPayload)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `evaluateDownloadedApkIdentity blocks signing mismatch downgrades and wrong package ids`() {
        val matchingCert = "e26941a27368e70a85eefee6e7daa182f41d808a9338b9d439712676bee98323"
        val otherCert = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"

        val valid = AppUpdateChecker.evaluateDownloadedApkIdentity(
            apkFileName = "jarvis-mobile-debug.apk",
            apkFileSizeBytes = 25_000_000L,
            expectedSizeBytes = 25_000_000L,
            downloadStatusLabel = "HTTP 200 · Complete",
            installedPackageName = "com.aistudio.jarvismobile.jrv4xk",
            installedVersionCode = 5L,
            installedVersionName = "1.0-build-5",
            installedCertSha256s = setOf(matchingCert),
            downloadedPackageName = "com.aistudio.jarvismobile.jrv4xk",
            downloadedVersionCode = 6L,
            downloadedVersionName = "1.0-build-6",
            downloadedMinSdk = 24,
            deviceSdkInt = 35,
            downloadedCertSha256s = setOf(matchingCert)
        )
        assertTrue(valid.isValid)
        assertNull(valid.blockingReason)
        assertEquals(true, valid.report.signingMatch)

        val certMismatch = AppUpdateChecker.evaluateDownloadedApkIdentity(
            apkFileName = "jarvis-mobile-debug.apk",
            apkFileSizeBytes = 25_000_000L,
            expectedSizeBytes = 25_000_000L,
            downloadStatusLabel = "HTTP 200 · Complete",
            installedPackageName = "com.aistudio.jarvismobile.jrv4xk",
            installedVersionCode = 5L,
            installedVersionName = "1.0-build-5",
            installedCertSha256s = setOf(matchingCert),
            downloadedPackageName = "com.aistudio.jarvismobile.jrv4xk",
            downloadedVersionCode = 6L,
            downloadedVersionName = "1.0-build-6",
            downloadedMinSdk = 24,
            deviceSdkInt = 35,
            downloadedCertSha256s = setOf(otherCert)
        )
        assertFalse(certMismatch.isValid)
        assertEquals(false, certMismatch.report.signingMatch)
        assertTrue(certMismatch.blockingReason!!.contains("Signing certificate mismatch"))

        val downgrade = AppUpdateChecker.evaluateDownloadedApkIdentity(
            apkFileName = "jarvis-mobile-debug.apk",
            apkFileSizeBytes = 25_000_000L,
            expectedSizeBytes = 25_000_000L,
            downloadStatusLabel = "HTTP 200 · Complete",
            installedPackageName = "com.aistudio.jarvismobile.jrv4xk",
            installedVersionCode = 6L,
            installedVersionName = "1.0-build-6",
            installedCertSha256s = setOf(matchingCert),
            downloadedPackageName = "com.aistudio.jarvismobile.jrv4xk",
            downloadedVersionCode = 4L,
            downloadedVersionName = "1.0-build-4",
            downloadedMinSdk = 24,
            deviceSdkInt = 35,
            downloadedCertSha256s = setOf(matchingCert)
        )
        assertFalse(downgrade.isValid)
        assertTrue(downgrade.blockingReason!!.contains("Version downgrade blocked"))

        val wrongPkg = AppUpdateChecker.evaluateDownloadedApkIdentity(
            apkFileName = "other.apk",
            apkFileSizeBytes = 25_000_000L,
            expectedSizeBytes = 25_000_000L,
            downloadStatusLabel = "HTTP 200 · Complete",
            installedPackageName = "com.aistudio.jarvismobile.jrv4xk",
            installedVersionCode = 5L,
            installedVersionName = "1.0-build-5",
            installedCertSha256s = setOf(matchingCert),
            downloadedPackageName = "com.other.app",
            downloadedVersionCode = 6L,
            downloadedVersionName = "1.0-build-6",
            downloadedMinSdk = 24,
            deviceSdkInt = 35,
            downloadedCertSha256s = setOf(matchingCert)
        )
        assertFalse(wrongPkg.isValid)
        assertTrue(wrongPkg.blockingReason!!.contains("Package ID mismatch"))
    }

    @Test
    fun `reinstalling the same versionCode is allowed but a downgrade is not`() {
        val matchingCert = "e26941a27368e70a85eefee6e7daa182f41d808a9338b9d439712676bee98323"

        fun identity(installed: Long, downloaded: Long) = AppUpdateChecker.evaluateDownloadedApkIdentity(
            apkFileName = "jarvis-mobile-debug.apk",
            apkFileSizeBytes = 25_000_000L,
            expectedSizeBytes = 25_000_000L,
            downloadStatusLabel = "HTTP 200 · Complete",
            installedPackageName = "com.aistudio.jarvismobile.jrv4xk",
            installedVersionCode = installed,
            installedVersionName = "1.0-build-$installed",
            installedCertSha256s = setOf(matchingCert),
            downloadedPackageName = "com.aistudio.jarvismobile.jrv4xk",
            downloadedVersionCode = downloaded,
            downloadedVersionName = "1.0-build-$downloaded",
            downloadedMinSdk = 24,
            deviceSdkInt = 35,
            downloadedCertSha256s = setOf(matchingCert)
        )

        assertTrue(identity(7L, 7L).isValid)
        assertFalse(identity(8L, 7L).isValid)
        assertTrue(identity(8L, 7L).blockingReason!!.contains("Version downgrade blocked"))
    }

    @Test
    fun `unavailable certificates are reported as unknown instead of matching`() {
        val unknownCerts = AppUpdateChecker.evaluateDownloadedApkIdentity(
            apkFileName = "jarvis-mobile-debug.apk",
            apkFileSizeBytes = 25_000_000L,
            expectedSizeBytes = null,
            downloadStatusLabel = "HTTP 200 · Complete",
            installedPackageName = "com.aistudio.jarvismobile.jrv4xk",
            installedVersionCode = 5L,
            installedVersionName = "1.0-build-5",
            installedCertSha256s = emptySet(),
            downloadedPackageName = "com.aistudio.jarvismobile.jrv4xk",
            downloadedVersionCode = 6L,
            downloadedVersionName = "1.0-build-6",
            downloadedMinSdk = 24,
            deviceSdkInt = 35,
            downloadedCertSha256s = emptySet()
        )
        assertTrue(unknownCerts.isValid)
        assertNull(unknownCerts.report.signingMatch)
        assertTrue(unknownCerts.report.validationSummary.contains("deferred"))
    }

    @Test
    fun `signing mismatch advice explains that the identity cannot change in place`() {
        val mismatch = AppUpdateChecker.evaluateDownloadedApkIdentity(
            apkFileName = "jarvis-mobile-debug.apk",
            apkFileSizeBytes = 25_000_000L,
            expectedSizeBytes = null,
            downloadStatusLabel = "HTTP 200 · Complete",
            installedPackageName = "com.aistudio.jarvismobile.jrv4xk",
            installedVersionCode = 5L,
            installedVersionName = "1.0-build-5",
            installedCertSha256s = setOf("aaaa"),
            downloadedPackageName = "com.aistudio.jarvismobile.jrv4xk",
            downloadedVersionCode = 6L,
            downloadedVersionName = "1.0-build-6",
            downloadedMinSdk = 24,
            deviceSdkInt = 35,
            downloadedCertSha256s = setOf("bbbb")
        )
        assertFalse(mismatch.isValid)
        assertTrue(mismatch.report.remediationHint.orEmpty().contains("DEBUG_KEYSTORE_BASE64"))
        assertTrue(mismatch.report.remediationHint.orEmpty().contains("never performs automatically"))
    }

    @Test
    fun `packageInstaller status mapper produces specific diagnostics`() {
        val sigDiag = ApkPackageInstaller.mapStatusToDiagnostic(
            PackageInstaller.STATUS_FAILURE_CONFLICT,
            "INSTALL_FAILED_UPDATE_INCOMPATIBLE: Existing package com.aistudio.jarvismobile.jrv4xk signatures do not match newer version"
        )
        assertEquals("STATUS_FAILURE_CONFLICT", sigDiag.statusLabel)
        assertTrue(sigDiag.friendlyMessage.contains("signing certificate conflict"))

        val storageDiag = ApkPackageInstaller.mapStatusToDiagnostic(
            PackageInstaller.STATUS_FAILURE_STORAGE,
            "INSTALL_FAILED_INSUFFICIENT_STORAGE"
        )
        assertEquals("STATUS_FAILURE_STORAGE", storageDiag.statusLabel)
        assertTrue(storageDiag.friendlyMessage.contains("Insufficient device storage"))

        val parseDiag = ApkPackageInstaller.mapStatusToDiagnostic(
            PackageInstaller.STATUS_FAILURE_INVALID,
            "INSTALL_PARSE_FAILED_NO_CERTIFICATES"
        )
        assertEquals("STATUS_FAILURE_INVALID", parseDiag.statusLabel)
        assertNotNull(parseDiag.remediationHint)
    }
}
