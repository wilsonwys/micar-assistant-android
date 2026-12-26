package com.ldstudio.micarassistant.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 本地持久化诊断日志：按天落盘到应用私有目录 `diag/logs/diag-yyyy-MM-dd.log`。
 * - 仅保留最近 [retentionDays] 天（默认 3 天）；
 * - 单日文件超过 [maxDayBytes] 时轮转为 `diag-yyyy-MM-dd-prev.log`，只保留同一日最多两份；
 * - 整个目录总大小超过 [maxTotalBytes] 时从最旧文件开始删除；
 * - 所有读写异常静默忽略，绝不影响主流程。
 */
class RollingLogStore(
    private val dir: java.io.File,
    private val retentionDays: Int = Constants.DIAG_RETENTION_DAYS,
    private val maxDayBytes: Int = Constants.DIAG_MAX_DAY_BYTES,
    private val maxTotalBytes: Long = Constants.DIAG_MAX_TOTAL_BYTES,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()
    private val timeZone = java.util.TimeZone.getTimeZone("Asia/Shanghai")
    private val dayFmt = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = this@RollingLogStore.timeZone }
    }
    private var lastPruneDay = ""

    private val fileRegex = Regex("^diag-(\\d{4}-\\d{2}-\\d{2})(-prev)?\\.log$")

    private fun dayKey(now: Long): String = dayFmt.get()!!.format(Date(now))

    private fun cutoffDay(now: Long): String {
        val cal = java.util.Calendar.getInstance(timeZone)
        cal.timeInMillis = now
        cal.add(java.util.Calendar.DAY_OF_YEAR, -(retentionDays.coerceAtLeast(1) - 1))
        return dayFmt.get()!!.format(cal.time)
    }

    private data class LogFile(val file: java.io.File, val day: String, val prev: Boolean)

    private fun listLogFiles(): List<LogFile> =
        dir.listFiles().orEmpty().mapNotNull { f ->
            if (!f.isFile) return@mapNotNull null
            val m = fileRegex.matchEntire(f.name) ?: return@mapNotNull null
            LogFile(f, m.groupValues[1], m.groupValues[2].isNotEmpty())
        }

    /** 清理超期与超总量的日志文件；可安全重复调用 */
    fun prune(now: Long = nowMs()) = synchronized(lock) {
        if (!dir.exists()) return@synchronized
        val cutoff = cutoffDay(now)
        val files = listLogFiles()
        // 1) 删除早于保留窗口的整天文件
        files.filter { it.day < cutoff }.forEach { runCatching { it.file.delete() } }
        // 2) 总大小超限时从最旧日期（同一天先删旧分段）开始删除
        val remaining = listLogFiles().sortedWith(compareBy<LogFile>({ it.day }, { !it.prev }))
        var total = remaining.sumOf { it.file.length() }
        for (f in remaining) {
            if (total <= maxTotalBytes) break
            val len = f.file.length()
            if (runCatching { f.file.delete() }.getOrDefault(false)) total -= len
        }
        lastPruneDay = dayKey(now)
    }

    /** 追加一行（或一段）日志；超单日上限时自动轮转，旧分段被覆盖 */
    fun append(text: String, now: Long = nowMs()) = synchronized(lock) {
        if (text.isBlank()) return@synchronized
        val day = dayKey(now)
        if (day != lastPruneDay) {
            runCatching { prune(now) }
        }
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val line = text.take(4000) + "\n"
            val bytes = line.toByteArray(Charsets.UTF_8)
            val base = java.io.File(dir, "diag-$day.log")
            val prev = java.io.File(dir, "diag-$day-prev.log")
            if (base.exists() && base.length() + bytes.size > maxDayBytes) {
                if (prev.exists()) prev.delete()
                base.renameTo(prev)
            }
            val target = if (base.exists() && base.length() + bytes.size > maxDayBytes) prev else base
            java.io.FileOutputStream(target, true).use { out ->
                out.write(bytes)
                out.flush()
            }
            // 单条日志本身超过日上限时不再保留，防止无限增长
            if (target.length() > maxDayBytes * 2L) {
                runCatching { target.delete() }
            }
        }
    }

    data class ExportedLog(val name: String, val content: String, val truncated: Boolean, val bytes: Long)

    /** 导出最近若干日志文件（最新的在前），每个文件最多保留尾部 [maxCharsPerFile] 字符 */
    fun exportResults(maxFiles: Int, maxCharsPerFile: Int, now: Long = nowMs()): List<ExportedLog> = synchronized(lock) {
        runCatching { prune(now) }
        val files = listLogFiles()
            .sortedWith(compareByDescending<LogFile> { it.day }.thenBy { it.prev })
            .take(maxFiles.coerceAtLeast(0))
        files.mapNotNull { lf ->
            runCatching {
                val text = lf.file.readText(Charsets.UTF_8)
                val trimmed = text.length > maxCharsPerFile
                ExportedLog(
                    name = lf.file.name,
                    content = if (trimmed) text.takeLast(maxCharsPerFile) else text,
                    truncated = trimmed,
                    bytes = lf.file.length()
                )
            }.getOrNull()
        }
    }

    /** 日志保留统计：供调试包与界面说明使用 */
    fun statsText(now: Long = nowMs()): String = synchronized(lock) {
        runCatching { prune(now) }
        val files = listLogFiles().sortedWith(compareByDescending<LogFile> { it.day }.thenBy { it.prev })
        val total = files.sumOf { it.file.length() }
        buildString {
            appendLine("本地日志目录: diag/logs（仅应用私有目录）")
            appendLine("保留策略: 最近 $retentionDays 天 / 单日上限 ${maxDayBytes / 1024} KB / 总量上限 ${maxTotalBytes / 1024} KB")
            appendLine("当前文件: ${files.size} 个 / 共 ${total / 1024} KB")
            files.forEach { lf ->
                val time = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).apply { timeZone = this@RollingLogStore.timeZone }
                    .format(Date(lf.file.lastModified()))
                appendLine("- ${lf.file.name} (${lf.file.length() / 1024} KB, 更新于 $time)")
            }
            if (files.isEmpty()) appendLine("- 暂无本地日志文件")
        }.trimEnd()
    }

    /** 清空全部本地日志文件（保留目录） */
    fun clear() = synchronized(lock) {
        runCatching {
            listLogFiles().forEach { runCatching { it.file.delete() } }
        }
        lastPruneDay = ""
    }
}

