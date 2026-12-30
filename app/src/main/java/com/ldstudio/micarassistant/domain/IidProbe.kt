package com.ldstudio.micarassistant.domain

/** 单条 iid 探测结果 */
data class IidProbeItem(
    val iid: String,
    val value: String,
    val timestamp: Long? = null,
    /** 是否属于 App 已接入的刷新 iid 列表 */
    val known: Boolean = false
) {
    val hasValue: Boolean get() = value.isNotBlank() && value != "null"
}

/** 原始记录浏览器里 iid 探测面板的状态 */
data class IidProbeState(
    val loading: Boolean = false,
    val expression: String = "",
    val requested: List<String> = emptyList(),
    val items: List<IidProbeItem> = emptyList(),
    val error: String? = null,
    val rawJson: String = ""
)

/**
 * iid 探测表达式解析与快捷构造器。
 * 支持逗号 / 空格 / 换行分隔的单个 iid 与范围：
 * - `13.1.8-13.1.10` 按最后一段递增（13.1.8、13.1.9、13.1.10）
 * - `13.1.1-20` 等价于 `13.1.1-13.1.20`
 * 结果去重保序，并限制在 [MAX_IIDS] 条以内，避免一次请求过多 iid。
 */
object IidProbe {
    const val MAX_IIDS = 80
    private val IID_REGEX = Regex("^\\d+(?:\\.\\d+){2,}$")

    /** 快捷构造器：常用分段范围，便于一键填入探测 */
    val PRESETS: List<Pair<String, String>> = listOf(
        "定位" to "13.1.8-13.1.10",
        "车速与里程" to "13.2.1,13.3.1,13.6.1",
        "电量续航" to "4.4.1-4.4.20",
        "空调座舱" to "7.1.1-7.1.10,7.2.1-7.2.10,7.7.1-7.7.20",
        "胎压" to "9.1.1,9.2.1,9.3.1,9.4.1,9.5.1",
        "远程定时" to "17.1.1-17.1.10"
    )

    fun parse(expression: String): List<String> {
        val out = LinkedHashSet<String>()
        val tokens = expression.split(',', '，', ' ', '\n', '\t', ';', '；').map { it.trim() }.filter { it.isNotEmpty() }
        for (token in tokens) {
            if (out.size >= MAX_IIDS) break
            val range = token.split('-', '~').map { it.trim() }
            if (range.size == 2 && range[0].isNotEmpty() && range[1].isNotEmpty()) {
                expandRange(range[0], range[1], out)
            } else if (IID_REGEX.matches(token)) {
                out.add(token)
            }
        }
        return out.take(MAX_IIDS)
    }

    private fun expandRange(start: String, end: String, out: MutableSet<String>) {
        if (!IID_REGEX.matches(start)) return
        val parts = start.split('.')
        val last = parts.last().toIntOrNull() ?: return
        val endLast = if (end.contains('.')) {
            val ep = end.split('.')
            if (ep.size != parts.size || ep.dropLast(1) != parts.dropLast(1)) return
            ep.last().toIntOrNull() ?: return
        } else {
            end.toIntOrNull() ?: return
        }
        if (endLast < last) return
        val span = (endLast - last).coerceAtMost(MAX_IIDS)
        val prefix = parts.dropLast(1).joinToString(".")
        for (i in last..(last + span)) {
            if (out.size >= MAX_IIDS) break
            out.add("$prefix.$i")
        }
    }
}
