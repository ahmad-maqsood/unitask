package com.example.util

import android.content.Context
import androidx.core.content.edit
import com.example.R
import org.json.JSONObject
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
sealed class UpdateResult {
    /** [notes] is the release description from GitHub as plain text, or null if it could not be loaded. */
    data class Available(
        val latestVersion: String,
        val pageUrl: String,
        val notes: String? = null
    ) : UpdateResult() {
        /**
         * Direct link to the release APK. The release workflow publishes it as "UniTask-<version>.apk"
         * under the release tag, so the link can be built from the tag without another request.
         */
        val apkUrl: String
            get() = UpdateChecker.apkUrlForTag(latestVersion)
    }
    data class UpToDate(val currentVersion: String) : UpdateResult()
    data class Failed(val message: String) : UpdateResult()
}

/**
 * Asks GitHub for the newest release of the app and compares its tag (for example "v1.0.1")
 * with this app's versionName (app/build.gradle.kts). The "Build release APK" workflow
 * sets versionName and versionCode from the version you type there.
 */
object UpdateChecker {

    private const val RELEASES_PAGE =
        "https://github.com/ahmad-maqsood/unitask/releases/latest"

    private const val RELEASE_BY_TAG_API =
        "https://api.github.com/repos/ahmad-maqsood/unitask/releases/tags/"

    private const val RELEASE_DOWNLOAD_BASE =
        "https://github.com/ahmad-maqsood/unitask/releases/download/"

    /** "v4.5.0" becomes ".../releases/download/v4.5.0/UniTask-4.5.0.apk". */
    fun apkUrlForTag(tag: String): String {
        val encodedTag = URLEncoder.encode(tag, "UTF-8").replace("+", "%20")
        val name = tag.trim().removePrefix("v").removePrefix("V")
        return "$RELEASE_DOWNLOAD_BASE$encodedTag/UniTask-$name.apk"
    }

    /** The notes of the newest release, kept so the 10 minute re-checks do not ask GitHub again. */
    @Volatile private var cachedNotes: Pair<String, String>? = null

    fun currentVersion(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    } catch (_: Exception) {
        "0"
    }

    private suspend fun fetch(context: Context): UpdateResult = withContext(Dispatchers.IO) {
        val current = currentVersion(context)
        try {
            // Follow redirects by hand (at most 5) until the address contains ".../releases/tag/<tag>".
            // A moved or renamed repository adds one extra redirect before that, so one hop is not enough.
            var url = RELEASES_PAGE
            var code = 0
            var location = ""
            var hops = 0
            while (hops < 5) {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    instanceFollowRedirects = false
                    requestMethod = "HEAD"
                    setRequestProperty("User-Agent", "UniTask-Android/$current")
                }
                try {
                    code = connection.responseCode
                    location = connection.getHeaderField("Location").orEmpty()
                } finally {
                    connection.disconnect()
                }
                if (code !in 300..399 || location.isBlank() || location.contains("/releases/tag/")) break
                val next = URL(URL(url), location)
                if (next.host != "github.com") break
                url = next.toString()
                hops++
            }
            if (code in 300..399) {
                val rawTag = location
                    .substringAfter("/releases/tag/", "")
                    .substringBefore('?')
                    .substringBefore('#')
                    .trim('/')
                val tag = try {
                    java.net.URLDecoder.decode(rawTag, "UTF-8")
                } catch (_: Exception) {
                    rawTag
                }
                if (tag.isBlank()) {
                    UpdateResult.Failed(context.getString(R.string.update_error_no_release))
                } else if (isNewer(tag, current)) {
                    val page = if (location.startsWith("http")) location else RELEASES_PAGE
                    UpdateResult.Available(tag, page, releaseNotes(tag, current))
                } else {
                    UpdateResult.UpToDate(current)
                }
            } else if (code == 404) {
                UpdateResult.Failed(context.getString(R.string.update_error_no_release))
            } else if (code == 403 || code == 429) {
                UpdateResult.Failed(context.getString(R.string.update_error_rate_limited))
            } else {
                UpdateResult.Failed(context.getString(R.string.update_error_http, code))
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            UpdateResult.Failed(context.getString(R.string.update_error_unreachable))
        }
    }

