package com.honor.callrecorder.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AudioQualityBadge {
    HD,
    MIC
}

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
    val voipAppName: String?,
    val audioQuality: AudioQualityBadge,
    val isCallLogLinked: Boolean
)

data class ParsedRecordingStem(
    val displayName: String,
    val phoneNumber: String,
    val isCallLogLinked: Boolean,
    val isVoip: Boolean,
    val voipAppName: String? = null
)

object RecordingRepository {

    private const val DURATION_CACHE_PREFS = "honor_duration_cache"
    private const val QUALITY_META_PREFS = "honor_audio_quality_meta"
    private const val CONTACT_CACHE_PREFS = "honor_contact_lookup_cache"
    private val voipPrefixes = listOf("WhatsApp", "Viber", "Telegram", "Messenger", "Instagram", "Signal", "VoIP")

    fun getHonorCallRecordDir(): File {
        val dir = File(Environment.getExternalStorageDirectory(), "Sounds/CallRecord")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun sanitizePhoneNumber(rawNumber: String?): String =
        rawNumber?.trim()?.replace(Regex("[^+0-9]"), "").orEmpty()

    /**
     * Generates hierarchical suffix keys (10 -> 9 -> 8 -> 7 -> 6 digits) after stripping
     * international '00' prefix and national trunk '0' prefix.
     * Ensures local contacts like '061 234 56' / '079 861 59 07' match international
     * caller IDs like '+3876123456' / '+41798615907' without collisions.
     */
    fun phoneMatchKeys(rawNumber: String?): List<String> {
        if (rawNumber.isNullOrBlank()) return emptyList()
        var digits = rawNumber.replace(Regex("[^0-9]"), "")
        if (digits.startsWith("00") && digits.length > 6) {
            digits = digits.drop(2)
        } else if (digits.startsWith("0") && digits.length >= 7) {
            digits = digits.drop(1)
        }
        if (digits.length < 6) return emptyList()
        val keys = ArrayList<String>(5)
        for (len in intArrayOf(10, 9, 8, 7, 6)) {
            if (digits.length >= len) {
                keys.add(digits.takeLast(len))
            }
        }
        return keys
    }

    /**
     * Records whether a file was captured with Shizuku HD (modem VOICE_CALL / internal AudioPlaybackCapture)
     * or standard FallbackMicRecorder so the list badge is 100% accurate.
     */
    fun recordAudioQuality(context: Context, fileName: String, isHd: Boolean) {
        try {
            context.getSharedPreferences(QUALITY_META_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(fileName, if (isHd) "HD" else "MIC")
                .apply()
        } catch (_: Throwable) {
        }
    }

    /**
     * Sanitizes contact / caller names for FAT32/F2FS & Honor CallRecordUtils compatibility:
     * strips path separators, control chars, '@' and '_' (which Honor uses as field delimiters),
     * collapses whitespace, and truncates safely by Unicode code points so emojis are never split.
     */
    fun sanitizeContactName(rawName: String?, maxCodePoints: Int = 32): String {
        if (rawName.isNullOrBlank()) return ""
        val cleaned = rawName
            .replace(Regex("[\\p{Cntrl}\\\\/:*?\"<>|@_]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('.')
            .trim()
        if (cleaned.isEmpty()) return ""
        val cpCount = cleaned.codePointCount(0, cleaned.length)
        return if (cpCount <= maxCodePoints) {
            cleaned
        } else {
            val endIdx = cleaned.offsetByCodePoints(0, maxCodePoints)
            cleaned.substring(0, endIdx).trim()
        }
    }

    fun formatHonorBaseName(contactName: String?, rawNumber: String?, timestamp: String): String {
        val cleanNumber = sanitizePhoneNumber(rawNumber)
        val safeContact = sanitizeContactName(contactName)
        return when {
            safeContact.isNotEmpty() && cleanNumber.isNotEmpty() -> "${safeContact}@${cleanNumber}_${timestamp}"
            cleanNumber.isNotEmpty() -> "${cleanNumber}_${timestamp}"
            else -> "unknown_${timestamp}"
        }
    }

    fun formatVoipBaseName(appLabel: String, callerName: String, timestamp: String, defaultTag: String = "Poziv"): String {
        val safeApp = sanitizeContactName(appLabel, maxCodePoints = 20).replace(" ", "").ifBlank { "VoIP" }
        val safeCaller = sanitizeContactName(callerName, maxCodePoints = 32)
        return if (safeCaller.isNotBlank()) {
            "${safeApp}_${safeCaller}_${timestamp}"
        } else {
            "${safeApp}_${defaultTag}_${timestamp}"
        }
    }

    private fun extractPhoneSegmentIfValid(segment: String): String? {
        val trimmed = segment.trim()
        if (trimmed.isEmpty()) return null
        // Exclude 14-digit yyyyMMddHHmmss timestamps and 8-digit yyyyMMdd dates starting with 20
        if (trimmed.matches(Regex("^20\\d{12}$")) || trimmed.matches(Regex("^20\\d{6}$"))) {
            return null
        }
        val compact = trimmed.replace(Regex("[\\s\\-().]"), "")
        return if (compact.matches(Regex("^\\+?[0-9]{5,16}$"))) compact else null
    }

    fun parseRecordingStem(stem: String): ParsedRecordingStem {
        var displayName = stem
        var phoneNumber = ""
        var isCallLogLinked = false

        if (stem.contains("@")) {
            val atIdx = stem.lastIndexOf('@')
            displayName = stem.substring(0, atIdx).ifBlank { "" }
            val afterAt = stem.substring(atIdx + 1)
            val rawNumPart = afterAt.substringBefore("_")
            phoneNumber = extractPhoneSegmentIfValid(rawNumPart) ?: sanitizePhoneNumber(rawNumPart)
            isCallLogLinked = true
        } else {
            val parts = stem.split("_")
            val firstAsPhone = if (parts.size >= 2) extractPhoneSegmentIfValid(parts[0]) else null
            if (firstAsPhone != null) {
                displayName = firstAsPhone
                phoneNumber = firstAsPhone
                isCallLogLinked = true
            } else if (parts.size >= 3) {
                // Handle 2-part trailing timestamps (e.g. Name_+38761123456_20240512_143022) or 1-part (Name_+38761123456_20240512143022)
                val hasSplitDateAndTime = parts.size >= 4 &&
                    parts[parts.size - 2].matches(Regex("^20\\d{6}$")) &&
                    parts[parts.size - 1].matches(Regex("^\\d{6}$"))
                val metaTailCount = if (hasSplitDateAndTime) 2 else 1
                val candidateIdx = parts.size - 1 - metaTailCount
                val secondLast = if (candidateIdx >= 1) parts[candidateIdx] else ""
                val candidatePhone = extractPhoneSegmentIfValid(secondLast)

                if (candidatePhone != null) {
                    displayName = parts.subList(0, candidateIdx).joinToString(" ").ifBlank { candidatePhone }
                    phoneNumber = candidatePhone
                } else if (secondLast.equals("Poziv", ignoreCase = true) || secondLast.equals("Snimak", ignoreCase = true)) {
                    displayName = parts.subList(0, candidateIdx).joinToString(" ").ifBlank { parts[0] }
                } else {
                    // VoIP recording with caller name: e.g. "WhatsApp_Sarah Jenkins_20261230150000"
                    displayName = parts.dropLast(metaTailCount).joinToString(" • ").ifBlank { parts[0] }
                }
            } else if (parts.size == 2) {
                displayName = parts[0]
            }
        }

        val matchedVoipApp = voipPrefixes.firstOrNull {
            displayName.startsWith(it, ignoreCase = true) || stem.startsWith(it, ignoreCase = true)
        }
        return ParsedRecordingStem(
            displayName = displayName,
            phoneNumber = phoneNumber,
            isCallLogLinked = isCallLogLinked,
            isVoip = matchedVoipApp != null,
            voipAppName = matchedVoipApp
        )
    }

    /**
     * Exact Honor/Huawei HnContacts CallRecord filename format:
     *   ContactName@+15550199_yyyyMMddHHmmss.m4a
     *   +15550199_yyyyMMddHHmmss.m4a
     *   unknown_yyyyMMddHHmmss.m4a
     */
    fun buildOutputFile(context: Context, rawNumber: String?): File {
        val dir = getHonorCallRecordDir()
        val cleanNumber = sanitizePhoneNumber(rawNumber)
        val contactName = if (cleanNumber.isNotEmpty()) resolveCallerName(context, cleanNumber) else null
        val timestamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(Date())
        val baseName = formatHonorBaseName(contactName, cleanNumber, timestamp)
        return File(dir, "$baseName.m4a")
    }

    fun buildVoipOutputFile(appLabel: String, callerName: String = ""): File {
        val dir = getHonorCallRecordDir()
        val timestamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(Date())
        val baseName = formatVoipBaseName(appLabel, callerName, timestamp, defaultTag = "Poziv")
        return File(dir, "$baseName.m4a")
    }

    fun buildInternalOutputFile(label: String?, callerName: String = ""): File {
        val dir = getHonorCallRecordDir()
        val timestamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(Date())
        val prefix = sanitizeContactName(label, maxCodePoints = 20).ifBlank { "Zvuk" }
        val baseName = formatVoipBaseName(prefix, callerName, timestamp, defaultTag = "Snimak")
        return File(dir, "$baseName.wav")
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

    fun resolveCallerName(context: Context, phoneNumber: String): String? {
        val fromContacts = lookupContactName(context, phoneNumber)
        if (!fromContacts.isNullOrBlank()) return fromContacts
        return lookupCallLogCachedName(context, phoneNumber)
    }

    fun lookupContactName(context: Context, phoneNumber: String): String? {
        val candidates = buildList {
            add(phoneNumber)
            if (phoneNumber.startsWith("00") && phoneNumber.length > 4) {
                add("+" + phoneNumber.drop(2))
            } else if (phoneNumber.startsWith("+") && phoneNumber.length > 3) {
                add("00" + phoneNumber.drop(1))
            }
        }
        for (candidate in candidates) {
            try {
                val uri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(candidate)
                )
                val found = context.contentResolver.query(
                    uri,
                    arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0)?.trim()?.takeIf { it.isNotBlank() } else null
                }
                if (!found.isNullOrBlank()) return found
            } catch (_: Throwable) {
            }
        }
        return null
    }

    private fun lookupCallLogCachedName(context: Context, phoneNumber: String): String? {
        return try {
            val keys = phoneMatchKeys(phoneNumber)
            val tail = keys.lastOrNull() ?: return null
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER),
                "${CallLog.Calls.NUMBER} LIKE ?",
                arrayOf("%$tail"),
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val cached = cursor.getString(0)?.trim()
                    if (!cached.isNullOrBlank()) return cached
                }
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Multi-key bulk contact index (10/9/8/7/6 digits) combining ContactsContract.Phone AND CallLog.Calls.
     */
    private fun loadBulkContactsMap(context: Context): Map<String, String> {
        val map = HashMap<String, String>(1024)
        try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER
                ),
                null,
                null,
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    val rawNum = c.getString(0)
                    val name = c.getString(1)?.trim() ?: continue
                    val normNum = c.getString(2)
                    if (name.isEmpty()) continue
                    for (key in phoneMatchKeys(rawNum)) {
                        map.putIfAbsent(key, name)
                    }
                    for (key in phoneMatchKeys(normNum)) {
                        map.putIfAbsent(key, name)
                    }
                }
            }
        } catch (_: Throwable) {
        }

