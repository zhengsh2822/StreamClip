package com.pisces312.streamclip.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 应用更新检测（走 GitHub Releases）。
 *
 * ## 为什么用 Releases API
 * `/repos/{owner}/{repo}/releases/latest` 只会返回**最新一个正式 Release**
 * （草稿与预发布不会出现在这个接口里），版本号与下载地址都在同一份 JSON 中，
 * 不需要自建服务端，也不需要维护额外的版本清单文件。
 *
 * ## 为什么用 HttpURLConnection
 * 项目没有 OkHttp / Retrofit，为一个 GET JSON 引入整套网络库不划算；
 * 同步阻塞调用包在 [Dispatchers.IO] 里，配合 10s 超时即可。
 *
 * ## 版本比较
 * 按 `.` 分段做**数值**比较（`2.3.10` > `2.3.9`），只取每段的数字前缀，
 * 因此 `v2.3.1-ui`、`2.3.1` 会被视为同一版本 —— 本地版本号没有后缀也不会误报。
 */
object UpdateChecker {

    /** 分支仓库（UI 定制版）：应用内所有"查看源码 / 下载新版本"入口都应指向这里。 */
    const val REPO = "zhengsh2822/StreamClip"

    /** 仓库主页。 */
    const val REPO_URL = "https://github.com/$REPO"

    /** Releases 列表页（没有 APK 直链时的兜底地址）。 */
    const val RELEASES_URL = "$REPO_URL/releases"

    private const val API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val TIMEOUT_MS = 10_000

    /** 检测结果。 */
    sealed interface Result {

        /** 有新版本可用。 */
        data class Available(
            /** 远端版本号（已去掉 `v` 前缀）。 */
            val version: String,
            /** Release 正文（Markdown 原文）。 */
            val notes: String,
            /** Release 页面地址。 */
            val pageUrl: String,
            /** APK 附件直链；没有附件时为 null。 */
            val apkUrl: String?
        ) : Result

        /** 已是最新版本。 */
        data object UpToDate : Result

        /** 检测失败（网络不可达 / 接口异常）。 */
        data class Failed(val message: String) : Result
    }

    /**
     * 查询最新 Release 并与 [currentVersion] 比较。
     *
     * 不做任何缓存：检查更新是低频手动操作，实时值比缓存更符合预期。
     */
    suspend fun check(currentVersion: String): Result = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject(httpGet(API))
            val tag = json.optString("tag_name").removePrefix("v").removePrefix("V")
            if (tag.isEmpty()) return@withContext Result.Failed("empty tag_name")

            val pageUrl = json.optString("html_url").ifEmpty { RELEASES_URL }
            val apkUrl = json.optJSONArray("assets")?.let { assets ->
                (0 until assets.length())
                    .map { assets.getJSONObject(it) }
                    .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
                    ?.optString("browser_download_url")
                    ?.ifEmpty { null }
            }

            if (isNewer(tag, currentVersion)) {
                Result.Available(tag, json.optString("body"), pageUrl, apkUrl)
            } else {
                Result.UpToDate
            }
        } catch (e: Exception) {
            Result.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    /** 用外部浏览器打开地址（APK 直链或 Release 页面）。 */
    fun openUrl(context: Context, url: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /** [remote] 是否比 [local] 新。 */
    internal fun isNewer(remote: String, local: String): Boolean {
        val r = versionParts(remote)
        val l = versionParts(local)
        if (r.isEmpty() || l.isEmpty()) return false
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    /** 取每段数字前缀：`v2.3.10-ui` → `[2, 3, 10]`。 */
    private fun versionParts(version: String): List<Int> =
        version.trim()
            .removePrefix("v")
            .removePrefix("V")
            .split('.', '-', '+', ' ')
            .mapNotNull { part -> part.takeWhile(Char::isDigit).toIntOrNull() }

    private fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Accept", "application/vnd.github+json")
            // GitHub API 要求必须带 User-Agent，否则直接 403
            setRequestProperty("User-Agent", "StreamClip-UpdateChecker")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
