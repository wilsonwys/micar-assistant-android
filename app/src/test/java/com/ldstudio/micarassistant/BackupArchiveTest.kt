package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.BackupArchive
import com.ldstudio.micarassistant.core.BackupFormatException
import com.ldstudio.micarassistant.core.BackupPasswordRequiredException
import com.ldstudio.micarassistant.core.BackupWrongPasswordException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupArchiveTest {
    private val json = """{"records":[{"source":"car_list","biz_key":"1","raw_json":"{\"a\":1}"}]}"""

    @Test
    fun plainZipRoundTrip() {
        val packed = BackupArchive.pack(json)
        assertTrue(BackupArchive.isZip(packed))
        assertTrue(packed.size > 4)
        assertEquals(json, BackupArchive.unpack(packed))
        assertEquals(json, BackupArchive.unpack(packed, ""))
    }

    @Test
    fun encryptedZipRequiresCorrectPassword() {
        val packed = BackupArchive.pack(json, "micar-2026")
        assertTrue(BackupArchive.isZip(packed))
        assertTrue(runCatching { BackupArchive.unpack(packed) }.exceptionOrNull() is BackupPasswordRequiredException)
        assertTrue(runCatching { BackupArchive.unpack(packed, "  ") }.exceptionOrNull() is BackupPasswordRequiredException)
        assertTrue(runCatching { BackupArchive.unpack(packed, "wrong") }.exceptionOrNull() is BackupWrongPasswordException)
        assertEquals(json, BackupArchive.unpack(packed, "micar-2026"))
    }

    @Test
    fun legacyJsonPassThrough() {
        assertFalse(BackupArchive.isZip(json.toByteArray()))
        assertEquals(json, BackupArchive.unpack(json.toByteArray()))
        assertEquals(json, BackupArchive.unpack(json.toByteArray(), "ignored"))
    }

    @Test
    fun invalidInputsAreRejected() {
        assertTrue(runCatching { BackupArchive.unpack(ByteArray(0)) }.exceptionOrNull() is BackupFormatException)
        // PK 头但内容非完整 zip
        assertTrue(runCatching { BackupArchive.unpack(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00)) }.exceptionOrNull() is BackupFormatException)
    }
}
