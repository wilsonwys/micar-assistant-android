package com.ldstudio.micarassistant.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.max
import kotlin.math.min

/** 自适应节流状态快照（写入调试包，便于判断是否处于限流降速状态） */
data class PacerSnapshot(
    val batchLimit: Int,
    val requestsInBatch: Int,
    val cooldownMs: Long,
    val minGapMs: Long,
    val rateLimitStrikes: Int,
    val proactivePauses: Int,
    val totalRequests: Int,
    val totalWaitedMs: Long,
    val lastRateLimitAt: Long,
    val penaltyRemainingMs: Long
)

/** 单次请求前的等待结果：便于记录是固定间隔、批次主动暂停还是限流冷却 */
data class PacerWait(
    val waitedMs: Long,
    val reason: String?,
    val batchLimit: Int,
    val cooldownMs: Long
)

/**
 * 自适应请求节流器：
 * - 常规请求保持最小间隔（80ms），每累计 [initialBatchLimit]（默认 60）次请求主动暂停 [initialCooldownMs] 左右；
 * - 一旦识别到接口限流/系统繁忙（[onRateLimited]），批量阈值逐次减半（60→30→15→…→4），
 *   冷却时间逐次翻倍（约 2.5s→5s→10s→20s→30s），先等待再重试；
 * - 连续成功较多且距上次限流足够久时，批量阈值缓慢恢复一档，避免长期过慢。
 */
class AdaptiveRequestPacer(
    private val initialBatchLimit: Int = Constants.API_BATCH_INITIAL,
    private val minBatchLimit: Int = Constants.API_BATCH_MIN,
    private val initialCooldownMs: Long = Constants.API_BATCH_PAUSE_MS,
    private val maxCooldownMs: Long = Constants.API_BATCH_MAX_PAUSE_MS,
    private val minGapMs: Long = Constants.API_REQUEST_GAP_MS,
    private val recoverySuccessStreak: Int = Constants.API_PACER_RECOVERY_STREAK,
    private val recoveryQuietMs: Long = Constants.API_PACER_RECOVERY_QUIET_MS,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val sleep: suspend (Long) -> Unit = { if (it > 0) delay(it) }
) {
    private val mutex = Mutex()

    private var batchLimit = initialBatchLimit.coerceAtLeast(minBatchLimit)
    private var requestsInBatch = 0
    private var cooldownMs = initialCooldownMs.coerceAtLeast(0L)
    private var lastRequestAt = 0L
    private var penaltyUntil = 0L
    private var rateLimitStrikes = 0
    private var proactivePauses = 0
    private var totalRequests = 0
    private var totalWaitedMs = 0L
    private var lastRateLimitAt = 0L
    private var okStreak = 0

    @Volatile
    private var cachedSnapshot = PacerSnapshot(
        batchLimit = batchLimit,
        requestsInBatch = 0,
        cooldownMs = cooldownMs,
        minGapMs = minGapMs,
        rateLimitStrikes = 0,
        proactivePauses = 0,
        totalRequests = 0,
        totalWaitedMs = 0L,
        lastRateLimitAt = 0L,
        penaltyRemainingMs = 0L
    )

    private fun publish() {
        val remaining = max(0L, penaltyUntil - nowMs())
        cachedSnapshot = PacerSnapshot(
            batchLimit = batchLimit,
            requestsInBatch = requestsInBatch,
            cooldownMs = cooldownMs,
            minGapMs = minGapMs,
            rateLimitStrikes = rateLimitStrikes,
            proactivePauses = proactivePauses,
            totalRequests = totalRequests,
            totalWaitedMs = totalWaitedMs,
            lastRateLimitAt = lastRateLimitAt,
            penaltyRemainingMs = remaining
        )
    }

    fun snapshot(): PacerSnapshot = cachedSnapshot

    /** 请求前调用：返回本次等待信息；在持锁期间完成等待，保证并发调用也按节流节奏串行 */
    suspend fun beforeRequest(): PacerWait = mutex.withLock {
        val now = nowMs()
        var wait = 0L
        var reason: String? = null

        val gapWait = if (lastRequestAt > 0L) minGapMs - (now - lastRequestAt) else 0L
        if (gapWait > wait) {
            wait = gapWait
            reason = "间隔"
        }
        val penaltyWait = penaltyUntil - now
        if (penaltyWait > wait) {
            wait = penaltyWait
            reason = "限流冷却"
        }
        val batchReached = requestsInBatch >= batchLimit
        if (batchReached && cooldownMs > wait) {
            wait = cooldownMs
            reason = "批次暂停"
        }
        if (wait > 0L) {
            sleep(wait)
            totalWaitedMs += wait
        }
        val after = nowMs()
        lastRequestAt = after
        totalRequests++
        if (batchReached) {
            proactivePauses++
            requestsInBatch = 1
            // 批次主动暂停已消费当前请求配额，清空旧冷却窗口避免下一批立刻重复等待
            if (penaltyUntil <= after) penaltyUntil = 0L
        } else {
            requestsInBatch++
        }
        publish()
        PacerWait(waitedMs = max(0L, wait), reason = reason, batchLimit = batchLimit, cooldownMs = cooldownMs)
    }

    /**
     * 识别到限流/系统繁忙后调用：收紧批量阈值、延长冷却并设置下一次请求前的强制等待。
     * @param retryAfterMs 服务端 Retry-After 提示（毫秒），会与本地冷却取较大值并封顶
     * @return 本次设置的冷却等待毫秒数
     */
    suspend fun onRateLimited(retryAfterMs: Long? = null): Long = mutex.withLock {
        val now = nowMs()
        rateLimitStrikes++
        lastRateLimitAt = now
        okStreak = 0
        batchLimit = max(minBatchLimit, batchLimit / 2)
        cooldownMs = min(maxCooldownMs, max(initialCooldownMs * 2, cooldownMs * 2))
        val serverHint = retryAfterMs?.takeIf { it > 0L }?.coerceAtMost(maxCooldownMs) ?: 0L
        val penalty = max(cooldownMs, serverHint)
        penaltyUntil = max(penaltyUntil, now + penalty)
        requestsInBatch = 0
        publish()
        penalty
    }

    /** 请求成功：连续成功达到阈值且安静足够久时，把批量阈值恢复一档 */
    suspend fun onSuccess() = mutex.withLock {
        okStreak++
        val now = nowMs()
        if (rateLimitStrikes > 0 &&
            okStreak >= recoverySuccessStreak &&
            lastRateLimitAt > 0L &&
            now - lastRateLimitAt >= recoveryQuietMs &&
            batchLimit < initialBatchLimit
        ) {
            batchLimit = min(initialBatchLimit, batchLimit * 2)
            rateLimitStrikes = max(0, rateLimitStrikes - 1)
            okStreak = 0
        }
        publish()
    }
}