/** 应用级持久化日志入口：由 MicarApp 启动时初始化，未初始化时静默丢弃（便于 JVM 单测） */
object DiagLogFiles {
    @Volatile
    private var store: RollingLogStore? = null

    fun init(dir: java.io.File, nowMs: () -> Long = { System.currentTimeMillis() }) {
        val s = RollingLogStore(dir, nowMs = nowMs)
        store = s
        runCatching { s.prune(nowMs()) }
    }

    fun append(text: String) {
        val s = store ?: return
        runCatching { s.append(text) }
    }

    fun exportResults(maxFiles: Int = Constants.DEBUG_ZIP_LOG_MAX_FILES, maxCharsPerFile: Int = Constants.DEBUG_ZIP_LOG_MAX_CHARS_PER_FILE): List<RollingLogStore.ExportedLog> =
        runCatching { store?.exportResults(maxFiles, maxCharsPerFile).orEmpty() }.getOrDefault(emptyList())

    fun statsText(now: Long = System.currentTimeMillis()): String =
        runCatching { store?.statsText(now) }.getOrNull() ?: "本地日志存储尚未初始化（仅保留内存日志）"

    fun clear() {
        runCatching { store?.clear() }
    }

    fun isInitialized(): Boolean = store != null

    internal fun resetForTest() {
        store = null
    }
}
