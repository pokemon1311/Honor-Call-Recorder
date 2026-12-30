package com.honor.callrecorder.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

object AppUpdater {

    const val RELEASES_PAGE_URL = "https://github.com/pokemon1311/Honor-Call-Recorder/releases/latest"
    private const val LATEST_API_URL = "https://api.github.com/repos/pokemon1311/Honor-Call-Recorder/releases/latest"

    fun getCurrentVersionName(context: Context): String {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
        } catch (_: Throwable) {
            "1.0.0"
        }
    }

    suspend fun checkForUpdate(context: Context): UpdateCheckResult = withContext(Dispatchers.IO) {
        val currentVersion = getCurrentVersionName(context)
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(LATEST_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10000
                readTimeout = 10000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "HonorCallRecorder/$currentVersion")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext UpdateCheckResult.Error("HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tagName = json.optString("tag_name", "").trim()
            val htmlUrl = json.optString("html_url", RELEASES_PAGE_URL)

            val candidates = mutableListOf<AssetCandidate>()
            var sumsUrl: String? = null
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    val dlUrl = asset.optString("browser_download_url", "")
                    val digest = asset.optString("digest", "").ifBlank { null }
                    if (name.equals("SHA256SUMS.txt", ignoreCase = true) && dlUrl.startsWith("https://")) {
                        sumsUrl = dlUrl
                    } else if (name.endsWith(".apk", ignoreCase = true) && dlUrl.isNotBlank()) {
                        candidates += AssetCandidate(name, dlUrl, digest)
                    }
                }
            }

            if (tagName.isNotBlank() && VersionUtils.isNewerVersion(tagName, currentVersion)) {
                val chosen = VersionUtils.selectMatchingApkAsset(candidates, preferOffline = false)
                var expectedSha: String? = null
                if (chosen != null) {
                    val sumsText = if (chosen.digestHeader == null && sumsUrl != null) {
                        fetchSmallText(sumsUrl)
                    } else null
                    expectedSha = VersionUtils.extractExpectedSha256(chosen, sumsText)
                }
                UpdateCheckResult.UpdateAvailable(
                    latestVersion = tagName.removePrefix("v").removePrefix("V"),
                    apkDownloadUrl = chosen?.downloadUrl,
                    expectedSha256 = expectedSha,
                    releasePageUrl = htmlUrl
                )
            } else {
                UpdateCheckResult.UpToDate(currentVersion)
            }
        } catch (t: Throwable) {
            UpdateCheckResult.Error(t.message ?: t.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }

    private fun fetchSmallText(initialUrl: String): String? {
        var url = initialUrl
        var redirects = 0
        var conn: HttpURLConnection? = null
        return try {
            while (redirects < 5) {
                if (!url.startsWith("https://", ignoreCase = true)) return null
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", "HonorCallRecorder")
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: break
                    conn.disconnect()
                    url = loc
                    redirects++
                } else {
                    break
                }
            }
            val active = conn ?: return null
            if (active.responseCode in 200..299) {
                active.inputStream.bufferedReader().use { it.readText().take(32_768) }
            } else null
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Downloads the APK over HTTPS and verifies its SHA-256 digest before returning.
     * Throws SecurityException and deletes the file if expectedSha256 is missing or mismatches.
     */
    suspend fun downloadAndVerifyApk(
        context: Context,
        downloadUrl: String,
        expectedSha256: String?,
        onProgress: (Int) -> Unit
    ): File = withContext(Dispatchers.IO) {
        if (expectedSha256.isNullOrBlank()) {
            throw SecurityException("Missing SHA-256 checksum for release asset; refusing unverified install")
        }

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(updatesDir, "HonorCallRecorder-update.apk")
        if (target.exists()) target.delete()

        var url = downloadUrl
        var redirects = 0
        var conn: HttpURLConnection? = null
        try {
            while (redirects < 5) {
                if (!url.startsWith("https://", ignoreCase = true)) {
                    throw SecurityException("Refusing non-HTTPS redirect")
                }
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 15000
                    readTimeout = 30000
                    setRequestProperty("User-Agent", "HonorCallRecorder")
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: break
                    conn.disconnect()
                    url = loc
                    redirects++
                } else {
                    break
                }
            }
            val active = conn ?: throw IllegalStateException("No connection")
            if (active.responseCode !in 200..299) {
                throw IllegalStateException("HTTP ${active.responseCode}")
            }
            val total = active.contentLengthLong
            var readTotal = 0L
            val buf = ByteArray(16 * 1024)
            var lastPercent = -1

            active.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        readTotal += n
                        if (total > 0L) {
                            val pct = ((readTotal * 100L) / total).toInt().coerceIn(0, 100)
                            if (pct != lastPercent) {
                                lastPercent = pct
                                onProgress(pct)
                            }
                        }
                    }
                }
            }

            val actualSha = VersionUtils.computeFileSha256(target)
            if (!actualSha.equals(expectedSha256.trim().lowercase(Locale.US), ignoreCase = true)) {
                target.delete()
                throw SecurityException("SHA-256 mismatch: expected $expectedSha256, got $actualSha")
            }
            target
        } catch (t: Throwable) {
            if (target.exists()) target.delete()
            throw t
        } finally {
            conn?.disconnect()
        }
    }

    fun installApk(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
