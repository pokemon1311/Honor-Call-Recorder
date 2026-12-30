package com.honor.callrecorder.update

import android.content.Context
import java.io.File

/**
 * Zero-network stub compiled into the 'offline' flavor (which has no INTERNET permission).
 */
object AppUpdater {

    const val RELEASES_PAGE_URL = "https://github.com/pokemon1311/Honor-Call-Recorder/releases/latest"

    fun getCurrentVersionName(context: Context): String {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
        } catch (_: Throwable) {
            "1.0.0"
        }
    }

    suspend fun checkForUpdate(context: Context): UpdateCheckResult =
        UpdateCheckResult.UpToDate(getCurrentVersionName(context))

    suspend fun downloadAndVerifyApk(
        context: Context,
        downloadUrl: String,
        expectedSha256: String?,
        onProgress: (Int) -> Unit
    ): File = throw UnsupportedOperationException("Offline flavor does not perform network updates")

    fun installApk(context: Context, apkFile: File) {
        throw UnsupportedOperationException("Offline flavor does not install network updates")
    }
}
