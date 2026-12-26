package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.AdaptiveRequestPacer
import com.ldstudio.micarassistant.data.remote.ApiBusinessException
import com.ldstudio.micarassistant.data.remote.isRateLimitSignal
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestPacerTest {
    private class FakeClock(start: Long = 1_000_000L) {
        var now: Long = start
        val sleeps = mutableListOf<Long>()
        val sleep: suspend (Long) -> Unit = { ms ->
            if (ms > 0) {
                sleeps.add(ms)
                now += ms
            }
        }
    }

    @Test
    fun proactivelyPausesAfterInitialBatch() = runBlocking {
        val clock = FakeClock()
        val pacer = AdaptiveRequestPacer(
            initialBatchLimit = 60,
            minBatchLimit = 4,
            initialCooldownMs = 2500L,
            minGapMs = 80L,
            nowMs = { clock.now },
            sleep = clock.sleep
        )
        repeat(60) { pacer.beforeRequest() }
        val before = pacer.snapshot()
        assertEquals(60, before.totalRequests)
        assertEquals(0, before.proactivePauses)
        assertEquals(60, before.requestsInBatch)
        assertEquals(60, before.batchLimit)

        val waited = pacer.beforeRequest()
        assertEquals(2500L, waited.waitedMs)
        assertEquals("批次暂停", waited.reason)
        val after = pacer.snapshot()
        assertEquals(1, after.proactivePauses)
        assertEquals(1, after.requestsInBatch)
        assertEquals(61, after.totalRequests)
        assertTrue(clock.sleeps.last() >= 2500L)
    }

    @Test
    fun rateLimitTightensBatchAndDoublesCooldown() = runBlocking {
        val clock = FakeClock()
        val pacer = AdaptiveRequestPacer(
            initialBatchLimit = 60,
            minBatchLimit = 4,
            initialCooldownMs = 2500L,
            maxCooldownMs = 30_000L,
            nowMs = { clock.now },
            sleep = clock.sleep
        )
        val w1 = pacer.onRateLimited()
        assertEquals(5000L, w1)
        assertEquals(30, pacer.snapshot().batchLimit)
        val wait1 = pacer.beforeRequest()
        assertEquals("限流冷却", wait1.reason)
        assertTrue(wait1.waitedMs >= 5000L)

        val w2 = pacer.onRateLimited()
        assertEquals(10_000L, w2)
        assertEquals(15, pacer.snapshot().batchLimit)
        val w3 = pacer.onRateLimited()
        assertEquals(20_000L, w3)
        assertEquals(7, pacer.snapshot().batchLimit)
        val w4 = pacer.onRateLimited()
        assertEquals(30_000L, w4)
        assertEquals(4, pacer.snapshot().batchLimit)
        val w5 = pacer.onRateLimited()
        assertEquals(30_000L, w5)
        assertEquals(4, pacer.snapshot().batchLimit)
        assertEquals(5, pacer.snapshot().rateLimitStrikes)
        // 服务端 Retry-After 大于本地冷却时采用服务端提示（封顶 30s）
        val hint = pacer.onRateLimited(retryAfterMs = 15_000L)
        assertEquals(30_000L, hint)
        val s = pacer.snapshot()
        assertTrue(s.penaltyRemainingMs > 0L)
        assertTrue(s.totalWaitedMs >= 5000L)
    }

    @Test
    fun recoversBatchAfterLongQuietSuccessStreak() = runBlocking {
        val clock = FakeClock(1_000_000L)
        val pacer = AdaptiveRequestPacer(
            initialBatchLimit = 60,
            minBatchLimit = 4,
            initialCooldownMs = 2500L,
            recoverySuccessStreak = 10,
            recoveryQuietMs = 5 * 60 * 1000L,
            nowMs = { clock.now },
            sleep = clock.sleep
        )
        pacer.onRateLimited()
        assertEquals(30, pacer.snapshot().batchLimit)
        // 安静时间不足时不恢复
        repeat(20) { pacer.onSuccess() }
        assertEquals(30, pacer.snapshot().batchLimit)
        // 超过安静期后，连续成功达到阈值恢复一档
        clock.now += 6 * 60 * 1000L
        repeat(10) { pacer.onSuccess() }
        assertEquals(60, pacer.snapshot().batchLimit)
        assertEquals(0, pacer.snapshot().rateLimitStrikes)
    }

    @Test
    fun identifiesRateLimitSignals() {
        assertTrue(isRateLimitSignal(429L, ""))
        assertTrue(isRateLimitSignal(503L, ""))
        assertTrue(isRateLimitSignal(500L, "系统繁忙，请稍后再试"))
        assertTrue(isRateLimitSignal(400L, "请求过于频繁"))
        assertTrue(isRateLimitSignal(null, "Too Many Requests"))
        assertTrue(isRateLimitSignal(null, "rate limit exceeded"))
        assertFalse(isRateLimitSignal(400L, "参数错误"))
        assertFalse(isRateLimitSignal(500L, "未知错误"))
        assertFalse(isRateLimitSignal(null, null))

        val limited = ApiBusinessException("/trip/list", 429L, "请求过于频繁")
        assertTrue(limited.rateLimited)
        val notLimited = ApiBusinessException("/trip/list", 400L, "参数错误")
        assertFalse(notLimited.rateLimited)
        val busy = ApiBusinessException("/trip/detail", 500L, "系统繁忙")
        assertTrue(busy.rateLimited)
        assertNotNull(limited.message)
    }
}
