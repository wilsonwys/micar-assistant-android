package com.ldstudio.micarassistant.data.realtime

import android.content.Context
import com.ldstudio.micarassistant.core.Constants
import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.core.Sources
import com.ldstudio.micarassistant.core.VehicleNotifications
import com.ldstudio.micarassistant.core.obj
import com.ldstudio.micarassistant.data.remote.AuthExpiredException
import com.ldstudio.micarassistant.data.remote.XiaomiClient
import com.ldstudio.micarassistant.data.repo.DataRepository
import com.ldstudio.micarassistant.data.settings.SettingsRepository
import com.ldstudio.micarassistant.data.sync.SyncEngine
import com.ldstudio.micarassistant.data.sync.SyncScheduler
import com.ldstudio.micarassistant.domain.AbnormalMonitor
import com.ldstudio.micarassistant.domain.DevSimCars
import com.ldstudio.micarassistant.domain.AlertSettings
import com.ldstudio.micarassistant.domain.RealtimePolicy
import com.ldstudio.micarassistant.domain.StatusCalculator
import com.ldstudio.micarassistant.domain.StatusInfo
import com.ldstudio.micarassistant.domain.StatusMerge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.JsonObject

data class RealtimeUiState(
    val enabled: Boolean = false,
    val intervalSeconds: Long = 60L,
    /** 当前实际生效的轮询间隔：后台为设置值与 60 秒的较大值，前台等于设置值 */
    val effectiveIntervalSeconds: Long = 60L,
    val inBackground: Boolean = false,
    val polling: Boolean = false,
    val status: StatusInfo? = null,
    val lastAttemptAt: Long? = null,
    val lastSuccessAt: Long? = null,
    val lastError: String? = null
)

/**
 * 实时状态轮询器：
 * - 请求 [Constants.REALTIME_IIDS]（与全量车况一致的完整 iid 集合，一次请求覆盖电量、续航、车速、档位、
 *   门窗、胎压、定位、空调/座舱、哨兵、远程启动与定时充电等全部车况字段），与全量同步的 WorkManager
 *   周期任务解耦，周期可低至 1 秒；
 * - 返回的 iid 按 code 合并进已有 STATUS 记录，保留接口偶发未返回的旧字段；
 * - 每次成功后交给 [AbnormalMonitor] 判断异常并发送通知；
 * - 检测到 D→P（行程结束）或充电口由开→关时，联动入队一次后台全量补同步；
 * - 切到后台后按 [RealtimePolicy.effectiveIntervalSeconds] 将轮询间隔放宽到设置值与 60 秒的较大值，
 *   回到前台恢复设置值。
 */
