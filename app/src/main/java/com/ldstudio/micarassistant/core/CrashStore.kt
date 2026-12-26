package com.ldstudio.micarassistant.core

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 未捕获异常落盘：应用崩溃时把脱敏后的堆栈保存到私有目录，
 * 下次启动后可在调试信息中看到并随调试 ZIP 导出。
 */
object CrashStore {
    private const val DIR = "diag"
    private const val FILE = "last-crash.txt"
    private const val MAX_CHARS = 16_000

    private fun file(context: Context): File = File(File(context.filesDir, DIR), FILE)

    /** 记录崩溃摘要（已脱敏并截断），失败不抛出，避免影响系统崩溃流程 */
    fun record(context: Context, thread: Thread, throwable: Throwable) {
        runCatching {
            val dir = File(context.filesDir, DIR)
            if (!dir.exists()) dir.mkdirs()
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
            val raw = buildString {
                appendLine("时间: $time")
                appendLine("线程: ${thread.name}")
                appendLine("异常: ${throwable.javaClass.name}: ${throwable.message ?: ""}")
                appendLine("--- 堆栈 ---")
                append(throwable.stackTraceToString())
            }
            val text = DebugArchive.scrub(raw).take(MAX_CHARS)
            file(context).writeText(text, Charsets.UTF_8)
        }
    }

    /** 读取上次崩溃记录（不存在或为空返回 null） */
    fun read(context: Context): String? = runCatching {
        val f = file(context)
        if (!f.exists()) null else f.readText(Charsets.UTF_8).takeIf { it.isNotBlank() }
    }.getOrNull()

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}
