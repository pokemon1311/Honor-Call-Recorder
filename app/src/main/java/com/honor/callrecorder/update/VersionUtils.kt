package com.honor.callrecorder.update

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale

sealed class UpdateCheckResult {
    data class UpdateAvailable(
        val latestVersion: String,
        val apkDownloadUrl: String?,
        val expectedSha256: String?,
        val releasePageUrl: String
    ) : UpdateCheckResult()

    data class UpToDate(val currentVersion: String) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

data class AssetCandidate(
    val name: String,
    val downloadUrl: String,
    val digestHeader: String? = null
)

data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: List<String> = emptyList()
) : Comparable<SemVer> {

    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)

        // Normal release has higher precedence than pre-release (1.3.5 > 1.3.5-beta.1)
        if (preRelease.isEmpty() && other.preRelease.isEmpty()) return 0
        if (preRelease.isEmpty()) return 1
        if (other.preRelease.isEmpty()) return -1

        val len = maxOf(preRelease.size, other.preRelease.size)
        for (i in 0 until len) {
            if (i >= preRelease.size) return -1
            if (i >= other.preRelease.size) return 1
            val a = preRelease[i]
            val b = other.preRelease[i]
            if (a == b) continue
            val aNum = a.toLongOrNull()
            val bNum = b.toLongOrNull()
            val cmp = when {
                aNum != null && bNum != null -> aNum.compareTo(bNum)
                aNum != null -> -1 // Numeric identifiers have lower precedence than alphanumeric per SemVer 2.0
                bNum != null -> 1
                else -> a.compareTo(b)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }
}

object VersionUtils {

    private val FLAVOR_SUFFIXES = listOf("-offline", "-standard", "-debug", "-release")

    fun parseSemVer(raw: String): SemVer? {
        var cleaned = raw.trim().removePrefix("v").removePrefix("V")
        // Strip build metadata (+...)
        cleaned = cleaned.substringBefore("+")
        // Strip local Gradle flavor suffixes (-offline, -standard) that are not SemVer pre-releases
        for (suffix in FLAVOR_SUFFIXES) {
            if (cleaned.endsWith(suffix, ignoreCase = true)) {
                cleaned = cleaned.dropLast(suffix.length)
            }
        }
        if (cleaned.isBlank()) return null

        val corePart = cleaned.substringBefore("-")
        val prePart = if (cleaned.contains("-")) cleaned.substringAfter("-") else ""

        val nums = corePart.split(".")
        if (nums.isEmpty() || nums.size > 4) return null
        val major = nums.getOrNull(0)?.toIntOrNull() ?: return null
        val minor = nums.getOrNull(1)?.toIntOrNull() ?: 0
        val patch = nums.getOrNull(2)?.toIntOrNull() ?: 0

        val preTokens = if (prePart.isBlank()) {
            emptyList()
        } else {
            prePart.split(".").filter { it.isNotBlank() }
        }
        return SemVer(major, minor, patch, preTokens)
    }

    fun isNewerVersion(remote: String, local: String): Boolean {
        val r = parseSemVer(remote) ?: return false
        val l = parseSemVer(local) ?: return false
        return r > l
    }

    /**
     * Strictly filters GitHub release assets to match our official HonorCallRecorder APK naming
     * and avoids picking offline APKs for the standard updater (or unrelated APKs).
     */
    fun selectMatchingApkAsset(
        assets: List<AssetCandidate>,
        preferOffline: Boolean = false
    ): AssetCandidate? {
        val apks = assets.filter {
            it.name.endsWith(".apk", ignoreCase = true) &&
                it.name.startsWith("HonorCallRecorder", ignoreCase = true) &&
                it.downloadUrl.startsWith("https://github.com/", ignoreCase = true)
        }
        if (apks.isEmpty()) return null

        return if (preferOffline) {
            apks.firstOrNull { it.name.contains("offline", ignoreCase = true) }
        } else {
            apks.firstOrNull { it.name.contains("standard", ignoreCase = true) }
                ?: apks.firstOrNull { !it.name.contains("offline", ignoreCase = true) }
        }
    }

    /**
     * Extracts SHA-256 hex digest from GitHub API asset "digest" field ("sha256:<64hex>")
     * or from a SHA256SUMS.txt file content.
     */
    fun extractExpectedSha256(
        asset: AssetCandidate,
        sha256SumsContent: String?
    ): String? {
        val fromDigest = asset.digestHeader
            ?.trim()
            ?.takeIf { it.startsWith("sha256:", ignoreCase = true) }
            ?.substringAfter(":")
            ?.lowercase(Locale.US)
            ?.takeIf { it.matches(Regex("^[0-9a-f]{64}$")) }
        if (fromDigest != null) return fromDigest

        if (!sha256SumsContent.isNullOrBlank()) {
            return parseSha256SumsForFile(sha256SumsContent, asset.name)
        }
        return null
    }

    fun parseSha256SumsForFile(sumsText: String, targetFileName: String): String? {
        for (rawLine in sumsText.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            // Standard sha256sum format: "<64-hex>  <filename>" or "<64-hex> *<filename>"
            val parts = line.split(Regex("\\s+"), limit = 2)
            if (parts.size == 2) {
                val hash = parts[0].lowercase(Locale.US)
                val file = parts[1].trimStart('*').trim()
                if (hash.matches(Regex("^[0-9a-f]{64}$")) &&
                    file.substringAfterLast('/').equals(targetFileName, ignoreCase = true)
                ) {
                    return hash
                }
            }
        }
        return null
    }

    fun computeFileSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16 * 1024)
        FileInputStream(file).use { fis ->
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(Locale.US, it) }
    }
}
