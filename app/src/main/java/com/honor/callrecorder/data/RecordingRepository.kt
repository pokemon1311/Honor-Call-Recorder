package com.honor.callrecorder.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.CallLog
import android.provider.ContactsContract
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CallRecordingItem(
    val file: File,
    val displayName: String,
    val phoneNumber: String,
    val dateLabel: String,
    val timeLabel: String,
    val dayKey: String,        // yyyy-MM-dd for grouping & calendar filtering
    val dayShortLabel: String, // dd.MM.
    val dayFullLabel: String,  // dd.MM.yyyy
    val durationMs: Long,
    val lastModified: Long,
    val sizeBytes: Long,
    val isVoip: Boolean,
    val isCallLogLinked: Boolean
)

object RecordingRepository {

    private val voipPrefixes = listOf("WhatsApp", "Viber", "Telegram", "Messenger", "Instagram", "Signal", "VoIP")

    fun getHonorCallRecordDir(): File {
        val dir = File(Environment.getExternalStorageDirectory(), "Sounds/CallRecord")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    /**
     * Exact Honor/Huawei HnContacts CallRecord filename format:
     *   ContactName@+15550199_yyyyMMddHHmmss.m4a
     *   +15550199_yyyyMMddHHmmss.m4a
     *   unknown_yyyyMMddHHmmss.m4a
     */
    fun buildOutputFile(context: Context, rawNumber: String?): File {
        val dir = getHonorCallRecordDir()
        val cleanNumber = rawNumber?.trim()?.replace(Regex("[^+0-9]"), "").orEmpty()
        val contactName = if (cleanNumber.isNotEmpty()) resolveCallerName(context, cleanNumber) else null
        val timestamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(Date())

        val safeContact = contactName
            ?.replace(Regex("[\\\\/:*?\"<>|@_]"), " ")
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.take(32)
            .orEmpty()

        val baseName = when {
            safeContact.isNotEmpty() && cleanNumber.isNotEmpty() -> "${safeContact}@${cleanNumber}_${timestamp}"
            cleanNumber.isNotEmpty() -> "${cleanNumber}_${timestamp}"
            else -> "unknown_${timestamp}"
        }
        return File(dir, "$baseName.m4a")
    }

    fun buildVoipOutputFile(appLabel: String): File {
        val dir = getHonorCallRecordDir()
        val safeApp = appLabel.replace(Regex("[\\\\/:*?\"<>|@_]"), "").trim().ifBlank { "VoIP" }
        val timestamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(Date())
        return File(dir, "${safeApp}_Poziv_${timestamp}.m4a")
    }

    fun buildInternalOutputFile(label: String?): File {
        val dir = getHonorCallRecordDir()
        val safeLabel = label?.replace(Regex("[\\\\/:*?\"<>|@_]"), " ")?.trim().orEmpty()
        val timestamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(Date())
        val prefix = if (safeLabel.isNotEmpty()) safeLabel else "Zvuk"
        return File(dir, "${prefix}_Snimak_${timestamp}.wav")
    }

    fun syncLegacyFilesToHonorCallLog(context: Context): Int {
        val dir = getHonorCallRecordDir()
        val files = dir.listFiles { f -> f.isFile && !f.name.contains("@") } ?: return 0
        val legacyRegex = Regex("^(.+)_([+0-9]{5,})_(\\d{14})\\.([a-zA-Z0-9]+)$")
        var migrated = 0
        for (file in files) {
            val match = legacyRegex.matchEntire(file.name) ?: continue
            val namePart = match.groupValues[1].replace("_", " ").trim()
            val numberPart = match.groupValues[2]
            val tsPart = match.groupValues[3]
            val ext = match.groupValues[4]
            if (voipPrefixes.any { namePart.equals(it, ignoreCase = true) }) continue
            val target = File(dir, "${namePart}@${numberPart}_${tsPart}.${ext}")
            if (!target.exists() && file.renameTo(target)) {
                scanMediaFile(context, target)
                migrated++
            }
        }
        return migrated
    }

    /**
     * Resolves the caller name directly from Honor/Huawei Contacts (ContactsContract)
     * and falls back to Honor/Huawei Call Log cached caller name (CallLog.Calls.CACHED_NAME).
     */
    fun resolveCallerName(context: Context, phoneNumber: String): String? {
        val fromContacts = lookupContactName(context, phoneNumber)
        if (!fromContacts.isNullOrBlank()) return fromContacts
        return lookupCallLogCachedName(context, phoneNumber)
    }

    fun lookupContactName(context: Context, phoneNumber: String): String? {
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(phoneNumber)
            )
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun lookupCallLogCachedName(context: Context, phoneNumber: String): String? {
        return try {
            val digits = phoneNumber.replace(Regex("[^0-9]"), "")
            val tail = if (digits.length > 7) digits.takeLast(7) else digits
            if (tail.isBlank()) return null
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER),
                "${CallLog.Calls.NUMBER} LIKE ?",
                arrayOf("%$tail"),
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val cached = cursor.getString(0)
                    if (!cached.isNullOrBlank()) return cached
                }
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun scanMediaFile(context: Context, file: File) {
        try {
            val mime = when (file.extension.lowercase(Locale.US)) {
                "wav" -> "audio/wav"
                "mp3" -> "audio/mpeg"
                "ogg" -> "audio/ogg"
                "amr" -> "audio/amr"
                else -> "audio/mp4"
            }
            MediaScannerConnection.scanFile(
                context.applicationContext,
                arrayOf(file.absolutePath),
                arrayOf(mime),
                null
            )
        } catch (_: Throwable) {
        }
    }

    fun listRecordings(context: Context? = null): List<CallRecordingItem> {
        val dir = getHonorCallRecordDir()
        val files = dir.listFiles { f ->
            f.isFile && f.length() > 0 && (
                f.extension.equals("m4a", ignoreCase = true) ||
                    f.extension.equals("mp3", ignoreCase = true) ||
                    f.extension.equals("amr", ignoreCase = true) ||
                    f.extension.equals("wav", ignoreCase = true) ||
                    f.extension.equals("ogg", ignoreCase = true)
                )
        } ?: return emptyList()

        val dateFmt = SimpleDateFormat("dd.MM.  HH:mm", Locale.getDefault())
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val dayKeyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayShortFmt = SimpleDateFormat("dd.MM.", Locale.getDefault())
        val dayFullFmt = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())

        val contactCache = HashMap<String, String?>()

        return files
            .sortedByDescending { it.lastModified() }
            .map { file ->
                val duration = extractDurationMs(file)
                val stem = file.nameWithoutExtension

                var displayName = stem
                var phoneNumber = ""
                var isCallLogLinked = false

                if (stem.contains("@")) {
                    val atIdx = stem.lastIndexOf('@')
                    displayName = stem.substring(0, atIdx).ifBlank { "" }
                    val afterAt = stem.substring(atIdx + 1)
                    phoneNumber = afterAt.substringBefore("_")
                    isCallLogLinked = true
                } else {
                    val parts = stem.split("_")
                    if (parts.size >= 2 && parts[0].matches(Regex("^[+0-9]{5,}$"))) {
                        displayName = parts[0]
                        phoneNumber = parts[0]
                        isCallLogLinked = true
                    } else if (parts.size >= 3) {
                        displayName = parts.dropLast(2).joinToString(" ").ifBlank { parts[0] }
                        phoneNumber = parts[parts.size - 2].takeIf { it.matches(Regex("^[+0-9]{5,}$")) }.orEmpty()
                    } else if (parts.size == 2) {
                        displayName = parts[0]
                    }
                }

                // Always enrich with live contact name from Honor/Huawei Contacts & Call Log
                if (context != null && phoneNumber.isNotBlank()) {
                    val resolved = contactCache.getOrPut(phoneNumber) {
                        resolveCallerName(context, phoneNumber)
                    }
                    if (!resolved.isNullOrBlank()) {
                        displayName = resolved
                    }
                }

                if (displayName.isBlank()) {
                    displayName = phoneNumber.ifBlank { stem }
                }

                val isVoip = voipPrefixes.any {
                    displayName.startsWith(it, ignoreCase = true) || stem.startsWith(it, ignoreCase = true)
                }

                val modifiedDate = Date(file.lastModified())

                CallRecordingItem(
                    file = file,
                    displayName = displayName,
                    phoneNumber = phoneNumber,
                    dateLabel = dateFmt.format(modifiedDate),
                    timeLabel = timeFmt.format(modifiedDate),
                    dayKey = dayKeyFmt.format(modifiedDate),
                    dayShortLabel = dayShortFmt.format(modifiedDate),
                    dayFullLabel = dayFullFmt.format(modifiedDate),
                    durationMs = duration,
                    lastModified = file.lastModified(),
                    sizeBytes = file.length(),
                    isVoip = isVoip,
                    isCallLogLinked = isCallLogLinked
                )
            }
    }

