package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.ApiTrace
import com.ldstudio.micarassistant.core.DebugArchive
import com.ldstudio.micarassistant.core.PacerSnapshot
import com.ldstudio.micarassistant.data.sync.CURSOR_REPAIR_VERSION
import com.ldstudio.micarassistant.data.sync.SyncCursor
import com.ldstudio.micarassistant.data.sync.SyncUiState
import com.ldstudio.micarassistant.data.sync.syncProgressOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugDiagnosisTest {
    @After
    fun cleanup() {
        ApiTrace.clear()
    }

    @Test
    fun diagnosisSummarizesSyncStateAndHints() {
        val cursor = SyncCursor(
            phase = "details",
            pendingTrips = listOf("trip_abcdef123456"),
            detailTotal = 12,
            tripAttempts = mapOf("trip_x" to 2),
            tripRetryAt = mapOf("trip_abcdef123456" to 1_798_000_060_000L),
            skippedTrips = mapOf("trip_y" to 1700000000000L),
            emptyDays = listOf("20261201"),
            repairVersion = CURSOR_REPAIR_VERSION,
            lastError = "接口繁忙"
        )
        val input = DebugArchive.DiagnosisInput(
            now = 1_798_000_000_000L,
            bound = true,
            hasLocalData = true,
            sync = SyncUiState(
                running = true,
                phase = "details",
                message = "补拉行程详情与轨迹（剩余 10 条）",
                records = 88,
                lastError = "接口繁忙",
                progress = syncProgressOf(cursor),
                startedAt = 1_798_000_000_000L
            ),
            cursor = cursor,
            errorCount = 2,
            lastErrorSummary = "SYNC: 部分行程拉取失败",
            hasCrash = true,
            requestSummary = ApiTrace.summaryText(),
            pacer = PacerSnapshot(
                batchLimit = 15,
                requestsInBatch = 3,
                cooldownMs = 10000L,
                minGapMs = 80L,
                rateLimitStrikes = 2,
                proactivePauses = 4,
                totalRequests = 75,
                totalWaitedMs = 20000L,
                lastRateLimitAt = 1_798_000_000_000L,
                penaltyRemainingMs = 5000L
            ),
            logStats = "本地日志目录: diag/logs（仅应用私有目录）\n保留策略: 最近 3 天 / 单日上限 512 KB / 总量上限 3072 KB\n当前文件: 2 个 / 共 20 KB"
        )
        val text = DebugArchive.diagnosisText(input)
        assertTrue(text.contains("问题速览"))
        assertTrue(text.contains("同步中"))
        assertTrue(text.contains("第 9/9 阶段"))
        assertTrue(text.contains("待补详情 1 条"))
        assertTrue(text.contains("批量阈值 15 次/批"))
        assertTrue(text.contains("当前文件: 2 个 / 共 20 KB"))
        assertTrue(text.contains("还有 1 条行程待补详情/轨迹"))
        assertTrue(text.contains("最近将在"))
        assertTrue(text.contains("有 1 条旧版冷却跳过行程"))
        assertFalse(text.contains("24 小时"))
        assertTrue(text.contains("触发接口限流/繁忙 2 次"))
        assertTrue(text.contains("检测到上次未捕获异常"))
        assertTrue(text.contains("最近记录了 2 条功能异常"))
        assertFalse(text.contains("trip_abcdef123456"))

        val pacerText = DebugArchive.pacerText(input.pacer!!, input.now)
        assertTrue(pacerText.contains("每 15 次请求主动暂停"))
        assertTrue(pacerText.contains("当前批次已用: 3/15 次"))
        assertTrue(pacerText.contains("限流命中: 2 次"))
    }

    @Test
    fun diagnosisWithoutIssuesReassures() {
        val input = DebugArchive.DiagnosisInput(
            now = 1_798_000_000_000L,
            bound = false,
            hasLocalData = true,
            sync = SyncUiState(phase = "cars"),
            cursor = null,
            errorCount = 0,
            lastErrorSummary = "",
            hasCrash = false,
            requestSummary = "总计 0 次；成功 0；限流/繁忙 0；业务错误 0；HTTP 错误 0；登录失效 0；其他异常 0；重试 0",
            pacer = null,
            logStats = "当前文件: 0 个 / 共 0 KB"
        )
        val text = DebugArchive.diagnosisText(input)
        assertTrue(text.contains("未绑定（仅本地离线数据）"))
        assertTrue(text.contains("未发现明显错误线索"))
        assertTrue(text.contains("上次崩溃记录: 无"))
    }

    @Test
    fun requestTraceCountsOutcomesAndSanitizes() {
        ApiTrace.clear()
        ApiTrace.record("/trip/list", ApiTrace.OUTCOME_OK, 120L, 80L, "code=0")
        ApiTrace.record("/trip/detail", ApiTrace.OUTCOME_RATE_LIMIT, 90L, 2500L, "限流 token=abcdef1234567890")
        ApiTrace.record("/trip/track", ApiTrace.OUTCOME_BIZ_ERROR, 80L, 80L, "code=400 参数错误")
        ApiTrace.record("/trip/track", ApiTrace.OUTCOME_ERROR, 50L, 80L, "timeout")
        ApiTrace.retry("行程详情", 1, "接口限流")
        val s = ApiTrace.snapshot()
        assertEquals(4, s.total)
        assertEquals(5, s.recent.size)
        assertEquals(1, s.ok)
        assertEquals(1, s.rateLimited)
        assertEquals(1, s.businessErrors)
        assertEquals(1, s.otherErrors)
        assertEquals(1, s.retries)
        val summary = ApiTrace.summaryText(s)
        assertTrue(summary.contains("总计 4 次"))
        assertTrue(summary.contains("限流/繁忙 1"))
        assertTrue(summary.contains("重试 1"))
        val trace = ApiTrace.text()
        assertTrue(trace.contains("RATE_LIMIT"))
        assertTrue(trace.contains("接口限流"))
        assertTrue(trace.contains("RETRY"))
        assertFalse(trace.contains("abcdef1234567890"))
        ApiTrace.clear()
        assertEquals(0, ApiTrace.snapshot().total)
        assertTrue(ApiTrace.text().contains("暂无请求记录"))
    }

    @Test
    fun readmeAndCursorIncludeNewDiagnostics() {
        val cursor = SyncCursor(
            phase = "details",
            pendingTrips = listOf("trip_1234567890"),
            detailTotal = 5,
            repairVersion = CURSOR_REPAIR_VERSION
        )
        val cursorText = DebugArchive.cursorText(cursor)
        assertTrue(cursorText.contains("详情阶段总数 5"))
        assertTrue(cursorText.contains("阶段进度: 第 9/9 阶段"))

        val readme = DebugArchive.readme(
            "2026-12-27 01:00:00",
            listOf("diagnosis.txt", "request-trace.txt", "logs/diag-2026-12-27.log")
        )
        assertTrue(readme.contains("diagnosis.txt"))
        assertTrue(readme.contains("request-trace.txt"))
        assertTrue(readme.contains("logs/diag-2026-12-27.log"))
        assertTrue(readme.contains("仅保留最近 3 天"))
        assertTrue(readme.contains("已自动脱敏"))
    }
}
