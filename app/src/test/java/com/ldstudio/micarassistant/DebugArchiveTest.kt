package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.BackupArchive
import com.ldstudio.micarassistant.core.DebugArchive
import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.data.settings.UserSettings
import com.ldstudio.micarassistant.data.sync.SyncCursor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class DebugArchiveTest {
    @Test
    fun scrubMasksSensitiveValuesButKeepsStructure() {
        val raw = buildString {
            appendLine("serviceToken=abcdef123456 passToken=zyxwvu987654")
            appendLine("车牌 皖A12345 与 沪AD12345，手机 13812345678，身份证 340104199001011234")
            appendLine("token=" + "A".repeat(60))
            appendLine("""{"carPlate":"皖A12345","address":"安徽省合肥市蜀山区长江西路","lat":31.8206,"lng":117.2272,"totalMileage":12345}""")
            appendLine("plate = 皖A12345")
            appendLine("totalMileage = 12345")
            appendLine("line2")
        }
        val out = DebugArchive.scrub(raw)
        assertFalse(out.contains("皖A12345"))
        assertFalse(out.contains("沪AD12345"))
        assertFalse(out.contains("13812345678"))
        assertFalse(out.contains("340104199001011234"))
        assertFalse(out.contains("abcdef123456"))
        assertFalse(out.contains("安徽省合肥市蜀山区长江西路"))
        assertFalse(out.contains("31.8206"))
        assertFalse(out.contains("A".repeat(50)))
        assertTrue(out.contains("皖A******"))
        assertTrue(out.contains("沪A******"))
        assertTrue(out.contains("1** **** ****"))
        assertTrue(out.contains("serviceToken=<12>"))
        assertTrue(out.contains("passToken=<12>"))
        assertTrue(out.contains("token=<60>"))
        assertTrue(out.contains("\"carPlate\":\"****\""))
        assertTrue(out.contains("\"address\":\"****\""))
        assertTrue(out.contains("\"lat\":\"****\""))
        assertTrue(out.contains("\"lng\":\"****\""))
        // 非敏感数值与多行结构保留
        assertTrue(out.contains("\"totalMileage\":12345"))
        assertTrue(out.contains("totalMileage = 12345"))
        assertTrue(out.contains("plate = ****"))
        assertTrue(out.lines().size >= 7)
    }

    @Test
    fun packWritesZipWithScrubbedEntries() {
        val files = linkedMapOf(
            "README.txt" to "debug bundle",
            "debug-report.txt" to "版本 v1.0.33\nserviceToken=abcdef123456\n车牌 皖A12345",
            "logs/diag-2026-12-27.log" to "12:00:00 [ICCC] 业务错误 token=abcdef123456\n",
            "errors.txt" to "异常: boom\nphone=13812345678"
        )
        val packed = DebugArchive.pack(files)
        assertTrue(BackupArchive.isZip(packed))
        val entries = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(packed)).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                entries[e.name] = zis.readBytes().toString(Charsets.UTF_8)
                zis.closeEntry()
            }
        }
        assertEquals(files.keys.toList(), entries.keys.toList())
        assertTrue(entries.getValue("logs/diag-2026-12-27.log").contains("业务错误"))
        assertFalse(entries.getValue("logs/diag-2026-12-27.log").contains("abcdef123456"))
        val report = entries.getValue("debug-report.txt")
        assertTrue(report.contains("serviceToken=<12>"))
        assertTrue(report.contains("皖A******"))
        assertFalse(report.contains("abcdef123456"))
        assertFalse(report.contains("皖A12345"))
        val errors = entries.getValue("errors.txt")
        assertFalse(errors.contains("13812345678"))
        assertTrue(errors.contains("boom"))
    }

    @Test
    fun settingsAndCursorSummariesMaskIdentifiers() {
        val settings = UserSettings(
            theme = "dark",
            mapProvider = "amap",
            amapKey = "abcdef1234567890",
            privacyMode = true,
            selectedVid = "vid_1234567890",
            loginDeviceId = "an_1234567890",
            loginEui = "eui-secret-value",
            lastLoginDeviceId = "an_abcdefghij"
        )
        val text = DebugArchive.settingsText(settings)
        assertTrue(text.contains("主题: dark"))
        assertTrue(text.contains("高德 Key: 已配置(16) 前缀=abcd…"))
        assertTrue(text.contains("隐私模式: true"))
        assertTrue(text.contains("vid_…(14)"))
        assertTrue(text.contains("an_1…(13)"))
        assertTrue(text.contains("手动 EUI: 已配置(16)"))
        assertFalse(text.contains("abcdef1234567890"))
        assertFalse(text.contains("eui-secret-value"))

        val cursor = SyncCursor(
            phase = "details",
            records = 655,
            pendingTrips = listOf("trip_1234567890", "trip_0987654321"),
            emptyDays = listOf("2026-12-01"),
            tripAttempts = mapOf("trip_1234567890" to 2),
            tripRetryAt = mapOf("trip_0987654321" to 1_700_000_000_000L),
            lastError = "接口繁忙"
        )
        val ctext = DebugArchive.cursorText(cursor)
        assertTrue(ctext.contains("阶段: details"))
        assertTrue(ctext.contains("已归档记录: 655"))
        assertTrue(ctext.contains("待补行程: 2 条"))
        assertTrue(ctext.contains("退避重试: 1 条"))
        assertFalse(ctext.contains("冷却跳过"))
        assertTrue(ctext.contains("2026-12-01"))
        assertTrue(ctext.contains("接口繁忙"))
        assertFalse(ctext.contains("trip_1234567890"))
    }

    @Test
    fun fileNameAndReadme() {
        assertEquals("micar-debug-20261227-005055.zip", DebugArchive.fileName("20261227-005055"))
        val readme = DebugArchive.readme("2026-12-27 00:50:55", listOf("debug-report.txt", "errors.txt"))
        assertTrue(readme.contains("2026-12-27 00:50:55"))
        assertTrue(readme.contains("debug-report.txt"))
        assertTrue(readme.contains("errors.txt"))
        assertTrue(readme.contains("已自动脱敏"))
    }

    @Test
    fun diagRecordsAndClearsErrors() {
        Diag.clear()
        try {
            Diag.error("TEST", "功能报错 token=abcdef123456", IllegalStateException("boom"))
            assertTrue(Diag.text().contains("异常：功能报错"))
            assertFalse(Diag.text().contains("abcdef123456"))
            val errors = Diag.errors.value
            assertEquals(1, errors.size)
            assertEquals("TEST", errors[0].tag)
            assertEquals("java.lang.IllegalStateException", errors[0].throwable)
            val text = Diag.errorsText()
            assertTrue(text.contains("boom"))
            assertTrue(text.contains("IllegalStateException"))
            assertFalse(text.contains("abcdef123456"))
        } finally {
            Diag.clear()
        }
        assertEquals(0, Diag.errors.value.size)
        assertEquals("暂无异常记录", Diag.errorsText())
    }
}
