package com.honor.callrecorder

import com.honor.callrecorder.data.RecordingRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingRepositoryTest {

    @Test
    fun `formatHonorBaseName builds native Honor @ Call Log format`() {
        val name = RecordingRepository.formatHonorBaseName(
            contactName = "Alex Morgan",
            rawNumber = "+41 79 555 0142",
            timestamp = "20261230142804"
        )
        assertEquals("Alex Morgan@+41795550142_20261230142804", name)
    }

    @Test
    fun `formatHonorBaseName falls back cleanly without contact or number`() {
        assertEquals(
            "+41795550142_20261230142804",
            RecordingRepository.formatHonorBaseName(null, "+41 (79) 555-0142", "20261230142804")
        )
        assertEquals(
            "unknown_20261230142804",
            RecordingRepository.formatHonorBaseName("Alex", "", "20261230142804")
        )
    }

    @Test
    fun `sanitizeContactName strips path characters delimiters and preserves valid Unicode and emoji`() {
        val dirty = "  Dr. Maja / Ivan : \"Posao\"? <VIP>|test@home_1  "
        val clean = RecordingRepository.sanitizeContactName(dirty, maxCodePoints = 64)
        assertEquals("Dr. Maja Ivan Posao VIP test home 1", clean)
        assertFalse(clean.contains("/"))
        assertFalse(clean.contains(":"))
        assertFalse(clean.contains("?"))
        assertFalse(clean.contains("@"))
        assertFalse(clean.contains("_"))
    }

    @Test
    fun `sanitizeContactName truncates safely by Unicode code points without splitting emoji surrogate pairs`() {
        // 31 ASCII letters followed by a 2-char UTF-16 surrogate pair emoji (🔥 = U+1F525)
        val input = "A".repeat(31) + "\uD83D\uDD25" + "Z"
        val truncated = RecordingRepository.sanitizeContactName(input, maxCodePoints = 32)
        // 31 'A's + full emoji (2 UTF-16 chars) = length 33, 32 code points, zero unpaired surrogates
        assertEquals(32, truncated.codePointCount(0, truncated.length))
        assertTrue(truncated.endsWith("\uD83D\uDD25"))
        for (ch in truncated) {
            // Verify no lone surrogate exists
            if (Character.isHighSurrogate(ch) || Character.isLowSurrogate(ch)) {
                assertTrue(truncated.contains("\uD83D\uDD25"))
            }
        }
    }

    @Test
    fun `parseRecordingStem parses Honor @ Call Log format and VoIP files accurately`() {
        val gsm = RecordingRepository.parseRecordingStem("Alex Morgan@+41795550142_20261230142804")
        assertEquals("Alex Morgan", gsm.displayName)
        assertEquals("+41795550142", gsm.phoneNumber)
        assertTrue(gsm.isCallLogLinked)
        assertFalse(gsm.isVoip)

        val numOnly = RecordingRepository.parseRecordingStem("+41795550142_20261230142804")
        assertEquals("+41795550142", numOnly.displayName)
        assertEquals("+41795550142", numOnly.phoneNumber)
        assertTrue(numOnly.isCallLogLinked)
        assertFalse(numOnly.isVoip)

        val voip = RecordingRepository.parseRecordingStem("WhatsApp_Sarah Jenkins_20261230150000")
        assertEquals("WhatsApp • Sarah Jenkins", voip.displayName)
        assertEquals("", voip.phoneNumber)
        assertFalse(voip.isCallLogLinked)
        assertTrue(voip.isVoip)
        assertEquals("WhatsApp", voip.voipAppName)

        // Huawei split date+time & formatted number with spaces
        val huaweiFormatted = RecordingRepository.parseRecordingStem("+41 79 555 01 42_20261230_150000")
        assertEquals("+41795550142", huaweiFormatted.phoneNumber)
        assertTrue(huaweiFormatted.isCallLogLinked)
    }

    @Test
    fun `phoneMatchKeys aligns local trunk 0 numbers with international + and 00 prefixes`() {
        val intlPlus = RecordingRepository.phoneMatchKeys("+41 79 555 01 42")
        val intlZero = RecordingRepository.phoneMatchKeys("0041795550142")
        val localZero = RecordingRepository.phoneMatchKeys("079 555 01 42")

        assertTrue(intlPlus.contains("795550142"))
        assertTrue(intlZero.contains("795550142"))
        assertEquals("795550142", localZero.first())

        // Short 6-digit national subscriber number (e.g. 033 222 33 vs +387 33 222 33)
        val shortLocal = RecordingRepository.phoneMatchKeys("033 222 33")
        val shortIntl = RecordingRepository.phoneMatchKeys("+3873322233")
        assertTrue(shortLocal.contains("3322233"))
        assertTrue(shortIntl.contains("3322233"))
    }
}