    private fun extractDurationMs(file: File): Long {
        if (file.extension.equals("wav", ignoreCase = true)) {
            val wavMs = extractWavDurationMs(file)
            if (wavMs > 0L) return wavMs
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun extractWavDurationMs(file: File): Long {
        return try {
            java.io.RandomAccessFile(file, "r").use { raf ->
                val header = ByteArray(44)
                if (raf.read(header) < 44) return 0L
                fun leInt(off: Int): Int =
                    (header[off].toInt() and 0xFF) or
                        ((header[off + 1].toInt() and 0xFF) shl 8) or
                        ((header[off + 2].toInt() and 0xFF) shl 16) or
                        ((header[off + 3].toInt() and 0xFF) shl 24)
                val byteRate = leInt(28)
                val dataSize = leInt(40)
                if (byteRate > 0 && dataSize > 0) {
                    dataSize * 1000L / byteRate
                } else {
                    0L
                }
            }
        } catch (_: Throwable) {
            0L
        }
    }

    fun formatDuration(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val min = totalSec / 60
        val sec = totalSec % 60
        return String.format(Locale.US, "%02d:%02d", min, sec)
    }

    fun formatSize(bytes: Long): String {
        return if (bytes >= 1024 * 1024) {
            String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        } else {
            "${(bytes / 1024).coerceAtLeast(1)} KB"
        }
    }
}
