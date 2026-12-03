package com.example.util

import android.content.Context
import com.example.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** One published release, as shown in Settings > About & help > Changelog. */
data class ReleaseNote(
    val tag: String,
    val name: String,
    val body: String,
    /** ISO 8601 as GitHub writes it, or empty when the release has no date. */
    val publishedAt: String,
    val url: String,
    val prerelease: Boolean
)

sealed class ChangelogResult {
    /** [fetchedAt] is when the list was last downloaded, in milliseconds since 1970. */
    data class Loaded(val releases: List<ReleaseNote>, val fetchedAt: Long) : ChangelogResult()
    data class Failed(val message: String) : ChangelogResult()
}

/**
 * The release history shown in the Changelog.
 *
 * Every release has a changelog.json attached (.github/scripts/changelog_json.py). The app downloads
 * it from releases/latest/download, a plain file download that does not use up the 60 requests an
 * hour GitHub's API allows each signed-out IP address (often shared). Only when that file is missing
 * or damaged does the app ask the API. The text of the last good answer is kept in the app's files,
 * so the list still shows without internet. Both sources use the API's field names.
 */
object Changelog {

    private const val CHANGELOG_URL =
        "https://github.com/ahmad-maqsood/unitask/releases/latest/download/changelog.json"
    private const val RELEASES_API_URL =
        "https://api.github.com/repos/ahmad-maqsood/unitask/releases?per_page=30"
    private const val CACHE_FILE = "changelog.json"
    private const val TIMEOUT_MILLIS = 12_000
    /** Thirty descriptions are far smaller than this. */
    private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024

    /**
     * Reads a release list (changelog.json or the API's answer). Drafts and entries without a tag are
     * left out, a release without a title takes its tag as one, and a missing date or body is empty.
     * Throws [org.json.JSONException] when [json] is not a list.
     */
    fun parseReleases(json: String): List<ReleaseNote> {
        val array = JSONArray(json)
        val releases = ArrayList<ReleaseNote>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            if (item.optBoolean("draft", false)) continue
            val tag = item.optString("tag_name", "").trim()
            if (tag.isEmpty()) continue
            // optString turns a JSON null into the text "null", so nulls are checked first.
            fun text(field: String) = if (item.isNull(field)) "" else item.optString(field, "")
            releases += ReleaseNote(
                tag = tag,
                name = text("name").trim().ifEmpty { tag },
                body = text("body").replace("\r\n", "\n").trim(),
                publishedAt = text("published_at").trim(),
                url = text("html_url").trim(),
                prerelease = item.optBoolean("prerelease", false)
            )
        }
        return releases
    }

    /** True when release [tag] is the version this app was built from ("v4.8.0" matches "4.8.0"). */
    fun isInstalled(tag: String, versionName: String): Boolean =
        tag.trim().removePrefix("v").removePrefix("V") == versionName.trim().removePrefix("v").removePrefix("V")

    /** The saved list from the last good download, or null when there is none (or it is damaged). */
    suspend fun loadSaved(context: Context): ChangelogResult.Loaded? = withContext(Dispatchers.IO) {
        val file = File(context.filesDir, CACHE_FILE)
        if (!file.isFile) return@withContext null
        try {
            ChangelogResult.Loaded(parseReleases(file.readText()), file.lastModified())
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        }
    }

    /** Downloads the list and saves it. On any problem nothing saved is touched. */
    suspend fun refresh(context: Context): ChangelogResult = withContext(Dispatchers.IO) {
        val version = UpdateChecker.currentVersion(context)
        try {
            val text = try {
                val published = download(CHANGELOG_URL, version)
                parseReleases(published)
                published
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // A release from before changelog.json, or a damaged file: ask the API instead.
                download(RELEASES_API_URL, version)
            }
            val releases = parseReleases(text)
            val file = File(context.filesDir, CACHE_FILE)
            val temp = File(context.filesDir, "$CACHE_FILE.tmp")
            temp.writeText(text)
            if (!temp.renameTo(file)) {
                file.writeText(text)
                temp.delete()
            }
            ChangelogResult.Loaded(releases, System.currentTimeMillis())
        } catch (e: RateLimited) {
            ChangelogResult.Failed(context.getString(R.string.update_error_rate_limited))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            ChangelogResult.Failed(context.getString(R.string.changelog_error_unreachable))
        }
    }

    private class RateLimited : Exception()

    private fun download(url: String, versionName: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "UniTask-Android/$versionName")
            val code = connection.responseCode
            if (code == 429 || (code == 403 && connection.getHeaderField("x-ratelimit-remaining") == "0")) {
                throw RateLimited()
            }
            if (code != 200) throw java.io.IOException("HTTP $code")
            val out = java.io.ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (out.size() + read > MAX_RESPONSE_BYTES) throw java.io.IOException("Response too large")
                    out.write(buffer, 0, read)
                }
            }
            return out.toString(Charsets.UTF_8.name())
        } finally {
            connection.disconnect()
        }
    }
}
