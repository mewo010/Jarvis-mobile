package com.example.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val buildNumber: Int?,
    val title: String,
    val releaseNotes: String,
    val publishedAt: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long?
)

data class ApkDiagnosticReport(
    val downloadStatus: String = "Not started",
    val apkFileName: String? = null,
    val apkFileSizeBytes: Long? = null,
    val expectedSizeBytes: Long? = null,
    val isZipStructureValid: Boolean? = null,
    val hasAndroidManifest: Boolean? = null,
    val downloadedPackageName: String? = null,
    val installedPackageName: String = BuildConfig.APPLICATION_ID,
    val downloadedVersionCode: Long? = null,
    val downloadedVersionName: String? = null,
    val installedVersionCode: Long? = null,
    val installedVersionName: String? = null,
    val downloadedMinSdk: Int? = null,
    val deviceSdkInt: Int = Build.VERSION.SDK_INT,
    val signingMatch: Boolean? = null,
    val installedCertSha256Prefix: String? = null,
    val downloadedCertSha256Prefix: String? = null,
    val installerLaunchMethod: String? = null,
    val installerStatusCode: Int? = null,
    val installerStatusLabel: String? = null,
    val installerRawMessage: String? = null,
    val validationSummary: String = "",
    val remediationHint: String? = null
)

data class ApkValidationResult(
    val isValid: Boolean,
    val blockingReason: String?,
    val report: ApkDiagnosticReport
)

sealed class AppUpdateState {
    data object Idle : AppUpdateState()
    data object Checking : AppUpdateState()
    data class UpToDate(
        val currentVersion: String,
        val currentBuild: Int,
        val checkedRepo: String,
        val latestTag: String? = null
    ) : AppUpdateState()

    data class UpdateAvailable(
        val currentVersion: String,
        val currentBuild: Int,
        val checkedRepo: String,
        val release: AppReleaseInfo
    ) : AppUpdateState()

    data class Downloading(
        val checkedRepo: String,
        val release: AppReleaseInfo,
        val bytesDownloaded: Long,
        val totalBytes: Long
    ) : AppUpdateState() {
        val progress: Float?
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
    }

    data class ReadyToInstall(
        val checkedRepo: String,
        val release: AppReleaseInfo,
        val apkFilePath: String,
        val diagnostics: ApkDiagnosticReport = ApkDiagnosticReport()
    ) : AppUpdateState()

    data class Installing(
        val checkedRepo: String,
        val release: AppReleaseInfo,
        val apkFilePath: String,
        val diagnostics: ApkDiagnosticReport
    ) : AppUpdateState()

    data class Error(
        val message: String,
        val checkedRepo: String,
        val fallbackReleasesUrl: String? = null,
        val diagnostics: ApkDiagnosticReport? = null
    ) : AppUpdateState()
}