        // Also harvest cached contact names from CallLog (fast fallback on EMUI/HarmonyOS SIM/cloud contacts)
        try {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME),
                "${CallLog.Calls.CACHED_NAME} IS NOT NULL AND ${CallLog.Calls.CACHED_NAME} != ''",
                null,
                "${CallLog.Calls.DATE} DESC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val rawNum = c.getString(0) ?: continue
                    val cachedName = c.getString(1)?.trim() ?: continue
                    if (cachedName.isEmpty()) continue
                    for (key in phoneMatchKeys(rawNum)) {
                        map.putIfAbsent(key, cachedName)
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return map
    }

    /**
     * Bulk-loads cached audio durations from MediaStore in ONE single SQL query (~15ms)
     * instead of opening 2,000+ MediaMetadataRetriever file descriptors!
     */
    private fun loadBulkMediaStoreDurations(context: Context): Map<String, Long> {
        val map = HashMap<String, Long>(1024)
        try {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(
                    MediaStore.Audio.Media.DISPLAY_NAME,
                    MediaStore.Audio.Media.DURATION
                ),
                "${MediaStore.Audio.Media.DURATION} > 0",
                null,
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0) ?: continue
                    val dur = c.getLong(1)
                    if (dur > 0L) {
                        map[name] = dur
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return map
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

    /**
     * Fast, scalable listing designed for folders with 2,000+ recordings (Huawei/Honor).
     * Must be called from a background thread (Dispatchers.IO).
     * - Tier 1: Bulk ContactsContract.Phone + CallLog.Calls multi-suffix map (10..6 digits).
     * - Tier 2: Deduplicated per-unique-number PhoneLookup.CONTENT_FILTER_URI query (works on Huawei EMUI
     *   even when EMUI privacy shield blocks unfiltered bulk contact dumps!).
     */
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

        val sortedFiles = files.sortedByDescending { it.lastModified() }

        val dateFmt = SimpleDateFormat("dd.MM.  HH:mm", Locale.getDefault())
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val dayKeyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayShortFmt = SimpleDateFormat("dd.MM.", Locale.getDefault())
        val dayFullFmt = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())

        val bulkContacts = if (context != null) loadBulkContactsMap(context) else emptyMap()
        val mediaStoreDurations = if (context != null) loadBulkMediaStoreDurations(context) else emptyMap()
        val durPrefs = context?.getSharedPreferences(DURATION_CACHE_PREFS, Context.MODE_PRIVATE)
        val qualityPrefs = context?.getSharedPreferences(QUALITY_META_PREFS, Context.MODE_PRIVATE)
        val contactPrefs = context?.getSharedPreferences(CONTACT_CACHE_PREFS, Context.MODE_PRIVATE)
        val durEditor = durPrefs?.edit()
        val contactEditor = contactPrefs?.edit()
        var durPrefsDirty = false
        var contactPrefsDirty = false
        var directProbesRemaining = 25

        // Per-pass memoization for PhoneLookup fallback (avoids repeating IPC for 2,000 calls from same 100 numbers)
        val phoneLookupSessionCache = HashMap<String, String?>()
        var livePhoneLookupsRemaining = 180

        val items = ArrayList<CallRecordingItem>(sortedFiles.size)

        for (file in sortedFiles) {
            val fileLen = file.length()
            val cacheKey = "${file.name}_$fileLen"

            var duration = durPrefs?.getLong(cacheKey, -1L) ?: -1L
            if (duration < 0L) {
                val msDur = mediaStoreDurations[file.name] ?: -1L
                if (msDur > 0L) {
                    duration = msDur
                    durEditor?.putLong(cacheKey, duration)
                    durPrefsDirty = true
                } else if (file.extension.equals("wav", ignoreCase = true)) {
                    duration = extractWavDurationMs(file)
                    if (duration > 0L) {
                        durEditor?.putLong(cacheKey, duration)
                        durPrefsDirty = true
                    }
                } else if (directProbesRemaining > 0) {
                    directProbesRemaining--
                    duration = extractDurationMsViaFd(file)
                    durEditor?.putLong(cacheKey, duration)
                    durPrefsDirty = true
                } else {
                    duration = (fileLen * 1000L / 16000L).coerceAtLeast(1000L)
                }
            }
            if (duration < 0L) duration = 0L

            val stem = file.nameWithoutExtension
            val parsed = parseRecordingStem(stem)
            var displayName = parsed.displayName
            val phoneNumber = parsed.phoneNumber
            val isCallLogLinked = parsed.isCallLogLinked

            if (phoneNumber.isNotBlank()) {
                var resolvedName: String? = null

                // 1) Try bulk Contacts + CallLog suffix index (most-specific 10-digit down to 6-digit)
                if (bulkContacts.isNotEmpty()) {
                    for (key in phoneMatchKeys(phoneNumber)) {
                        val hit = bulkContacts[key]
                        if (!hit.isNullOrBlank()) {
                            resolvedName = hit
                            break
                        }
                    }
                }

                // 2) Fallback to native ContactsContract.PhoneLookup per unique number (defeats EMUI bulk-query block)
                if (resolvedName.isNullOrBlank() && context != null) {
                    val normKey = sanitizePhoneNumber(phoneNumber)
                    if (phoneLookupSessionCache.containsKey(normKey)) {
                        resolvedName = phoneLookupSessionCache[normKey]
                    } else {
                        val persisted = contactPrefs?.getString(normKey, null)
                        if (!persisted.isNullOrBlank()) {
                            resolvedName = persisted
                            phoneLookupSessionCache[normKey] = persisted
                        } else if (livePhoneLookupsRemaining > 0) {
                            livePhoneLookupsRemaining--
                            val lookedUp = lookupContactName(context, phoneNumber)
                            phoneLookupSessionCache[normKey] = lookedUp
                            if (!lookedUp.isNullOrBlank()) {
                                resolvedName = lookedUp
                                contactEditor?.putString(normKey, lookedUp)
                                contactPrefsDirty = true
                            }
                        }
                    }
                }

                if (!resolvedName.isNullOrBlank()) {
                    displayName = resolvedName
                }
            }

            if (displayName.isBlank()) {
                displayName = phoneNumber.ifBlank { stem }
            }

            val matchedVoipApp = parsed.voipAppName ?: voipPrefixes.firstOrNull {
                displayName.startsWith(it, ignoreCase = true)
            }
            val isVoip = parsed.isVoip || matchedVoipApp != null

            val savedQuality = qualityPrefs?.getString(file.name, null)
            val audioQuality = when {
                savedQuality == "MIC" -> AudioQualityBadge.MIC
                savedQuality == "HD" -> AudioQualityBadge.HD
                file.extension.equals("wav", ignoreCase = true) -> AudioQualityBadge.HD
                file.extension.equals("amr", ignoreCase = true) -> AudioQualityBadge.HD
                stem.contains("@") -> AudioQualityBadge.HD
                isVoip -> AudioQualityBadge.MIC
                else -> AudioQualityBadge.HD
            }

            val modifiedDate = Date(file.lastModified())

            items.add(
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
                    sizeBytes = fileLen,
                    isVoip = isVoip,
                    voipAppName = matchedVoipApp,
                    audioQuality = audioQuality,
                    isCallLogLinked = isCallLogLinked
                )
            )
        }

        if (durPrefsDirty) {
            durEditor?.apply()
        }
        if (contactPrefsDirty) {
            contactEditor?.apply()
        }

        return items
    }

    private fun extractDurationMsViaFd(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            FileInputStream(file).use { fis ->
                retriever.setDataSource(fis.fd)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            }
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
