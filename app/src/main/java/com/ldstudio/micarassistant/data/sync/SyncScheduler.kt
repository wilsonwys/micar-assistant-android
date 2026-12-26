package com.ldstudio.micarassistant.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.ldstudio.micarassistant.MicarApp
import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.data.remote.ApiBusinessException
import com.ldstudio.micarassistant.data.remote.AuthExpiredException
import com.ldstudio.micarassistant.data.remote.NotBoundException
import com.ldstudio.micarassistant.data.remote.RateLimitException
import com.ldstudio.micarassistant.data.remote.SyncRetryableException
import com.ldstudio.micarassistant.data.remote.XiaomiException
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : androidx.work.CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? MicarApp ?: return Result.success()
        val container = app.container
        if (!container.syncEngine.hasAuth()) return Result.success()
        return try {
            val res = container.syncEngine.runSync(
                maxSteps = 2000,
                timeBudgetMs = 8 * 60 * 1000L
            )
            if (!res.completed && !res.busy) {
                // 单次时间预算用完：由 WorkManager 退避后继续跑剩余阶段；
                // 不能在当前 Worker 内用同名的 KEEP 策略入队（会被自身未完成状态忽略）
                Diag.log("SYNC", "单批同步未完成，交由 WorkManager 退避续跑")
                return Result.retry()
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
        } catch (e: XiaomiException) {
            Diag.error("SYNC", "后台同步接口异常", e)
            Result.failure(workDataOf("error" to (e.message ?: "小米接口异常")))
        } catch (e: Exception) {
            Diag.error("SYNC", "后台同步未知异常，稍后重试", e)
            Result.retry()
        }
    }
}

object SyncScheduler {
    const val PERIODIC_WORK = "micar-periodic-sync"
    const val BACKFILL_WORK = "micar-backfill-sync"

    fun apply(context: Context, enabled: Boolean, intervalMinutes: Long) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(PERIODIC_WORK)
            wm.cancelUniqueWork(BACKFILL_WORK)
            return
        }
        val interval = intervalMinutes.coerceIn(15L, 24L * 60L)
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
}