class AppUpdateChecker(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) {
    suspend fun checkForUpdate(
        repoInput: String,
        currentVersionName: String = BuildConfig.VERSION_NAME,
        currentVersionCode: Int = BuildConfig.VERSION_CODE
    ): AppUpdateState = withContext(Dispatchers.IO) {
        val slug = normalizeRepoSlug(repoInput)
            ?: return@withContext AppUpdateState.Error(
                message = "Enter your GitHub repository (e.g. username/jarvis-mobile) in Core → System → App Updates to check for releases.",
                checkedRepo = repoInput.trim()
            )

        val releasesPageUrl = "https://github.com/$slug/releases"
        try {
            val latestResult = fetchUrl("https://api.github.com/repos/$slug/releases/latest")
            val releaseJson: JSONObject? = when (latestResult.code) {
                200 -> JSONObject(latestResult.body)
                404 -> {
                    val listResult = fetchUrl("https://api.github.com/repos/$slug/releases?per_page=5")
                    when (listResult.code) {
                        200 -> {
                            val arr = JSONArray(listResult.body)
                            findFirstNonDraftRelease(arr)
                        }
                        404 -> {
                            return@withContext AppUpdateState.Error(
                                message = "Repository '$slug' has no public releases or is private. If private, open Releases in Chrome to sign in and download.",
                                checkedRepo = slug,
                                fallbackReleasesUrl = releasesPageUrl
                            )
                        }
                        403, 429 -> {
                            return@withContext AppUpdateState.Error(
                                message = "GitHub API rate limit reached. Open Releases in Chrome or try again shortly.",
                                checkedRepo = slug,
                                fallbackReleasesUrl = releasesPageUrl
                            )
                        }
                        else -> {
                            return@withContext AppUpdateState.Error(
                                message = "Update check returned HTTP ${listResult.code}.",
                                checkedRepo = slug,
                                fallbackReleasesUrl = releasesPageUrl
                            )
                        }
                    }
                }
                403, 429 -> {
                    return@withContext AppUpdateState.Error(
                        message = "GitHub API rate limit reached. Open Releases in Chrome or try again shortly.",
                        checkedRepo = slug,
                        fallbackReleasesUrl = releasesPageUrl
                    )
                }
                else -> {
                    return@withContext AppUpdateState.Error(
                        message = "Update check failed with HTTP ${latestResult.code}.",
                        checkedRepo = slug,
                        fallbackReleasesUrl = releasesPageUrl
                    )
                }
            }

            if (releaseJson == null) {
                return@withContext AppUpdateState.UpToDate(
                    currentVersion = currentVersionName,
                    currentBuild = currentVersionCode,
                    checkedRepo = slug,
                    latestTag = null
                )
            }

            val release = parseReleaseJson(releaseJson)
            if (isRemoteNewer(
                    currentVersionCode = currentVersionCode,
                    currentVersionName = currentVersionName,
                    remoteTag = release.tagName,
                    remoteTitle = release.title
                )
            ) {
                AppUpdateState.UpdateAvailable(
                    currentVersion = currentVersionName,
                    currentBuild = currentVersionCode,
                    checkedRepo = slug,
                    release = release
                )
            } else {
                AppUpdateState.UpToDate(
                    currentVersion = currentVersionName,
                    currentBuild = currentVersionCode,
                    checkedRepo = slug,
                    latestTag = release.tagName
                )
            }
        } catch (e: Exception) {
            AppUpdateState.Error(
                message = "Could not check for updates: ${e.localizedMessage ?: "network error"}",
                checkedRepo = slug,
                fallbackReleasesUrl = releasesPageUrl
            )
        }
    }

    data class DownloadedApkOutcome(
        val apkFile: File,
        val validation: ApkValidationResult
    )

    class ApkDownloadException(
        message: String,
        val diagnostics: ApkDiagnosticReport
    ) : IllegalStateException(message)

