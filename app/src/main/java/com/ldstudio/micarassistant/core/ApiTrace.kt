package com.ldstudio.micarassistant.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 一次业务接口调用的追踪记录（已脱敏，最多保留最近若干条） */
data class ApiTraceRecord(
    val time: Long,
    val path: String,
    val outcome: String,
    val durationMs: Long,
    val waitedMs: Long,
    val detail: String
)

data class ApiTraceSnapshot(
    val total: Int,
    val ok: Int,
    val rateLimited: Int,
    val businessErrors: Int,
    val httpErrors: Int,
    val authErrors: Int,
    val otherErrors: Int,
    val retries: Int,
    val lastError: String,
    val lastErrorAt: Long,
    val recent: List<ApiTraceRecord>
)

/**
 * 业务请求追踪：记录每次接口调用/重试的结果、耗时与节流等待，用于调试 ZIP 定位问题。
 * 只保留最近 120 条与计数摘要；敏感内容通过 [Diag.sanitize] 清洗。
 */
object ApiTrace {
    private const val MAX_RECORDS = 120
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private val records = ArrayDeque<ApiTraceRecord>()
    private var total = 0
    private var ok = 0
    private var rateLimited = 0
    private var businessErrors = 0
    private var httpErrors = 0
    private var authErrors = 0
    private var otherErrors = 0
    private var retries = 0
    private var lastError = ""
    private var lastErrorAt = 0L

    private fun addRecord(r: ApiTraceRecord) {
        records.addLast(r)
        while (records.size > MAX_RECORDS) records.removeFirst()
    }

    @Synchronized
    fun record(
        path: String,
        outcome: String,
        durationMs: Long,
        waitedMs: Long = 0L,
        detail: String = ""
    ) {
        val now = System.currentTimeMillis()
        total++
        when (outcome) {
            OUTCOME_OK -> ok++
            OUTCOME_RATE_LIMIT -> {
                rateLimited++
                lastError = Diag.sanitize(detail).take(160)
                lastErrorAt = now
            }
            OUTCOME_BIZ_ERROR -> {
                businessErrors++
                lastError = Diag.sanitize(detail).take(160)
                lastErrorAt = now
            }
            OUTCOME_HTTP_ERROR -> {
                httpErrors++
                lastError = Diag.sanitize(detail).take(160)
                lastErrorAt = now
            }
            OUTCOME_AUTH -> {
                authErrors++
                lastError = Diag.sanitize(detail).take(160)
                lastErrorAt = now
            }
            OUTCOME_ERROR -> {
                otherErrors++
                lastError = Diag.sanitize(detail).take(160)
                lastErrorAt = now
            }
            OUTCOME_RETRY -> retries++
        }
        addRecord(
            ApiTraceRecord(
                time = now,
                path = path,
                outcome = outcome,
                durationMs = durationMs.coerceAtLeast(0L),
                waitedMs = waitedMs.coerceAtLeast(0L),
                detail = Diag.sanitize(detail).take(160)
            )
        )
    }

    @Synchronized
    fun retry(label: String, attempt: Int, message: String) {
        retries++
        val now = System.currentTimeMillis()
        addRecord(
            ApiTraceRecord(
                time = now,
                path = label.take(80),
                outcome = OUTCOME_RETRY,
                durationMs = 0L,
                waitedMs = 0L,
                detail = "第${attempt}次失败：${Diag.sanitize(message)}".take(160)
            )
        )
    }

    @Synchronized
    fun snapshot(): ApiTraceSnapshot = ApiTraceSnapshot(
        total = total,
        ok = ok,
        rateLimited = rateLimited,
        businessErrors = businessErrors,
        httpErrors = httpErrors,
        authErrors = authErrors,
        otherErrors = otherErrors,
        retries = retries,
        lastError = lastError,
        lastErrorAt = lastErrorAt,
        recent = records.toList()
    )

    @Synchronized
    fun clear() {
        records.clear()
        total = 0
        ok = 0
        rateLimited = 0
        businessErrors = 0
        httpErrors = 0
        authErrors = 0
        otherErrors = 0
        retries = 0
        lastError = ""
        lastErrorAt = 0L
    }

    /** 一行式摘要（供调试包问题速览使用） */
    fun summaryText(s: ApiTraceSnapshot = snapshot()): String = buildString {
        append("总计 ${s.total} 次；成功 ${s.ok}；限流/繁忙 ${s.rateLimited}；业务错误 ${s.businessErrors}；")
        append("HTTP 错误 ${s.httpErrors}；登录失效 ${s.authErrors}；其他异常 ${s.otherErrors}；重试 ${s.retries}")
        if (s.lastErrorAt > 0L) {
            append("；最近错误 ${fmt.format(Date(s.lastErrorAt))}：${s.lastError}")
        }
    }

    /** 完整请求追踪文本（写入调试包 request-trace.txt） */
    @Synchronized
    fun text(): String {
        val s = snapshot()
        return buildString {
            appendLine("=== 接口请求追踪（本次进程内最近 $MAX_RECORDS 条）===")
            appendLine("统计: ${summaryText(s)}")
            if (s.recent.isEmpty()) {
                appendLine("暂无请求记录")
            } else {
                appendLine("时间 | 接口/标签 | 结果 | 耗时 | 节流等待 | 说明")
                s.recent.forEach { r ->
                    val time = fmt.format(Date(r.time))
                    val detail = if (r.detail.isBlank()) "" else " | ${r.detail}"
                    appendLine("$time | ${r.path} | ${r.outcome} | ${r.durationMs}ms | ${r.waitedMs}ms$detail")
                }
            }
        }.trimEnd()
    }

    const val OUTCOME_OK = "OK"
    const val OUTCOME_RATE_LIMIT = "RATE_LIMIT"
    const val OUTCOME_BIZ_ERROR = "BIZ_ERROR"
    const val OUTCOME_HTTP_ERROR = "HTTP_ERROR"
    const val OUTCOME_AUTH = "AUTH"
    const val OUTCOME_ERROR = "ERROR"
    const val OUTCOME_RETRY = "RETRY"
}
