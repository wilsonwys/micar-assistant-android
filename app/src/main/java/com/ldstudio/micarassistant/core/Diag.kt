package com.ldstudio.micarassistant.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 轻量诊断日志：只记录请求结果、字段长度与脱敏摘要，不写完整 token。
 * 用于真机排查登录/同步问题，可在登录页与设置页查看、复制。
 */
object Diag {
    private const val MAX_LINES = 200
    private const val MAX_LINE_LEN = 600
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val buffer = ArrayList<String>()
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    @Synchronized
    fun log(tag: String, message: String) {
        val line = "${fmt.format(Date())} [$tag] ${sanitize(message)}"
        buffer.add(line)
        while (buffer.size > MAX_LINES) buffer.removeAt(0)
        _lines.value = buffer.toList()
    }

    @Synchronized
    fun clear() {
        buffer.clear()
        _lines.value = emptyList()
    }

    fun text(): String = _lines.value.joinToString("\n")

    /** 字段摘要：前缀 + 长度，避免泄露完整值 */
    fun brief(v: String?): String =
        if (v.isNullOrEmpty()) "空" else "${v.take(4)}…(${v.length})"

    fun summarize(map: Map<String, String>): String =
        if (map.isEmpty()) "{}" else map.entries.joinToString(", ") { "${it.key}=(${it.value.length})" }

    /** 脱敏：去掉 token 类超长串与 cookie 值，只保留长度信息，便于安全地截图/复制 */
    fun sanitize(raw: String): String {
        var s = raw.replace(
            Regex("(?i)(serviceToken|passToken|cUserId|ssecurity|nonce|ticket|clientSign)=([^;&\\s,\"']+)")
        ) { m ->
            val v = m.groupValues[2]
            "${m.groupValues[1]}=<${v.length}>"
        }
        s = s.replace(Regex("[A-Za-z0-9_\\-+/=]{48,}")) { m -> "<${m.value.length}字符>" }
        s = s.replace(Regex("[\\r\\n\\t]+"), " ")
        return if (s.length > MAX_LINE_LEN) s.take(MAX_LINE_LEN) + "…" else s
    }
}