    suspend fun downloadAndValidateUpdateApk(
        context: Context,
        release: AppReleaseInfo,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit
    ): Result<DownloadedApkOutcome> = withContext(Dispatchers.IO) {
        val downloadUrl = release.apkDownloadUrl
            ?: return@withContext Result.failure(
                ApkDownloadException(
                    message = "No APK asset found in release ${release.tagName}.",
                    diagnostics = ApkDiagnosticReport(
                        downloadStatus = "Failed: No .apk asset attached to ${release.tagName}",
                        apkFileName = release.apkFileName,
                        validationSummary = "GitHub release ${release.tagName} has no downloadable .apk file."
                    )
                )
            )

        cleanupPendingApks(context)
        val updatesDir = getUpdatesDir(context).apply { mkdirs() }
        val safeTag = release.tagName.replace(Regex("""[^A-Za-z0-9._-]"""), "_").ifBlank { "latest" }
        val tempFile = File(updatesDir, "jarvis-update-$safeTag.apk.tmp")
        val finalFile = File(updatesDir, "jarvis-update-$safeTag.apk")

        var keepFinalFile = false
        var downloaded = 0L
        var expectedBytes = release.apkSizeBytes ?: -1L
        var httpCode = -1

        try {
            val request = Request.Builder()
                .url(downloadUrl)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "JarvisMobile-Android/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(request).execute().use { response ->
                httpCode = response.code
                if (!response.isSuccessful) {
                    val msg = "APK download failed (HTTP ${response.code})."
                    return@withContext Result.failure(
                        ApkDownloadException(
                            message = msg,
                            diagnostics = ApkDiagnosticReport(
                                downloadStatus = "Failed: HTTP ${response.code}",
                                apkFileName = release.apkFileName,
                                expectedSizeBytes = release.apkSizeBytes,
                                validationSummary = msg,
                                remediationHint = "Verify the GitHub Release asset is public and reachable, then retry."
                            )
                        )
                    )
                }

                val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.US)
                if (contentType.contains("text/html") || contentType.contains("application/xhtml")) {
                    val msg = "Download returned an HTML webpage instead of an APK ($contentType)."
                    return@withContext Result.failure(
                        ApkDownloadException(
                            message = msg,
                            diagnostics = ApkDiagnosticReport(
                                downloadStatus = "Failed: HTTP $httpCode returned HTML ($contentType)",
                                apkFileName = release.apkFileName,
                                expectedSizeBytes = release.apkSizeBytes,
                                validationSummary = msg,
                                remediationHint = "If the repository is private or behind a portal, download directly in Chrome."
                            )
                        )
                    )
                }

                val body = response.body
                    ?: return@withContext Result.failure(
                        ApkDownloadException(
                            message = "Empty APK download response.",
                            diagnostics = ApkDiagnosticReport(
                                downloadStatus = "Failed: Empty HTTP $httpCode body",
                                apkFileName = release.apkFileName,
                                validationSummary = "Server returned an empty response body."
                            )
                        )
                    )

                val headerLength = body.contentLength().takeIf { it > 0L }
                expectedBytes = headerLength ?: (release.apkSizeBytes ?: -1L)

                var lastReported = 0L
                val buffer = ByteArray(16 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (true) {
                            ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (downloaded == 0L && read >= 2) {
                                if (buffer[0] != 0x50.toByte() || buffer[1] != 0x4B.toByte()) {
                                    val preview = String(buffer, 0, minOf(read, 48), Charsets.UTF_8).trim()
                                    val isHtml = preview.startsWith("<!DOCTYPE", ignoreCase = true) ||
                                        preview.startsWith("<html", ignoreCase = true) ||
                                        preview.startsWith("{")
                                    val msg = if (isHtml) {
                                        "Downloaded file is HTML/JSON, not a valid Android APK."
                                    } else {
                                        "Downloaded file is not a valid APK package (missing PK archive header)."
                                    }
                                    return@withContext Result.failure(
                                        ApkDownloadException(
                                            message = msg,
                                            diagnostics = ApkDiagnosticReport(
                                                downloadStatus = "Failed: Invalid file header (HTTP $httpCode)",
                                                apkFileName = release.apkFileName,
                                                expectedSizeBytes = expectedBytes.takeIf { it > 0L },
                                                isZipStructureValid = false,
                                                validationSummary = msg
                                            )
                                        )
                                    )
                                }
                            }
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (downloaded - lastReported >= 64 * 1024 || (expectedBytes > 0L && downloaded >= expectedBytes)) {
                                lastReported = downloaded
                                onProgress(downloaded, expectedBytes)
                            }
                        }
                        output.flush()
                    }
                }

                if (downloaded <= 0L || !tempFile.exists()) {
                    val msg = "Downloaded APK file is empty (0 bytes)."
                    return@withContext Result.failure(
                        ApkDownloadException(
                            message = msg,
                            diagnostics = ApkDiagnosticReport(
                                downloadStatus = "Failed: 0 bytes downloaded",
                                apkFileName = release.apkFileName,
                                apkFileSizeBytes = 0L,
                                expectedSizeBytes = expectedBytes.takeIf { it > 0L },
                                validationSummary = msg
                            )
                        )
                    )
                }

