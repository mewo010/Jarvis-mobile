package com.example.update

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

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

    data class Error(
        val message: String,
        val checkedRepo: String,
        val fallbackReleasesUrl: String? = null
    ) : AppUpdateState()
}

class AppUpdateChecker(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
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
                    if (name.endsWith(".apk", ignoreCase = true)) {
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

            val localSemver = parseSemverParts(currentVersionName)
            val remoteSemver = parseSemverParts(remoteTag)

            if (localSemver.isNotEmpty() && remoteSemver.isNotEmpty()) {
                for (i in 0..2) {
                    if (remoteSemver[i] > localSemver[i]) return true
                    if (remoteSemver[i] < localSemver[i]) return false
                }
            }

            val remoteBuild = extractBuildNumber(remoteTag, remoteTitle)
            val localBuild = extractBuildNumber(currentVersionName)?.let {
                maxOf(it, currentVersionCode)
            } ?: currentVersionCode

            if (remoteBuild != null) {
                return remoteBuild > localBuild
            }

            val normalizedLocal = currentVersionName.trim().removePrefix("v").removePrefix("V")
            val normalizedRemote = remoteTag.trim().removePrefix("v").removePrefix("V")
            return remoteSemver.isEmpty() && normalizedRemote != normalizedLocal
        }
    }
}
