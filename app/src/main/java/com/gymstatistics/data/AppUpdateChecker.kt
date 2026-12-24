package com.gymstatistics.data

import com.gymstatistics.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLException

internal const val GITHUB_LATEST_RELEASE_API = "https://api.github.com/repos/above-sky/GymStatistics/releases/latest"
internal const val GITHUB_RELEASES_PAGE_URL = "https://github.com/above-sky/GymStatistics/releases/latest"

private const val UPDATE_CONNECT_TIMEOUT_MS = 10_000
private const val UPDATE_READ_TIMEOUT_MS = 15_000

data class AppReleaseInfo(
    val versionName: String,
    val tagName: String,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val apkName: String? = null,
    val apkDownloadUrl: String? = null,
    val apkSizeBytes: Long? = null,
    val publishedAt: String? = null,
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(
        val currentVersion: String,
        val release: AppReleaseInfo,
    ) : UpdateCheckResult

    data class UpToDate(
        val currentVersion: String,
        val latestVersion: String,
        val releaseUrl: String,
    ) : UpdateCheckResult
}

internal fun sanitizeHttpsUrl(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true)) return null
    if (uri.host.isNullOrBlank()) return null
    return trimmed
}

internal fun normalizeVersionTag(raw: String): String =
    raw.trim().removePrefix("v").removePrefix("V").trim()

internal fun compareVersions(left: String, right: String): Int {
    val leftNormalized = normalizeVersionTag(left)
    val rightNormalized = normalizeVersionTag(right)
    val leftNoBuild = leftNormalized.substringBefore('+')
    val rightNoBuild = rightNormalized.substringBefore('+')

    val leftCore = leftNoBuild.substringBefore('-')
    val rightCore = rightNoBuild.substringBefore('-')
    val leftPre = leftNoBuild.substringAfter('-', missingDelimiterValue = "").trim()
    val rightPre = rightNoBuild.substringAfter('-', missingDelimiterValue = "").trim()

    val leftParts = leftCore.split('.').map { it.trim().toIntOrNull() ?: 0 }
    val rightParts = rightCore.split('.').map { it.trim().toIntOrNull() ?: 0 }
    val maxLen = maxOf(leftParts.size, rightParts.size)
    for (i in 0 until maxLen) {
        val l = leftParts.getOrElse(i) { 0 }
        val r = rightParts.getOrElse(i) { 0 }
        if (l != r) return l.compareTo(r)
    }

    return when {
        leftPre.isEmpty() && rightPre.isEmpty() -> 0
        leftPre.isEmpty() -> 1
        rightPre.isEmpty() -> -1
        else -> leftPre.compareTo(rightPre, ignoreCase = true)
    }
}

internal fun isNewerVersion(currentVersion: String, candidateVersion: String): Boolean =
    compareVersions(candidateVersion, currentVersion) > 0

internal fun formatApkSize(bytes: Long?): String? {
    if (bytes == null || bytes <= 0L) return null
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        val kb = (bytes / 1024.0).coerceAtLeast(1.0)
        String.format(Locale.US, "%.0f KB", kb)
    }
}

internal fun parseLatestReleaseResponse(responseBody: String): AppReleaseInfo {
    val root = runCatching { AppJson.json.parseToJsonElement(responseBody).jsonObject }.getOrElse {
        throw IOException("无法解析版本更新响应")
    }
    val tagName = (root["tag_name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
    val versionName = normalizeVersionTag(tagName)
    if (versionName.isEmpty()) {
        throw IOException("未在发布信息中找到有效版本号")
    }
    val title = (root["name"] as? JsonPrimitive)?.contentOrNull?.trim()
        ?.takeIf(String::isNotBlank) ?: "GymStatistics $versionName"
    val notes = (root["body"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
    val htmlUrl = sanitizeHttpsUrl((root["html_url"] as? JsonPrimitive)?.contentOrNull)
        ?: GITHUB_RELEASES_PAGE_URL
    val publishedAt = (root["published_at"] as? JsonPrimitive)?.contentOrNull?.trim()
        ?.takeIf(String::isNotBlank)

    val apkAssets = (root["assets"] as? JsonArray).orEmpty().mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val downloadUrl = sanitizeHttpsUrl((obj["browser_download_url"] as? JsonPrimitive)?.contentOrNull)
        val size = (obj["size"] as? JsonPrimitive)?.longOrNull
        if (name.endsWith(".apk", ignoreCase = true) && downloadUrl != null) {
            Triple(name, downloadUrl, size)
        } else {
            null
        }
    }
    val preferredApk = apkAssets.firstOrNull { (name, _, _) ->
        name.contains("gymstatistics", ignoreCase = true)
    } ?: apkAssets.firstOrNull()

    return AppReleaseInfo(
        versionName = versionName,
        tagName = tagName,
        title = title,
        notes = notes,
        htmlUrl = htmlUrl,
        apkName = preferredApk?.first,
        apkDownloadUrl = preferredApk?.second,
        apkSizeBytes = preferredApk?.third,
        publishedAt = publishedAt,
    )
}

internal fun evaluateUpdateCheck(
    currentVersion: String,
    release: AppReleaseInfo,
): UpdateCheckResult {
    val cleanCurrent = normalizeVersionTag(currentVersion)
    return if (isNewerVersion(cleanCurrent, release.versionName)) {
        UpdateCheckResult.UpdateAvailable(currentVersion = cleanCurrent, release = release)
    } else {
        UpdateCheckResult.UpToDate(
            currentVersion = cleanCurrent,
            latestVersion = release.versionName,
            releaseUrl = release.htmlUrl,
        )
    }
}

internal fun formatUpdateCheckError(statusCode: Int): String = when (statusCode) {
    403, 429 -> "GitHub API 访问受限（HTTP $statusCode），请稍后再试或直接打开发布页查看"
    404 -> "未找到可用的正式发布版本（HTTP 404）"
    in 500..599 -> "GitHub 服务暂时异常（HTTP $statusCode），请稍后重试"
    else -> "检查更新失败（HTTP $statusCode）"
}

internal fun formatUpdateNetworkError(error: Throwable): String = when (error) {
    is SocketTimeoutException -> "连接超时，请检查网络或稍后重试"
    is UnknownHostException -> "无法连接 GitHub，请检查网络环境"
    is SSLException -> "安全连接（HTTPS）失败，请检查网络环境"
    else -> error.message?.takeIf(String::isNotBlank) ?: "检查更新失败，请稍后重试"
}

internal suspend fun checkLatestRelease(
    currentVersion: String = BuildConfig.VERSION_NAME,
    apiUrl: String = GITHUB_LATEST_RELEASE_API,
): Result<UpdateCheckResult> = withContext(Dispatchers.IO) {
    try {
        val targetUrl = sanitizeHttpsUrl(apiUrl)
            ?: throw IOException("更新检查地址必须为 HTTPS")
        val connection = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = UPDATE_CONNECT_TIMEOUT_MS
            readTimeout = UPDATE_READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "GymStatistics/${normalizeVersionTag(currentVersion)}")
        }
        val responseBody = try {
            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (statusCode !in 200..299) {
                throw IOException(formatUpdateCheckError(statusCode))
            }
            body
        } finally {
            connection.disconnect()
        }
        val release = parseLatestReleaseResponse(responseBody)
        Result.success(evaluateUpdateCheck(currentVersion, release))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(IOException(formatUpdateNetworkError(e), e))
    }
}
