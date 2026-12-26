package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.core.DiagLogFiles
import com.ldstudio.micarassistant.core.RollingLogStore
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogStoreTest {
    private val dir: File = Files.createTempDirectory("micar-log-test").toFile()

    @After
    fun cleanup() {
        DiagLogFiles.resetForTest()
        runCatching { Diag.clear() }
        runCatching { dir.deleteRecursively() }
    }

    private fun day(s: String): Long =
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
            .apply { timeZone = java.util.TimeZone.getTimeZone("Asia/Shanghai") }
            .parse("$s 12:00:00")!!.time

    @Test
    fun writesDailyFileAndRetainsOnlyRecentDays() {
        val store = RollingLogStore(dir, retentionDays = 3)
        store.append("day10 line", day("2026-12-10"))
        store.append("day11 line", day("2026-12-11"))
        store.append("day12 line", day("2026-12-12"))
        store.append("day13 line", day("2026-12-13"))
        store.append("day14 line", day("2026-12-14"))
        val files = dir.listFiles()!!.map { it.name }.sorted()
        assertEquals(
            listOf("diag-2026-12-12.log", "diag-2026-12-13.log", "diag-2026-12-14.log"),
            files
        )
        val text = File(dir, "diag-2026-12-14.log").readText()
        assertTrue(text.contains("day14 line"))
        assertEquals(3, store.exportResults(10, 1000, day("2026-12-14")).size)
    }

    @Test
    fun rotatesWithinDayAndCapsTotalSize() {
        val store = RollingLogStore(
            dir = dir,
            retentionDays = 3,
            maxDayBytes = 60,
            maxTotalBytes = 120
        )
        val t = day("2026-12-14")
        repeat(12) { i ->
            store.append("line-$i-" + "x".repeat(18), t)
        }
        val names = dir.listFiles()!!.map { it.name }.sorted()
        assertTrue(names.contains("diag-2026-12-14.log"))
        assertTrue(names.contains("diag-2026-12-14-prev.log"))
        val total = dir.listFiles()!!.filter { it.isFile }.sumOf { it.length() }
        assertTrue("total=$total", total <= 240L)
        val combined = dir.listFiles()!!.filter { it.isFile }.joinToString("\n") { it.readText() }
        assertTrue(combined.contains("line-11"))

        // 跨天并超过总量上限时从最旧文件删除
        store.append("old-day", day("2026-12-12"))
        store.append("mid-day", day("2026-12-13"))
        store.append("new-day", day("2026-12-14"))
        store.prune(day("2026-12-14"))
        val remainingTotal = dir.listFiles()!!.filter { it.isFile }.sumOf { it.length() }
        assertTrue("remaining=$remainingTotal", remainingTotal <= 120L)
    }

    @Test
    fun exportTakesNewestFilesAndTail() {
        val store = RollingLogStore(dir, retentionDays = 3)
        store.append("oldest\n" + "a".repeat(100), day("2026-12-12"))
        store.append("middle\n" + "b".repeat(100), day("2026-12-13"))
        store.append("newest-tail", day("2026-12-14"))
        val result = store.exportResults(maxFiles = 2, maxCharsPerFile = 30, now = day("2026-12-14"))
        assertEquals(2, result.size)
        assertEquals("diag-2026-12-14.log", result[0].name)
        assertEquals("diag-2026-12-13.log", result[1].name)
        assertTrue(result[1].truncated)
        assertEquals(30, result[1].content.length)
        assertTrue(result[1].content.trimEnd().all { it == 'b' })
        assertTrue(result[0].content.contains("newest-tail"))
        val stats = store.statsText(day("2026-12-14"))
        assertTrue(stats.contains("保留策略"))
        assertTrue(stats.contains("最近 3 天"))
        assertTrue(stats.contains("当前文件"))
        store.clear()
        assertEquals(0, dir.listFiles()!!.size)
    }

    @Test
    fun diagPersistsLogsAndErrorsThenClears() {
        DiagLogFiles.init(File(dir, "logs"))
        Diag.clear()
        Diag.log("TEST", "本地持久化日志 token=abcdef123456")
        Diag.error("TEST", "功能失败 token=abcdef123456", IllegalStateException("boom"))
        val exported = DiagLogFiles.exportResults()
        assertTrue(exported.isNotEmpty())
        val all = exported.joinToString("\n") { it.content }
        assertTrue(all.contains("本地持久化日志"))
        assertTrue(all.contains("功能失败"))
        assertTrue(all.contains("IllegalStateException"))
        assertFalse(all.contains("abcdef123456"))
        assertTrue(DiagLogFiles.statsText().contains("保留策略"))
        Diag.clear()
        val after = DiagLogFiles.exportResults()
        assertEquals(0, after.size)
    }
}