class RealtimeStatusPoller(
    private val context: Context,
    private val client: XiaomiClient,
    private val syncEngine: SyncEngine,
    private val repository: DataRepository,
    private val settingsRepo: SettingsRepository,
    private val monitor: AbnormalMonitor = AbnormalMonitor()
) {
    private val _state = MutableStateFlow(RealtimeUiState())
    val state: StateFlow<RealtimeUiState> = _state.asStateFlow()

    private var lastSavedRaw: String? = null
    private var lastSavedAt: Long = 0L
    private var lastErrorLogged: String? = null
    private var lastErrorLogAt: Long = 0L

    /** 跟随设置与前后台状态启停：enabled=false 时立即退出循环；设置或前后台变化由调用方 collectLatest 取消重启 */
    suspend fun runLoop(enabled: Boolean, intervalSeconds: Long, inBackground: Boolean = false) {
        val interval = RealtimePolicy.normalizeIntervalSeconds(intervalSeconds)
        val effective = RealtimePolicy.effectiveIntervalSeconds(interval, inBackground)
        _state.update {
            it.copy(
                enabled = enabled,
                intervalSeconds = interval,
                effectiveIntervalSeconds = effective,
                inBackground = inBackground,
                polling = false,
                lastError = if (enabled) it.lastError else null
            )
        }
        if (!enabled) return
        while (currentCoroutineContext().isActive) {
            if (syncEngine.currentAuth() == null) {
                delay(2_000L)
                continue
            }
            val ok = pollOnce()
            val waitMs = if (ok) {
                effective * 1_000L
            } else {
                maxOf(effective * 1_000L, 5_000L)
            }
            delay(waitMs)
        }
    }

    private suspend fun pollOnce(): Boolean {
        val auth = syncEngine.currentAuth() ?: return false
        val cursor = runCatching { syncEngine.loadCursor() }.getOrNull()
        val vid = cursor?.vid?.takeIf { it.isNotBlank() }
            ?: runCatching { repository.loadVehicle()?.vid }.getOrNull().orEmpty()
        if (vid.isBlank()) return false
        // 模拟车辆为本地调试数据，不参与实时轮询，避免覆盖本地模拟车况
        if (DevSimCars.isSimVid(vid)) return false

        val now = System.currentTimeMillis()
        _state.update { it.copy(polling = true, lastAttemptAt = now) }
        return try {
            val resp = client.getRefreshResults(auth, vid, Constants.REALTIME_IIDS)
            val data = resp.obj("data") ?: error("实时状态响应缺少 data")
            val previousRaw = repository.loadStatusRaw()
            val merged = StatusMerge.merge(previousRaw, data)
            val mergedText = merged.toString()
            // 数据无变化时最多每 30 秒落库一次，降低高频轮询的磁盘写入
            if (mergedText != lastSavedRaw || now - lastSavedAt >= 30_000L) {
                syncEngine.saveRaw(Sources.STATUS, merged, vid)
                lastSavedRaw = mergedText
                lastSavedAt = now
            }
            val status = StatusCalculator.parse(merged)
            val previous = _state.value.status ?: runCatching { repository.loadStatus() }.getOrNull()
            val settings = settingsRepo.current()
            val update = monitor.update(
                status = status,
                now = now,
                settings = AlertSettings(
                    masterEnabled = settings.notifyEnabled,
                    lock = settings.notifyLock,
                    door = settings.notifyDoor,
                    window = settings.notifyWindow,
                    tire = settings.notifyTire,
                    canPost = VehicleNotifications.canPost(context)
                )
            )
            update.toNotify.forEach { VehicleNotifications.notifyAlert(context, it) }
            update.toCancel.forEach { VehicleNotifications.cancelAlert(context, it) }

            val tripEnded = RealtimePolicy.shouldRefreshTrips(previous, status)
            val chargeEnded = RealtimePolicy.shouldRefreshCharges(previous, status)
            if (tripEnded || chargeEnded) {
                Diag.log(
                    "REALTIME",
                    "状态变化触发联动补同步：${if (tripEnded) "D→P 行程结束" else ""}" +
                        "${if (tripEnded && chargeEnded) "、" else ""}${if (chargeEnded) "充电口关闭" else ""}"
                )
                SyncScheduler.enqueueBackfill(context)
            }
            _state.update {
                it.copy(
                    polling = false,
                    status = status,
                    lastSuccessAt = now,
                    lastError = null
                )
            }
            lastErrorLogged = null
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: AuthExpiredException) {
            val msg = e.message ?: "登录态失效，请重新扫码"
            logError(msg, e, now)
            _state.update { it.copy(polling = false, lastError = msg) }
            // 登录态失效后不要按 1 秒频率反复撞接口，等待用户重新扫码
            delay(60_000L)
            false
        } catch (e: Exception) {
            val msg = e.message ?: e.javaClass.simpleName
            logError(msg, e, now)
            _state.update { it.copy(polling = false, lastError = msg) }
            false
        }
    }

    private fun logError(msg: String, e: Exception, now: Long) {
        if (msg != lastErrorLogged || now - lastErrorLogAt >= 60_000L) {
            Diag.error("REALTIME", "实时状态刷新失败：$msg", e)
            lastErrorLogged = msg
            lastErrorLogAt = now
        }
    }

    /** 关闭实时轮询或退出登录时调用：清空监测状态并撤销异常通知 */
    fun onDisabled() {
        monitor.reset()
        lastSavedRaw = null
        VehicleNotifications.cancelAllAlerts(context)
        _state.update { it.copy(polling = false, status = null, lastSuccessAt = null, lastError = null) }
    }

    /** 通知总开关关闭或权限被撤销时调用：撤销现有异常通知并重置提醒状态 */
    /** 切换车辆后清空上一辆车的实时状态，避免旧车车况短暂覆盖到新车界面 */
    fun resetForSwitch() {
        lastSavedRaw = null
        lastSavedAt = 0L
        _state.update {
            it.copy(status = null, lastSuccessAt = null, lastAttemptAt = null, lastError = null)
        }
    }

    fun onNotificationsDisabled() {
        monitor.reset()
        VehicleNotifications.cancelAllAlerts(context)
    }
}
