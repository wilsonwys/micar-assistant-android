package com.ldstudio.micarassistant.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 诊断日志中的一条异常摘要（堆栈已脱敏并限制长度） */
data class DiagError(
    val time: Long,
    val clock: String,
    val tag: String,
    val message: String,
    val throwable: String,
    val detail: String
)

/**
 * 轻量诊断日志：只记录请求结果、字段长度与脱敏摘要，不写完整 token。
 * 用于真机排查登录/同步问题，可在登录页与设置页查看、复制，或随调试 ZIP 导出。
 * 内存保留最近 200 条；初始化后同时按天写入应用私有目录（仅保留最近 3 天、有容量上限）。
 * 另外单独保留最近若干条异常（含脱敏堆栈），便于遇到功能报错时一并导出排查。
 */
object Diag {
    private const val MAX_LINES = 200
    private const val MAX_LINE_LEN = 600
    private const val MAX_ERRORS = 30
    private const val MAX_ERROR_DETAIL_LEN = 6000
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val buffer = ArrayList<String>()
    private val errorBuffer = ArrayDeque<DiagError>()
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()
    private val _errors = MutableStateFlow<List<DiagError>>(emptyList())
    val errors: StateFlow<List<DiagError>> = _errors.asStateFlow()

    /** 由 Application 启动时调用，启用按天持久化的本地诊断日志（保留最近几天） */
    fun initLogFiles(logDir: java.io.File) {
        DiagLogFiles.init(logDir)
    }

    @Synchronized
    fun log(tag: String, message: String) {
        val line = "${fmt.format(Date())} [$tag] ${sanitize(message)}"
        buffer.add(line)
        while (buffer.size > MAX_LINES) buffer.removeAt(0)
        _lines.value = buffer.toList()
        DiagLogFiles.append(line)
    }

    /** 记录异常：写入日志行，并把脱敏后的异常类名与堆栈保存到独立列表（最多 30 条） */
    @Synchronized
    fun error(tag: String, message: String, throwable: Throwable? = null) {
        val now = System.currentTimeMillis()
        val clock = fmt.format(Date(now))
        val safeMessage = sanitize(message)
        val type = throwable?.javaClass?.name
        val line = buildString {
            append("$clock [$tag] 异常：$safeMessage")
            if (type != null) append(" ($type)")
        }
        buffer.add(line)
        while (buffer.size > MAX_LINES) buffer.removeAt(0)
        _lines.value = buffer.toList()

        val detail = throwable?.let { sanitizeDetail(it.stackTraceToString(), it.message) }.orEmpty()
        errorBuffer.addLast(
            DiagError(
                time = now,
                clock = clock,
                tag = tag,
                message = safeMessage,
                throwable = type.orEmpty(),
                detail = detail
            )
        )
        while (errorBuffer.size > MAX_ERRORS) errorBuffer.removeFirst()
        _errors.value = errorBuffer.toList()
        DiagLogFiles.append("$clock [$tag] 异常：$safeMessage${if (type != null) " ($type)" else ""}")
        if (detail.isNotBlank()) {
            DiagLogFiles.append("$clock [$tag] 异常堆栈:\n${detail.take(1800)}")
        }
    }

    @Synchronized
    fun clear() {
        buffer.clear()
        _lines.value = emptyList()
        errorBuffer.clear()
        _errors.value = emptyList()
        DiagLogFiles.clear()
    }

    fun text(): String = _lines.value.joinToString("\n")

    /** 最近异常列表的文本形式（供调试 ZIP 导出） */
    fun errorsText(): String {
        val list = _errors.value
        if (list.isEmpty()) return "暂无异常记录"
        val fullFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        return list.joinToString("\n\n") { e ->
            val sb = StringBuilder()
            sb.appendLine("[${fullFmt.format(Date(e.time))}] [${e.tag}] ${e.message}")
            if (e.throwable.isNotBlank()) sb.appendLine("类型: ${e.throwable}")
            if (e.detail.isNotBlank()) sb.append(e.detail.trimEnd())
            sb.toString().trimEnd() + "\n" + "-".repeat(48)
        }
    }

    /** 字段摘要：前缀 + 长度，避免泄露完整值 */
    fun brief(v: String?): String =
        if (v.isNullOrEmpty()) "空" else "${v.take(4)}…(${v.length})"

    fun summarize(map: Map<String, String>): String =
        if (map.isEmpty()) "{}" else map.entries.joinToString(", ") { "${it.key}=(${it.value.length})" }

    /** 脱敏：去掉 token 类超长串与 cookie 值，只保留长度信息，便于安全地截图/复制 */
    fun sanitize(raw: String): String {
        var s = raw.replace(
            Regex("(?i)(serviceToken|passToken|cUserId|ssecurity|nonce|ticket|clientSign|token|authorization|cookie)=([^;&\\s,\"']+)")
        ) { m ->
            val v = m.groupValues[2]
            "${m.groupValues[1]}=<${v.length}>"
        }
        s = s.replace(Regex("[A-Za-z0-9_\\-+/=]{48,}")) { m -> "<${m.value.length}字符>" }
        s = s.replace(Regex("[\\r\\n\\t]+"), " ")
        return if (s.length > MAX_LINE_LEN) s.take(MAX_LINE_LEN) + "…" else s
    }

    /** 堆栈脱敏：保留换行结构，逐个敏感模式替换后截断长度 */
    private fun sanitizeDetail(stack: String, message: String?): String {
        var s = stack
        if (!message.isNullOrBlank()) {
            s = s.replace(message, sanitize(message))
        }
        s = s.replace(
            Regex("(?i)(serviceToken|passToken|cUserId|ssecurity|nonce|ticket|clientSign|token|authorization|cookie)=([^;&\\s,\"']+)")
        ) { m -> "${m.groupValues[1]}=<${m.groupValues[2].length}>" }
        s = s.replace(Regex("[A-Za-z0-9_\\-+/=]{48,}")) { m -> "<${m.value.length}字符>" }
        s = s.replace(Regex("\\r\\n?"), "\n")
        return if (s.length > MAX_ERROR_DETAIL_LEN) s.take(MAX_ERROR_DETAIL_LEN) + "\n…（已截断）" else s
    }
}
