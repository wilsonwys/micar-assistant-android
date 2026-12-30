package com.ldstudio.micarassistant.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.ldstudio.micarassistant.MicarApp
import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.domain.RealtimePolicy
import com.ldstudio.micarassistant.data.remote.ApiBusinessException
import com.ldstudio.micarassistant.data.remote.AuthExpiredException
import com.ldstudio.micarassistant.data.remote.NotBoundException
import com.ldstudio.micarassistant.data.remote.RateLimitException
import com.ldstudio.micarassistant.data.remote.RetryableApiException
import com.ldstudio.micarassistant.data.remote.SyncRetryableException
import com.ldstudio.micarassistant.data.remote.XiaomiException
import java.util.concurrent.TimeUnit

private const val INPUT_TRIP_RETRY_ONLY = "trip_retry_only"

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : androidx.work.CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? MicarApp ?: return Result.success()
        val container = app.container
        if (!container.syncEngine.hasAuth()) return Result.success()
        val tripOnly = inputData.getBoolean(INPUT_TRIP_RETRY_ONLY, false)
        return try {
            val res = if (tripOnly) {
                container.syncEngine.runTripRetry(
                    maxSteps = 200,
                    timeBudgetMs = 2 * 60 * 1000L
                )
            } else {
                container.syncEngine.runSync(
                    maxSteps = 2000,
                    timeBudgetMs = 8 * 60 * 1000L
                )
            }
            if (res.busy) return Result.success()
            if (!res.completed) {
                // 单次时间预算用完：由 WorkManager 退避后继续跑剩余阶段；
                // 不能在当前 Worker 内用同名的 KEEP 策略入队（会被自身未完成状态忽略）
                Diag.log(
                    "SYNC",
                    if (tripOnly) "行程补拉单批未完成，交由 WorkManager 退避续跑"
                    else "单批同步未完成，交由 WorkManager 退避续跑"
                )
                return Result.retry()
            }
            if (tripOnly) {
                // 当前补拉任务仍在运行，使用链式追加避免取消自身
                SyncScheduler.scheduleNextTripRetryFromWorker(applicationContext, res.cursor)
            } else {
                SyncScheduler.scheduleTripRetry(applicationContext, res.cursor)
            }
            Result.success()
        } catch (e: NotBoundException) {
            Result.success()
        } catch (e: AuthExpiredException) {
            Diag.error("SYNC", "后台同步登录态失效", e)
            Result.failure(workDataOf("error" to (e.message ?: "小米登录态失效，请重新扫码")))
        } catch (e: SyncRetryableException) {
            // 接口限流/网络抖动：游标与待补队列已落盘，交给 WorkManager 退避重试
            Diag.error("SYNC", "后台同步暂时失败，稍后重试", e)
            Result.retry()
        } catch (e: ApiBusinessException) {
            Diag.error("SYNC", "后台同步接口业务错误，稍后重试", e)
            Result.retry()
        } catch (e: RateLimitException) {
            Diag.error("SYNC", "后台同步接口限流，稍后重试", e)
            Result.retry()
        } catch (e: RetryableApiException) {
            Diag.error("SYNC", "后台同步接口服务端异常，稍后重试", e)
            Result.retry()
        } catch (e: XiaomiException) {
            Diag.error("SYNC", "后台同步接口异常", e)
            Result.failure(workDataOf("error" to (e.message ?: "小米接口异常")))
        } catch (e: Exception) {
            Diag.error("SYNC", "后台同步未知异常，稍后重试", e)
            Result.retry()
        }
    }
}

/**
 * 打开应用时是否需要立即补一次同步：
 * 仅在开启自动同步、且距上次同步尝试已超过设定间隔（或从未同步过）时触发，
 * 以便长时间未打开 App 后能立即补全期间新增的行程等数据。
 */
internal fun shouldSyncOnLaunch(
    autoSyncEnabled: Boolean,
    intervalMinutes: Long,
    lastRun: Long?,
    now: Long = System.currentTimeMillis()
): Boolean {
    if (!autoSyncEnabled) return false
    if (lastRun == null) return true
    val interval = RealtimePolicy.normalizeSyncIntervalMinutes(intervalMinutes) * 60_000L
    return now - lastRun >= interval
}

object SyncScheduler {
    const val PERIODIC_WORK = "micar-periodic-sync"
    const val BACKFILL_WORK = "micar-backfill-sync"
    const val TRIP_RETRY_WORK = "micar-trip-retry"

    fun apply(context: Context, enabled: Boolean, intervalMinutes: Long) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(PERIODIC_WORK)
            wm.cancelUniqueWork(BACKFILL_WORK)
            return
        }
        val interval = RealtimePolicy.normalizeSyncIntervalMinutes(intervalMinutes)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<SyncWorker>(interval, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        wm.enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun enqueueBackfill(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(BACKFILL_WORK, ExistingWorkPolicy.KEEP, request)
    }

    fun cancelBackfill(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(BACKFILL_WORK)
    }

    /**
     * 根据游标安排（或取消）后台行程补拉任务：延迟到最近一个待补行程的到期时间。
     * 若补拉任务正在运行则直接跳过，由该任务结束时链式安排下一次。
     */
    fun scheduleTripRetry(
        context: Context,
        cursor: SyncCursor,
        now: Long = System.currentTimeMillis()
    ) {
        val wm = WorkManager.getInstance(context)
        val running = runCatching {
            wm.getWorkInfosForUniqueWork(TRIP_RETRY_WORK).get().any { it.state == WorkInfo.State.RUNNING }
        }.getOrDefault(false)
        if (running) return
        val delayMs = nextTripRetryDelayMs(cursor, now)
        if (delayMs == null) {
            wm.cancelUniqueWork(TRIP_RETRY_WORK)
            return
        }
        wm.enqueueUniqueWork(TRIP_RETRY_WORK, ExistingWorkPolicy.REPLACE, buildTripRetryRequest(delayMs))
    }

    /** 行程补拉 Worker 结束时链式安排下一次退避补拉（不取消正在运行的自身） */
    internal fun scheduleNextTripRetryFromWorker(
        context: Context,
        cursor: SyncCursor,
        now: Long = System.currentTimeMillis()
    ) {
        val delayMs = nextTripRetryDelayMs(cursor, now) ?: return
        WorkManager.getInstance(context).enqueueUniqueWork(
            TRIP_RETRY_WORK,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            buildTripRetryRequest(delayMs)
        )
    }

    private fun buildTripRetryRequest(delayMs: Long) = OneTimeWorkRequestBuilder<SyncWorker>()
        .setInputData(workDataOf(INPUT_TRIP_RETRY_ONLY to true))
        .setConstraints(
            Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
        )
        .setInitialDelay(delayMs.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
        .build()
}
