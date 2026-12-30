package com.honor.callrecorder

import com.honor.callrecorder.update.AssetCandidate
import com.honor.callrecorder.update.VersionUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VersionUtilsTest {

    @Test
    fun `isNewerVersion handles standard SemVer and v prefixes`() {
        assertTrue(VersionUtils.isNewerVersion("v1.3.5", "1.3.4"))
        assertTrue(VersionUtils.isNewerVersion("2.0.0", "1.9.9"))
        assertFalse(VersionUtils.isNewerVersion("v1.3.4", "1.3.4"))
        assertFalse(VersionUtils.isNewerVersion("1.3.3", "1.3.4"))
    }

    @Test
    fun `isNewerVersion handles pre-release tags and flavor suffixes properly`() {
        // Stable release is newer than its own pre-release
        assertTrue(VersionUtils.isNewerVersion("v1.3.5", "1.3.5-beta.1"))
        assertTrue(VersionUtils.isNewerVersion("v1.3.5-rc.1", "1.3.5-beta.2"))
        assertTrue(VersionUtils.isNewerVersion("v1.3.5-beta.1", "1.3.4"))
        // Pre-release of next version is NOT newer than already-installed stable of same version
        assertFalse(VersionUtils.isNewerVersion("v1.3.5-beta", "1.3.5"))
        // Flavor suffix (-offline) is ignored for core version equality
        assertFalse(VersionUtils.isNewerVersion("v1.3.5", "1.3.5-offline"))
        assertTrue(VersionUtils.isNewerVersion("v1.3.6", "1.3.5-offline"))
    }

    @Test
    fun `selectMatchingApkAsset filters strictly by HonorCallRecorder prefix and flavor`() {
        val assets = listOf(
            AssetCandidate("random-tool.apk", "https://github.com/o/r/releases/download/v1.3.5/random-tool.apk"),
            AssetCandidate("HonorCallRecorder-v1.3.5-offline.apk", "https://github.com/o/r/releases/download/v1.3.5/HonorCallRecorder-v1.3.5-offline.apk"),
            AssetCandidate("HonorCallRecorder-v1.3.5-standard.apk", "https://github.com/o/r/releases/download/v1.3.5/HonorCallRecorder-v1.3.5-standard.apk")
        )

        val std = VersionUtils.selectMatchingApkAsset(assets, preferOffline = false)
        assertNotNull(std)
        assertEquals("HonorCallRecorder-v1.3.5-standard.apk", std?.name)

        val off = VersionUtils.selectMatchingApkAsset(assets, preferOffline = true)
        assertNotNull(off)
        assertEquals("HonorCallRecorder-v1.3.5-offline.apk", off?.name)

        val untrustedHost = listOf(
            AssetCandidate("HonorCallRecorder-v1.3.5.apk", "http://evil.example.com/HonorCallRecorder-v1.3.5.apk")
        )
        assertNull(VersionUtils.selectMatchingApkAsset(untrustedHost, preferOffline = false))
    }

    @Test
    fun `extractExpectedSha256 and computeFileSha256 verify digests accurately`() {
        val tmp = File.createTempFile("honor_sha_test", ".bin")
        try {
            tmp.writeText("HonorCallRecorderTestPayload", Charsets.UTF_8)
            val actualHash = VersionUtils.computeFileSha256(tmp)
            assertEquals(64, actualHash.length)

            val candidateWithDigest = AssetCandidate(
                name = "HonorCallRecorder-v1.3.5-standard.apk",
                downloadUrl = "https://github.com/o/r/a.apk",
                digestHeader = "sha256:${actualHash.uppercase()}"
            )
            assertEquals(actualHash, VersionUtils.extractExpectedSha256(candidateWithDigest, null))

            val sumsText = """
                # Release checksums
                0000000000000000000000000000000000000000000000000000000000000000  HonorCallRecorder-v1.3.5-offline.apk
                $actualHash  *HonorCallRecorder-v1.3.5-standard.apk
            """.trimIndent()
            val candidateNoDigest = candidateWithDigest.copy(digestHeader = null)
            assertEquals(actualHash, VersionUtils.extractExpectedSha256(candidateNoDigest, sumsText))
        } finally {
            tmp.delete()
        }
    }
}