    /**
     * The "what's new" text of release [tag], read from GitHub. Asked only when a newer release exists.
     * Returns null on any problem (no internet, limit reached, empty description): the pop-up then
     * simply shows no notes. Blocking, so call it off the main thread.
     */
    private fun releaseNotes(tag: String, current: String): String? {
        cachedNotes?.let { if (it.first == tag) return it.second }
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(RELEASE_BY_TAG_API + URLEncoder.encode(tag, "UTF-8")).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 8_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "UniTask-Android/$current")
            }
            if (connection.responseCode == 200) {
                val json = connection.inputStream.bufferedReader().use { it.readText() }
                val notes = releaseNotesToPlainText(JSONObject(json).optString("body", ""))
                    .ifBlank { null }
                if (notes != null) cachedNotes = tag to notes
                notes
            } else {
                null
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Turns a release description written in Markdown into plain text a dialog can show:
     * no # headings, ** bold **, links or images, and "-" bullets become "•". Long text is cut at [maxChars].
     */
    fun releaseNotesToPlainText(markdown: String, maxChars: Int = 3000): String {
        var s = markdown.replace("\r\n", "\n").replace("\r", "\n")
        s = s.replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
        s = s.replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), "")
        s = s.replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
        s = s.replace(Regex("(?m)^[ ]{0,3}#{1,6}[ \\t]*"), "")
        s = s.replace(Regex("(?m)^[ \\t]*[-*+][ \\t]+"), "• ")
        s = s.replace(Regex("(\\*\\*|__)(.+?)\\1"), "$2")
        s = s.replace("`", "")
        s = s.replace(Regex("\\n{3,}"), "\n\n").trim()
        if (s.length > maxChars) s = s.take(maxChars).trimEnd() + "…"
        return s
    }

    private val _available = MutableStateFlow<UpdateResult.Available?>(null)

    /** The newest release when it is newer than this app, otherwise null. Shared by the pop-up, the bell and Settings. */
    val available: StateFlow<UpdateResult.Available?> = _available.asStateFlow()

    private const val PREFS = "update_state"
    private const val KEY_TAG = "available_tag"
    private const val KEY_PAGE = "available_page"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Keeps a found update on the phone, so it is still known after a restart without internet. */
    internal fun remember(context: Context, update: UpdateResult.Available?) {
        prefs(context).edit {
            if (update == null) {
                clear()
            } else {
                putString(KEY_TAG, update.latestVersion)
                putString(KEY_PAGE, update.pageUrl)
            }
        }
    }

    /** Shares the saved update again, until this app is as new as it. Then it is forgotten. */
    fun restore(context: Context) {
        val tag = prefs(context).getString(KEY_TAG, null) ?: return
        if (!isNewer(tag, currentVersion(context))) {
            remember(context, null)
            _available.value = null
        } else if (_available.value == null) {
            _available.value = UpdateResult.Available(tag, prefs(context).getString(KEY_PAGE, null) ?: RELEASES_PAGE)
        }
    }

    private const val CHECK_EVERY_MILLIS = 10 * 60 * 1000L
    private val checkLock = Mutex()
    @Volatile private var lastCheckMillis = 0L

    /** Asks GitHub and shares the answer with everyone listening to [available]. A failed check changes nothing. */
    suspend fun check(context: Context): UpdateResult {
        val result = fetch(context)
        if (result !is UpdateResult.Failed) {
            _available.value = result as? UpdateResult.Available
            remember(context, _available.value)
            lastCheckMillis = System.currentTimeMillis()
        }
        return result
    }

    /** Silent check on app open: asks GitHub only if the last good answer is older than 10 minutes. */
    suspend fun checkIfDue(context: Context): UpdateResult.Available? = checkLock.withLock {
        val age = System.currentTimeMillis() - lastCheckMillis
        if (lastCheckMillis == 0L || age >= CHECK_EVERY_MILLIS) check(context)
        _available.value
    }
    /** "v1.2.0" is newer than "1.1"; missing parts count as 0. */
    fun isNewer(latestTag: String, current: String): Boolean {
        val aCore = versionParts(latestTag)
        val bCore = versionParts(current)
        val maxCoreLen = maxOf(aCore.size, bCore.size)
        for (i in 0 until maxCoreLen) {
            val x = aCore.getOrElse(i) { 0 }
            val y = bCore.getOrElse(i) { 0 }
            if (x != y) return x > y
        }

        val aPre = preReleaseParts(latestTag)
        val bPre = preReleaseParts(current)

        if (aPre == null && bPre != null) {
            return true
        }
        if (aPre != null && bPre == null) {
            return false
        }
        if (aPre != null && bPre != null) {
            for (i in 0 until minOf(aPre.size, bPre.size)) {
                val tA = aPre[i]
                val tB = bPre[i]
                val numA = tA.toLongOrNull()
                val numB = tB.toLongOrNull()
                if (numA != null && numB != null) {
                    if (numA != numB) return numA > numB
                } else if (numA != null && numB == null) {
                    return false
                } else if (numA == null && numB != null) {
                    return true
                } else {
                    val cmp = tA.compareTo(tB)
                    if (cmp != 0) return cmp > 0
                }
            }
            if (aPre.size != bPre.size) {
                return aPre.size > bPre.size
            }
        }
        return false
    }

    private fun versionParts(version: String): List<Int> {
        val clean = version.trim().removePrefix("v").removePrefix("V")
        val withoutBuild = clean.substringBefore('+')
        val coreStr = withoutBuild.substringBefore('-')
        return coreStr.split('.').map { part ->
            part.filter { it.isDigit() }.toIntOrNull() ?: 0
        }
    }

    private fun preReleaseParts(version: String): List<String>? {
        val clean = version.trim().removePrefix("v").removePrefix("V")
        val withoutBuild = clean.substringBefore('+')
        if (!withoutBuild.contains('-')) return null
        val preStr = withoutBuild.substringAfter('-')
        val tokens = mutableListOf<String>()
        val currentToken = StringBuilder()
        for (ch in preStr) {
            if (ch == '.' || ch == '-') {
                if (currentToken.isNotEmpty()) {
                    tokens.add(currentToken.toString())
                    currentToken.clear()
                }
            } else {
                if (currentToken.isNotEmpty()) {
                    val lastCh = currentToken.last()
                    val isLastDigit = lastCh.isDigit()
                    val isCurrDigit = ch.isDigit()
                    val isLastLetter = lastCh.isLetter()
                    val isCurrLetter = ch.isLetter()
                    if ((isLastDigit && isCurrLetter) || (isLastLetter && isCurrDigit)) {
                        tokens.add(currentToken.toString())
                        currentToken.clear()
                    }
                }
                currentToken.append(ch)
            }
        }
        if (currentToken.isNotEmpty()) {
            tokens.add(currentToken.toString())
        }
        return tokens
    }
}