                if (expectedBytes > 0L && downloaded != expectedBytes) {
                    val msg = "Incomplete APK download: received $downloaded of $expectedBytes bytes."
                    return@withContext Result.failure(
                        ApkDownloadException(
                            message = msg,
                            diagnostics = ApkDiagnosticReport(
                                downloadStatus = "Failed: Incomplete ($downloaded / $expectedBytes bytes)",
                                apkFileName = release.apkFileName,
                                apkFileSizeBytes = downloaded,
                                expectedSizeBytes = expectedBytes,
                                validationSummary = msg,
                                remediationHint = "Check your connection and tap Check for Updates / Download again."
                            )
                        )
                    )
                }

                onProgress(downloaded, expectedBytes)
            }

            if (finalFile.exists()) {
                finalFile.delete()
            }
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }

            val validation = inspectAndValidateApk(
                context = context,
                apkFile = finalFile,
                expectedSizeBytes = expectedBytes.takeIf { it > 0L },
                downloadStatusLabel = "HTTP $httpCode · Complete (${formatMb(finalFile.length())})"
            )

            if (!validation.isValid) {
                val reason = validation.blockingReason ?: "Downloaded APK failed pre-install verification."
                return@withContext Result.failure(
                    ApkDownloadException(
                        message = reason,
                        diagnostics = validation.report
                    )
                )
            }

            keepFinalFile = true
            Result.success(DownloadedApkOutcome(apkFile = finalFile, validation = validation))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "APK download failed."
            Result.failure(
                ApkDownloadException(
                    message = msg,
                    diagnostics = ApkDiagnosticReport(
                        downloadStatus = "Failed: $msg",
                        apkFileName = release.apkFileName,
                        apkFileSizeBytes = downloaded.takeIf { it > 0L },
                        expectedSizeBytes = expectedBytes.takeIf { it > 0L },
                        validationSummary = msg
                    )
                )
            )
        } finally {
            tempFile.delete()
            if (!keepFinalFile) {
                finalFile.delete()
            }
        }
    }

    suspend fun downloadUpdateApk(
        context: Context,
        release: AppReleaseInfo,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit
    ): Result<File> = downloadAndValidateUpdateApk(context, release, onProgress).map { it.apkFile }

    private data class HttpResponseSnapshot(val code: Int, val body: String)

    private fun fetchUrl(url: String): HttpResponseSnapshot {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "JarvisMobile-Android/${BuildConfig.VERSION_NAME}")
            .build()
        client.newCall(request).execute().use { response ->
            return HttpResponseSnapshot(
                code = response.code,
                body = response.body?.string().orEmpty()
            )
        }
    }

    private fun findFirstNonDraftRelease(array: JSONArray): JSONObject? {
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (!obj.optBoolean("draft", false)) {
                return obj
            }
        }
        return null
    }

    companion object {
        private val repoSlugRegex = Regex("""^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$""")
        private val buildTagRegex = Regex("""(?:-build-|build\s*#)(\d+)""", RegexOption.IGNORE_CASE)
        private val semverRegex = Regex("""v?(\d+)(?:\.(\d+))?(?:\.(\d+))?""", RegexOption.IGNORE_CASE)

        fun getUpdatesDir(context: Context): File = File(context.cacheDir, "updates")

        fun cleanupPendingApks(context: Context): Int {
            val dir = getUpdatesDir(context)
            if (!dir.exists() || !dir.isDirectory) return 0
            var deletedCount = 0
            dir.listFiles()?.forEach { file ->
                if (file.delete()) {
                    deletedCount++
                }
            }
            return deletedCount
        }

        fun cleanupApkFileIfPresent(file: File?): Boolean {
            if (file == null || !file.exists()) return false
            return file.delete()
        }

        fun buildInstallIntent(context: Context, apkFile: File): Intent {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                apkFile
            )
            return Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        fun inspectAndValidateApk(
            context: Context,
            apkFile: File,
            expectedSizeBytes: Long? = null,
            downloadStatusLabel: String = "Downloaded (${formatMb(apkFile.length())})"
        ): ApkValidationResult {
            if (!apkFile.exists() || apkFile.length() <= 0L) {
                val report = ApkDiagnosticReport(
                    downloadStatus = "Missing or empty APK file",
                    apkFileName = apkFile.name,
                    apkFileSizeBytes = apkFile.takeIf { it.exists() }?.length(),
                    expectedSizeBytes = expectedSizeBytes,
                    validationSummary = "Temporary APK file is missing or 0 bytes."
                )
                return ApkValidationResult(isValid = false, blockingReason = report.validationSummary, report = report)
            }

            val fileSize = apkFile.length()
            val archiveCheck = validateApkZipStructure(apkFile)
            if (!archiveCheck.isValidZip || !archiveCheck.hasAndroidManifest) {
                val msg = when {
                    !archiveCheck.isValidZip -> "Downloaded file is corrupted or truncated (invalid ZIP central directory)."
                    !archiveCheck.hasAndroidManifest -> "Downloaded file is a ZIP archive, not an Android APK (missing AndroidManifest.xml)."
                    else -> "Invalid APK archive structure."
                }
                val report = ApkDiagnosticReport(
                    downloadStatus = downloadStatusLabel,
                    apkFileName = apkFile.name,
                    apkFileSizeBytes = fileSize,
                    expectedSizeBytes = expectedSizeBytes,
                    isZipStructureValid = archiveCheck.isValidZip,
                    hasAndroidManifest = archiveCheck.hasAndroidManifest,
                    validationSummary = msg,
                    remediationHint = "Verify the GitHub Release attached a valid universal APK (not a source ZIP) and retry."
                )
                return ApkValidationResult(isValid = false, blockingReason = msg, report = report)
            }

            val pm = context.packageManager
            val installedInfo = readInstalledPackageInfo(pm, BuildConfig.APPLICATION_ID)
            val installedVersionCode = installedInfo?.let { PackageInfoCompat.getLongVersionCode(it) }
                ?: BuildConfig.VERSION_CODE.toLong()
            val installedVersionName = installedInfo?.versionName ?: BuildConfig.VERSION_NAME
            val installedCerts = installedInfo?.let { extractCertSha256Digests(it) }.orEmpty()

            val archiveInfo = readPackageArchiveInfo(pm, apkFile.absolutePath)
            if (archiveInfo == null) {
                val msg = "Android PackageManager could not parse the downloaded APK manifest or signatures."
                val report = ApkDiagnosticReport(
                    downloadStatus = downloadStatusLabel,
                    apkFileName = apkFile.name,
                    apkFileSizeBytes = fileSize,
                    expectedSizeBytes = expectedSizeBytes,
                    isZipStructureValid = true,
                    hasAndroidManifest = true,
                    installedPackageName = BuildConfig.APPLICATION_ID,
                    installedVersionCode = installedVersionCode,
                    installedVersionName = installedVersionName,
                    installedCertSha256Prefix = installedCerts.firstOrNull()?.take(16),
                    validationSummary = msg,
                    remediationHint = "Re-build the APK in GitHub Actions and ensure the download completes without corruption."
                )
                return ApkValidationResult(isValid = false, blockingReason = msg, report = report)
            }

            val downloadedPkg = archiveInfo.packageName
            val downloadedVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
            val downloadedVersionName = archiveInfo.versionName ?: "unknown"
            val downloadedMinSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                archiveInfo.applicationInfo?.minSdkVersion?.takeIf { it > 0 }
            } else {
                null
            }
            val downloadedCerts = extractCertSha256Digests(archiveInfo)

            return evaluateDownloadedApkIdentity(
                apkFileName = apkFile.name,
                apkFileSizeBytes = fileSize,
                expectedSizeBytes = expectedSizeBytes,
                downloadStatusLabel = downloadStatusLabel,
                installedPackageName = BuildConfig.APPLICATION_ID,
                installedVersionCode = installedVersionCode,
                installedVersionName = installedVersionName,
                installedCertSha256s = installedCerts,
                downloadedPackageName = downloadedPkg,
                downloadedVersionCode = downloadedVersionCode,
                downloadedVersionName = downloadedVersionName,
                downloadedMinSdk = downloadedMinSdk,
                deviceSdkInt = Build.VERSION.SDK_INT,
                downloadedCertSha256s = downloadedCerts
            )
        }

        fun evaluateDownloadedApkIdentity(
            apkFileName: String,
            apkFileSizeBytes: Long,
            expectedSizeBytes: Long?,
            downloadStatusLabel: String,
            installedPackageName: String,
            installedVersionCode: Long,
            installedVersionName: String,
            installedCertSha256s: Set<String>,
            downloadedPackageName: String?,
            downloadedVersionCode: Long,
            downloadedVersionName: String,
            downloadedMinSdk: Int?,
            deviceSdkInt: Int,
            downloadedCertSha256s: Set<String>
        ): ApkValidationResult {
            val signingMatch: Boolean? = if (installedCertSha256s.isNotEmpty() && downloadedCertSha256s.isNotEmpty()) {
                installedCertSha256s.intersect(downloadedCertSha256s).isNotEmpty()
            } else {
                null
            }
            val installedPrefix = installedCertSha256s.firstOrNull()?.take(16)
            val downloadedPrefix = downloadedCertSha256s.firstOrNull()?.take(16)

            var blockingReason: String? = null
            var remediationHint: String? = null

            when {
                downloadedPackageName.isNullOrBlank() -> {
                    blockingReason = "Downloaded APK manifest is missing a package name."
                    remediationHint = "Ensure GitHub Actions builds the Android application module with applicationId '$installedPackageName'."
                }
                downloadedPackageName != installedPackageName -> {
                    blockingReason = "Package ID mismatch: downloaded '$downloadedPackageName' cannot update installed '$installedPackageName'."
                    remediationHint = "Ensure app/build.gradle.kts keeps applicationId = \"$installedPackageName\"."
                }
                downloadedMinSdk != null && downloadedMinSdk > deviceSdkInt -> {
                    blockingReason = "Incompatible Android version: APK requires API $downloadedMinSdk, device is API $deviceSdkInt."
                    remediationHint = "Keep minSdk = 24 in app/build.gradle.kts."
                }
                downloadedVersionCode < installedVersionCode -> {
                    blockingReason = "Version downgrade blocked: downloaded build #$downloadedVersionCode is older than installed build #$installedVersionCode."
                    remediationHint = "Android refuses downgrades over an existing app. Trigger a new GitHub Actions build with a higher versionCode."
                }
                signingMatch == false -> {
                    blockingReason = "Signing certificate mismatch (installed: ${installedPrefix ?: "unknown"}… vs downloaded: ${downloadedPrefix ?: "unknown"}…)."
                    remediationHint = "Android cannot change an app's signing identity in place, so this APK can never install over the current app: the system installer only shows 'App not installed'. The fix is a release signed with the key that signed the installed app (DEBUG_KEYSTORE_BASE64 secret or debug.keystore.base64). Moving to a different key needs a one-time reinstall, which this app never performs automatically."
                }
            }

            val summary = blockingReason ?: buildString {
                append("Verified APK: $downloadedPackageName v$downloadedVersionName (#$downloadedVersionCode)")
                if (signingMatch == true) {
                    append(" · Signing cert matched (${downloadedPrefix}…)")
                } else {
                    append(" · Cert check deferred to Android PackageInstaller")
                }
            }

            val report = ApkDiagnosticReport(
                downloadStatus = downloadStatusLabel,
                apkFileName = apkFileName,
                apkFileSizeBytes = apkFileSizeBytes,
                expectedSizeBytes = expectedSizeBytes,
                isZipStructureValid = true,
                hasAndroidManifest = true,
                downloadedPackageName = downloadedPackageName,
                installedPackageName = installedPackageName,
                downloadedVersionCode = downloadedVersionCode,
                downloadedVersionName = downloadedVersionName,
                installedVersionCode = installedVersionCode,
                installedVersionName = installedVersionName,
                downloadedMinSdk = downloadedMinSdk,
                deviceSdkInt = deviceSdkInt,
                signingMatch = signingMatch,
                installedCertSha256Prefix = installedPrefix,
                downloadedCertSha256Prefix = downloadedPrefix,
                validationSummary = summary,
                remediationHint = remediationHint
            )

            return ApkValidationResult(
                isValid = blockingReason == null,
                blockingReason = blockingReason,
                report = report
            )
        }

        data class ApkArchiveCheck(
            val isValidZip: Boolean,
            val hasAndroidManifest: Boolean,
            val hasPayload: Boolean
        )

        fun validateApkZipStructure(file: File): ApkArchiveCheck {
            return try {
                ZipFile(file).use { zip ->
                    val hasManifest = zip.getEntry("AndroidManifest.xml") != null
                    var hasPayload = zip.getEntry("resources.arsc") != null || zip.getEntry("classes.dex") != null
                    if (!hasPayload) {
                        val entries = zip.entries()
                        while (entries.hasMoreElements()) {
                            val name = entries.nextElement().name
                            if (name.startsWith("classes") && name.endsWith(".dex")) {
                                hasPayload = true
                                break
                            }
                        }
                    }
                    ApkArchiveCheck(
                        isValidZip = true,
                        hasAndroidManifest = hasManifest,
                        hasPayload = hasPayload
                    )
                }
            } catch (_: Exception) {
                ApkArchiveCheck(isValidZip = false, hasAndroidManifest = false, hasPayload = false)
            }
        }

        @Suppress("DEPRECATION")
        private fun readInstalledPackageInfo(pm: PackageManager, packageName: String): PackageInfo? {
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val flags = PackageManager.GET_SIGNING_CERTIFICATES.toLong()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags))
                    } else {
                        pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                    }
                } else {
                    pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                }
            } catch (_: Exception) {
                null
            }
        }

        @Suppress("DEPRECATION")
        private fun readPackageArchiveInfo(pm: PackageManager, apkPath: String): PackageInfo? {
            return try {
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_META_DATA
                } else {
                    PackageManager.GET_SIGNATURES or PackageManager.GET_META_DATA
                }
                val parsed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(flags.toLong()))
                } else {
                    pm.getPackageArchiveInfo(apkPath, flags)
                }
                parsed?.applicationInfo?.apply {
                    sourceDir = apkPath
                    publicSourceDir = apkPath
                }
                parsed
            } catch (_: Exception) {
                null
            }
        }

        /**
         * SHA-256 digests of the certificate(s) that currently sign [info].
         *
         * Update compatibility on Android is decided by the signer that is actually on the APK
         * today, not by older certificates kept in the key-rotation history. Reading
         * [SigningInfo.getSigningCertificateHistory] here would report a match between an APK
         * signed with a rotated old key and an installed app that still carries that old key,
         * which then fails installation with INSTALL_FAILED_UPDATE_INCOMPATIBLE.
         */
        @Suppress("DEPRECATION")
        fun extractCertSha256Digests(info: PackageInfo): Set<String> {
            val signatures: Array<Signature>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val signingInfo = info.signingInfo
                if (signingInfo != null) {
                    runCatching { signingInfo.apkContentsSigners }.getOrNull()
                        ?: info.signatures
                } else {
                    info.signatures
                }
            } else {
                info.signatures
            }
            return signatures
                ?.mapNotNull { sig -> sha256Hex(sig.toByteArray()) }
                ?.toSet()
                .orEmpty()
        }

        fun sha256Hex(bytes: ByteArray): String? {
            return try {
                val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
                digest.joinToString("") { b -> "%02x".format(b) }
            } catch (_: Exception) {
                null
            }
        }

        fun formatMb(bytes: Long): String {
            return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        }

        fun normalizeRepoSlug(raw: String): String? {
            var cleaned = raw.trim()
            if (cleaned.isEmpty()) return null

            cleaned = cleaned
                .removePrefix("https://github.com/")
                .removePrefix("http://github.com/")
                .removePrefix("github.com/")
                .removePrefix("git@github.com:")
                .trimStart('/')

            val parts = cleaned.split('/').filter { it.isNotBlank() }
            if (parts.size < 2) return null

            val owner = parts[0]
            val repo = parts[1].removeSuffix(".git")
            val candidate = "$owner/$repo"
            return candidate.takeIf { repoSlugRegex.matches(it) }
        }

        fun parseReleaseJson(json: JSONObject): AppReleaseInfo {
            val tagName = json.optString("tag_name", "").trim()
            val title = json.optString("name", tagName).trim().ifBlank { tagName }
            val body = json.optString("body", "").trim()
            val publishedAt = json.optString("published_at", "").take(10)
            val htmlUrl = json.optString("html_url", "")

            var apkUrl: String? = null
            var apkName: String? = null
            var apkSize: Long? = null

            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true) && !name.endsWith(".idsig", ignoreCase = true)) {
                        apkUrl = asset.optString("browser_download_url", "").ifBlank { null }
                        apkName = name
                        apkSize = asset.optLong("size", 0L).takeIf { it > 0L }
                        break
                    }
                }
            }

            return AppReleaseInfo(
                tagName = tagName,
                versionName = tagName.removePrefix("v").removePrefix("V").ifBlank { title },
                buildNumber = extractBuildNumber(tagName, title),
                title = title,
                releaseNotes = body,
                publishedAt = publishedAt,
                htmlUrl = htmlUrl,
                apkDownloadUrl = apkUrl,
                apkFileName = apkName,
                apkSizeBytes = apkSize
            )
        }

        fun extractBuildNumber(tag: String, title: String = ""): Int? {
            buildTagRegex.find(tag)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
            buildTagRegex.find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
            return null
        }

        fun parseSemverParts(input: String): List<Int> {
            val match = semverRegex.find(input.trim()) ?: return emptyList()
            val major = match.groupValues[1].toIntOrNull() ?: return emptyList()
            val minor = match.groupValues[2].toIntOrNull() ?: 0
            val patch = match.groupValues[3].toIntOrNull() ?: 0
            return listOf(major, minor, patch)
        }

        fun isRemoteNewer(
            currentVersionCode: Int,
            currentVersionName: String,
            remoteTag: String,
            remoteTitle: String = ""
        ): Boolean {
            if (remoteTag.isBlank()) return false

            val remoteBuild = extractBuildNumber(remoteTag, remoteTitle)
            val localBuild = extractBuildNumber(currentVersionName)?.let {
                maxOf(it, currentVersionCode)
            } ?: currentVersionCode

            // Never advertise a versionCode downgrade as an update
            if (remoteBuild != null && remoteBuild < localBuild) {
                return false
            }

            val localSemver = parseSemverParts(currentVersionName)
            val remoteSemver = parseSemverParts(remoteTag)

            if (localSemver.isNotEmpty() && remoteSemver.isNotEmpty()) {
                for (i in 0..2) {
                    if (remoteSemver[i] > localSemver[i]) return true
                    if (remoteSemver[i] < localSemver[i]) return false
                }
            }

            if (remoteBuild != null) {
                return remoteBuild > localBuild
            }

            val normalizedLocal = currentVersionName.trim().removePrefix("v").removePrefix("V")
            val normalizedRemote = remoteTag.trim().removePrefix("v").removePrefix("V")
            return remoteSemver.isEmpty() && normalizedRemote != normalizedLocal
        }
    }
}
