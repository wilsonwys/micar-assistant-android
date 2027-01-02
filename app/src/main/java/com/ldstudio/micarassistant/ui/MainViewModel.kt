package com.ldstudio.micarassistant.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ldstudio.micarassistant.KeepAliveService
import com.ldstudio.micarassistant.MicarApp
import com.ldstudio.micarassistant.core.ApiTrace
import com.ldstudio.micarassistant.core.AppInfo
import com.ldstudio.micarassistant.core.ApkShare
import com.ldstudio.micarassistant.core.BackupArchive
import com.ldstudio.micarassistant.core.BackupFormatException
import com.ldstudio.micarassistant.core.BackupPasswordRequiredException
import com.ldstudio.micarassistant.core.BackupWrongPasswordException
import com.ldstudio.micarassistant.data.settings.BackupSanitizer
import com.ldstudio.micarassistant.core.Constants
import com.ldstudio.micarassistant.core.CrashStore
import com.ldstudio.micarassistant.core.DebugArchive
import com.ldstudio.micarassistant.core.DebugShare
import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.core.DiagLogFiles
import com.ldstudio.micarassistant.core.Sources
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.core.ToastRouter
import com.ldstudio.micarassistant.core.UpdateNotifier
import com.ldstudio.micarassistant.core.VehicleNotifications
import com.ldstudio.micarassistant.core.arr
import com.ldstudio.micarassistant.core.long
import com.ldstudio.micarassistant.core.obj
import com.ldstudio.micarassistant.core.str
import com.ldstudio.micarassistant.core.QrImageSaver
import com.ldstudio.micarassistant.data.auth.QrState
import com.ldstudio.micarassistant.data.local.RawRecordEntity
import com.ldstudio.micarassistant.data.remote.AuthExpiredException
import com.ldstudio.micarassistant.data.remote.NotBoundException
import com.ldstudio.micarassistant.data.repo.mergeTracks
import com.ldstudio.micarassistant.data.repo.mergeTripDetails
import com.ldstudio.micarassistant.data.realtime.RealtimeUiState
import com.ldstudio.micarassistant.data.remote.XiaomiAuth
import com.ldstudio.micarassistant.data.settings.UserSettings
import com.ldstudio.micarassistant.data.settings.pickLastUsedDeviceId
import com.ldstudio.micarassistant.data.settings.pickPreferredDeviceId
import com.ldstudio.micarassistant.data.sync.SyncScheduler
import com.ldstudio.micarassistant.data.sync.SyncUiState
import com.ldstudio.micarassistant.data.sync.shouldSyncOnLaunch
import com.ldstudio.micarassistant.domain.AlertCategory
import com.ldstudio.micarassistant.domain.ChargingData
import com.ldstudio.micarassistant.domain.DashboardData
import com.ldstudio.micarassistant.domain.DevSimCars
import com.ldstudio.micarassistant.domain.EfficiencyData
import com.ldstudio.micarassistant.domain.IidProbe
import com.ldstudio.micarassistant.domain.UpdateInfo
import com.ldstudio.micarassistant.domain.UpdatePolicy
import com.ldstudio.micarassistant.data.update.UpdateChecker
import com.ldstudio.micarassistant.domain.IidProbeItem
import com.ldstudio.micarassistant.domain.IidProbeState
import com.ldstudio.micarassistant.domain.LayoutConfig
import com.ldstudio.micarassistant.domain.LayoutOps
import com.ldstudio.micarassistant.domain.RealtimePolicy
import com.ldstudio.micarassistant.domain.StatusInfo
import com.ldstudio.micarassistant.domain.TariffConfig
import com.ldstudio.micarassistant.domain.TripDetailData
import com.ldstudio.micarassistant.domain.TripsData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.IOException

data class AppUiState(
    val bound: Boolean = false,
    val hasLocalData: Boolean = false,
    val bootLoading: Boolean = true,
    /** 本地设置（含自定义布局）是否已完成首次读取 */
    val settingsLoaded: Boolean = false,
    val settings: UserSettings = UserSettings(),
    val syncState: SyncUiState = SyncUiState(),
    /** 实时状态轮询的最近结果、周期与错误信息 */
    val realtime: RealtimeUiState = RealtimeUiState(),
    val dashboard: DashboardData? = null,
    val dashboardLoading: Boolean = false,
    val status: StatusInfo? = null,
    val statusLoading: Boolean = false,
    val trips: TripsData? = null,
    val tripsLoading: Boolean = false,
    /** 首批行程已上屏，其余详情在后台分批解析合并 */
    val tripsDetailsLoadingMore: Boolean = false,
    /** 完整轨迹加载状态（足迹页按需加载，行程页空闲预热） */
    val tripsTracksLoading: Boolean = false,
    val tripsTracksLoaded: Boolean = false,
    val selectedTripId: String = "",
    val tripFocusDate: String = "",
    val selectedTripData: TripDetailData? = null,
    val selectedTripLoading: Boolean = false,
    val charging: ChargingData? = null,
    val chargingLoading: Boolean = false,
    val efficiency: EfficiencyData? = null,
    val efficiencyLoading: Boolean = false,
    val records: List<RawRecordEntity> = emptyList(),
    val recordSource: String = "",
    val recordTotal: Int = 0,
    val recordsLoading: Boolean = false,
    /** 原始记录页的 iid 探测状态 */
    val iidProbe: IidProbeState = IidProbeState(),
    val qr: QrState = QrState(),
    val globalError: String? = null,
    val busyMessage: String? = null,
    /** 导入加密 ZIP 时弹出密码输入框 */
    val importPasswordPrompt: Boolean = false,
    val importPasswordError: String? = null,
    /** 正在手动检查更新 */
    val updateChecking: Boolean = false,
    /** 当前待展示的新版本信息（发现更新 / 点击通知） */
    val updateDialog: UpdateInfo? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as MicarApp).container
    private val repo = container.repository
    private val syncEngine = container.syncEngine
    private val settingsRepo = container.settings
    private val credentials = container.credentials
    private val client = container.client
    private val qrSession = container.qrSession
    private val updateChecker = UpdateChecker()

    private val _state = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    private var syncJob: Job? = null
    private var detailJob: Job? = null
    private var tripsJob: Job? = null
    private var tracksJob: Job? = null
    /** 全部行程详情/轨迹读取时的墙钟起点，用于同步后按 updated_at 增量刷新 */
    private var tripsLoadedAt: Long = 0L
    private var tracksLoadedAt: Long = 0L
    /** 加载进行中收到刷新请求时置位，加载收尾时补一次增量读取 */
    private var tripsRefreshPending: Boolean = false
    private var tracksRefreshPending: Boolean = false
    /** 等待输入解压密码的备份文件 URI */
    private var pendingImportUri: Uri? = null
    private var autoUpdateJob: Job? = null

    init {
        viewModelScope.launch {
            settingsRepo.settings.collectLatest { s ->
                _state.update { it.copy(settings = s, settingsLoaded = true) }
            }
        }
        // 扫码会话在 Application 级控制器中运行，界面重建后也能恢复二维码/待选设备状态
        viewModelScope.launch {
            qrSession.state.collect { q ->
                _state.update { it.copy(qr = q) }
            }
        }
        // 实时轮询结果：立即更新车况与总览卡片，无需等待全量同步
        viewModelScope.launch {
            container.realtimePoller.state.collect { rt ->
                _state.update { s ->
                    val st = rt.status
                    if (st == null) {
                        s.copy(realtime = rt)
                    } else {
                        s.copy(
                            realtime = rt,
                            status = st,
                            dashboard = s.dashboard?.copy(
                                status = st,
                                parkingPosition = repo.parkingPositionOf(st) ?: s.dashboard.parkingPosition
                            )
                        )
                    }
                }
            }
        }
        // 后台保活开关：仅在已登录时启动前台服务；退出登录时由 logout 停止
        viewModelScope.launch {
            settingsRepo.settings
                .map { it.keepAliveEnabled }
                .distinctUntilChanged()
                .collectLatest { enabled ->
                    val bound = runCatching { syncEngine.hasAuth() }.getOrDefault(false)
                    KeepAliveService.sync(getApplication(), enabled && bound)
                }
        }
        viewModelScope.launch {
            var prevCompleted = false
            syncEngine.state.collectLatest { s ->
                _state.update { it.copy(syncState = s) }
                val justCompleted = s.completed && !prevCompleted
                prevCompleted = s.completed
                // 后台 Worker 完成同步时自动刷新已加载页面（手动同步由 syncNow 自身刷新）
                if (justCompleted && syncJob?.isActive != true) {
                    viewModelScope.launch(Dispatchers.IO) { reloadAllLoaded() }
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val bound = syncEngine.hasAuth()
            val hasLocal = runCatching { repo.countAll() > 0 }.getOrDefault(false)
            _state.update { it.copy(bound = bound, hasLocalData = hasLocal, bootLoading = false) }
            if (bound) {
                // 上次手动同步被断网/杀进程打断，或从旧版升级遗留未修复游标：挂后台任务自动续跑补全
                val pending = runCatching { syncEngine.hasPendingWork() }.getOrDefault(false)
                if (pending) {
                    runCatching { SyncScheduler.enqueueBackfill(getApplication<Application>()) }
                        .onFailure { Diag.error("SYNC", "自动续跑入队失败", it) }
                } else {
                    val cursor = runCatching { syncEngine.loadCursor() }.getOrNull()
                    if (cursor != null) {
                        // 仍有退避中的待补行程：按最近到期时间恢复后台补拉任务
                        runCatching {
                            SyncScheduler.scheduleTripRetry(getApplication<Application>(), cursor)
                        }.onFailure { Diag.error("SYNC", "恢复行程补拉任务失败", it) }
                        // 距上次同步已超过自动同步间隔（如多天未打开 App）：打开时立即后台补一次
                        val settings = runCatching { settingsRepo.current() }.getOrNull()
                        if (settings != null && shouldSyncOnLaunch(
                                settings.autoSyncEnabled,
                                settings.syncIntervalMinutes,
                                cursor.lastRun
                            )
                        ) {
                            runCatching { SyncScheduler.enqueueBackfill(getApplication<Application>()) }
                                .onFailure { Diag.error("SYNC", "启动自动同步入队失败", it) }
                        }
                    }
                }
            }
            // 未登录但有本地历史数据时同样加载，登录态失效也能继续查看
            if (bound || hasLocal) {
                loadDashboardInternal()
                loadStatusInternal()
            }
        }
    }

    private fun toast(msg: String) {
        ToastRouter.show(msg)
    }

    private suspend fun loadDashboardInternal() {
        _state.update { it.copy(dashboardLoading = true) }
        runCatching { repo.loadDashboard() }
            .onSuccess { d ->
                _state.update {
                    it.copy(
                        dashboard = d,
                        dashboardLoading = false,
                        globalError = null,
                        hasLocalData = it.hasLocalData || d.counts.sumOf { c -> c.second } > 0
                    )
                }
            }
            .onFailure { e ->
                Diag.error("LOAD", "加载总览失败", e)
                _state.update { it.copy(dashboardLoading = false, globalError = e.message) }
            }
    }

    private suspend fun loadStatusInternal() {
        _state.update { it.copy(statusLoading = true) }
        runCatching { repo.loadStatus() }
            .onSuccess { s -> _state.update { it.copy(status = s, statusLoading = false) } }
            .onFailure { e ->
                Diag.error("LOAD", "加载车况失败", e)
                _state.update { it.copy(statusLoading = false, globalError = e.message) }
            }
    }

    fun ensureDashboard() {
        if (_state.value.dashboard == null && !_state.value.dashboardLoading) {
            viewModelScope.launch(Dispatchers.IO) { loadDashboardInternal() }
        }
    }

    fun ensureStatus() {
        if (_state.value.status == null && !_state.value.statusLoading) {
            viewModelScope.launch(Dispatchers.IO) { loadStatusInternal() }
        }
    }

    /**
     * 行程页首屏加载：只解析最近 [TRIPS_FIRST_BATCH] 条详情即可上屏，其余详情按 [TRIP_CHUNK] 分批读取并合并；
     * 不再在打开页面时解析全部轨迹（轨迹由足迹页按需加载并在行程页空闲预热）。
     */
    fun ensureTrips() {
        val s = _state.value
        if (s.trips != null || s.tripsLoading || tripsJob?.isActive == true) return
        tripsJob = viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(tripsLoading = true) }
            val loadStartedAt = System.currentTimeMillis()
            try {
                val first = repo.loadTripDetailsPage(TRIPS_FIRST_BATCH, 0)
                _state.update { st ->
                    st.copy(
                        trips = TripsData(
                            details = mergeTripDetails(st.trips?.details.orEmpty(), first),
                            tracks = st.trips?.tracks ?: emptyMap()
                        ),
                        tripsLoading = false,
                        tripsDetailsLoadingMore = first.size >= TRIPS_FIRST_BATCH
                    )
                }
                if (first.size >= TRIPS_FIRST_BATCH) {
                    var offset = TRIPS_FIRST_BATCH
                    while (isActive) {
                        val chunk = repo.loadTripDetailsPage(TRIP_CHUNK, offset)
                        if (chunk.isEmpty()) break
                        offset += chunk.size
                        _state.update { st ->
                            st.copy(
                                trips = (st.trips ?: TripsData()).copy(
                                    details = mergeTripDetails(st.trips?.details.orEmpty(), chunk)
                                )
                            )
                        }
                        if (chunk.size < TRIP_CHUNK) break
                    }
                }
                // 读取期间同步/导入写入的记录：按 updated_at 增量补齐
                suspend fun catchUp() {
                    val changed = repo.loadTripDetailsSince(loadStartedAt)
                    if (changed.isNotEmpty()) {
                        _state.update { st ->
                            st.copy(
                                trips = (st.trips ?: TripsData()).copy(
                                    details = mergeTripDetails(st.trips?.details.orEmpty(), changed)
                                )
                            )
                        }
                    }
                }
                catchUp()
                if (tripsRefreshPending) {
                    tripsRefreshPending = false
                    catchUp()
                }
                tripsLoadedAt = loadStartedAt
                _state.update { it.copy(tripsDetailsLoadingMore = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diag.error("LOAD", "加载行程失败", e)
                _state.update {
                    it.copy(tripsLoading = false, tripsDetailsLoadingMore = false, globalError = e.message)
                }
            }
        }
    }

    /** 足迹页按需加载完整轨迹点（轨迹着色在完整点上计算后再抽稀）；进入行程页后空闲预热也调用这里，重复调用安全 */
    fun ensureTripsTracks() {
        val s = _state.value
        if (s.trips == null || s.tripsTracksLoaded || s.tripsTracksLoading || tracksJob?.isActive == true) return
        tracksJob = viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(tripsTracksLoading = true) }
            val loadStartedAt = System.currentTimeMillis()
            tracksLoadedAt = loadStartedAt
            try {
                val all = repo.loadTracks(2000)
                suspend fun catchUp() {
                    val changed = repo.loadTracksSince(loadStartedAt)
                    if (changed.isNotEmpty()) {
                        _state.update { st ->
                            st.copy(
                                trips = st.trips?.copy(
                                    tracks = mergeTracks(st.trips?.tracks ?: emptyMap(), changed)
                                ) ?: st.trips
                            )
                        }
                    }
                }
                _state.update { st ->
                    st.copy(
                        trips = st.trips?.copy(
                            tracks = mergeTracks(st.trips?.tracks ?: emptyMap(), all)
                        ) ?: st.trips
                    )
                }
                catchUp()
                if (tracksRefreshPending) {
                    tracksRefreshPending = false
                    catchUp()
                }
                _state.update { it.copy(tripsTracksLoading = false, tripsTracksLoaded = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diag.error("LOAD", "加载行程轨迹失败", e)
                _state.update { it.copy(tripsTracksLoading = false) }
            }
        }
    }

    /** 同步/导入后刷新已加载的行程数据：只按 updated_at 增量解析有变化的记录 */
    private suspend fun refreshTripsLoaded() {
        if (_state.value.trips == null) return
        // 行程详情：首次加载仍在进行时由加载任务收尾时补增量，不重复整包解析
        if (tripsJob?.isActive == true) {
            tripsRefreshPending = true
        } else if (tripsLoadedAt > 0L) {
            val since = tripsLoadedAt
            val queryAt = System.currentTimeMillis()
            runCatching { repo.loadTripDetailsSince(since) }
                .onSuccess { changed ->
                    tripsLoadedAt = queryAt
                    if (changed.isNotEmpty()) {
                        _state.update { st ->
                            st.copy(
                                trips = st.trips?.copy(
                                    details = mergeTripDetails(st.trips?.details.orEmpty(), changed)
                                ) ?: st.trips
                            )
                        }
                    }
                }
                .onFailure { Diag.error("LOAD", "刷新行程失败", it) }
        }
        // 轨迹：已加载或正在加载时同样只增量补齐
        if (tracksJob?.isActive == true) {
            tracksRefreshPending = true
        } else if (_state.value.tripsTracksLoaded && tracksLoadedAt > 0L) {
            val since = tracksLoadedAt
            val queryAt = System.currentTimeMillis()
            runCatching { repo.loadTracksSince(since) }
                .onSuccess { changed ->
                    tracksLoadedAt = queryAt
                    if (changed.isNotEmpty()) {
                        _state.update { st ->
                            st.copy(
                                trips = st.trips?.copy(
                                    tracks = mergeTracks(st.trips?.tracks ?: emptyMap(), changed)
                                ) ?: st.trips
                            )
                        }
                    }
                }
                .onFailure { Diag.error("LOAD", "刷新行程轨迹失败", it) }
        }
    }

    fun ensureCharging() {
        if (_state.value.charging == null && !_state.value.chargingLoading) {
            viewModelScope.launch(Dispatchers.IO) {
                _state.update { it.copy(chargingLoading = true) }
                runCatching { repo.loadCharging() }
                    .onSuccess { c -> _state.update { it.copy(charging = c, chargingLoading = false) } }
                    .onFailure { e ->
                        Diag.error("LOAD", "加载充电记录失败", e)
                        _state.update { it.copy(chargingLoading = false, globalError = e.message) }
                    }
            }
        }
    }

    fun ensureEfficiency() {
        if (_state.value.efficiency == null && !_state.value.efficiencyLoading) {
            viewModelScope.launch(Dispatchers.IO) {
                _state.update { it.copy(efficiencyLoading = true) }
                runCatching { repo.loadEfficiency() }
                    .onSuccess { e -> _state.update { it.copy(efficiency = e, efficiencyLoading = false) } }
                    .onFailure { err ->
                        Diag.error("LOAD", "加载能效统计失败", err)
                        _state.update { it.copy(efficiencyLoading = false, globalError = err.message) }
                    }
            }
        }
    }

    fun selectTrip(tripId: String) {
        detailJob?.cancel()
        _state.update { it.copy(selectedTripId = tripId, selectedTripData = null, selectedTripLoading = true) }
        detailJob = viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { repo.loadTripDetail(tripId) }
            result.onFailure { Diag.error("TRIP", "加载行程详情失败", it) }
            val data = result.getOrNull()
            if (_state.value.selectedTripId == tripId) {
                _state.update { it.copy(selectedTripData = data, selectedTripLoading = false) }
            }
        }
    }

    /** 从能效页「行程之最」跳转：选中行程并把行程页日期筛选定位到该行程当天 */
    fun focusTrip(tripId: String, date: String) {
        _state.update { it.copy(tripFocusDate = date) }
        selectTrip(tripId)
    }

    fun consumeTripFocus() {
        if (_state.value.tripFocusDate.isNotBlank()) {
            _state.update { it.copy(tripFocusDate = "") }
        }
    }

    /**
     * 多车切换：保存当前车同步进度并载入目标车进度，清空上一辆车已加载的页面数据后按新车重新加载并同步。
     * 同步进行中不允许切换（提示稍后再试），避免两辆车的游标互相覆盖。
     */
    fun switchCar(vid: String) {
        if (vid.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val cursor = runCatching { syncEngine.switchCar(vid) }.getOrNull()
            if (cursor == null) {
                toast("正在同步中，请稍后再切换车辆")
                return@launch
            }
            container.realtimePoller.resetForSwitch()
            // 记录切换前已打开的页面，清空后按新车重新加载，避免在行程/充电/统计页切车后空白
            val hadTrips = _state.value.trips != null
            val hadCharging = _state.value.charging != null
            val hadEfficiency = _state.value.efficiency != null
            clearLoadedForCarSwitch()
            loadDashboardInternal()
            loadStatusInternal()
            if (hadTrips) ensureTrips()
            if (hadCharging) ensureCharging()
            if (hadEfficiency) ensureEfficiency()
            val vName = runCatching { repo.loadVehicle()?.displayName }.getOrNull()
            if (DevSimCars.isSimVid(vid)) {
                toast("已切换到「${vName ?: "模拟车辆"}」（本地调试数据，不参与同步）")
            } else {
                toast("已切换到「${vName ?: cursor.vid.take(6)}」，正在同步该车数据")
                if (_state.value.bound) syncNow()
            }
        }
    }

    /** 切换车辆前清空上一辆车已加载的页面数据与进行中的行程/轨迹任务 */
    private fun clearLoadedForCarSwitch() {
        tripsJob?.cancel()
        tracksJob?.cancel()
        tripsLoadedAt = 0L
        tracksLoadedAt = 0L
        tripsRefreshPending = false
        tracksRefreshPending = false
        _state.update {
            it.copy(
                dashboard = null,
                status = null,
                trips = null,
                tripsLoading = false,
                tripsDetailsLoadingMore = false,
                tripsTracksLoading = false,
                tripsTracksLoaded = false,
                charging = null,
                chargingLoading = false,
                efficiency = null,
                efficiencyLoading = false,
                selectedTripId = "",
                selectedTripData = null,
                tripFocusDate = "",
                realtime = it.realtime.copy(status = null, lastSuccessAt = null, lastError = null)
            )
        }
    }

    // ---------- 开发者调试（设置页版本号连点 5 次进入） ----------

    fun addDevVehicle(index: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repo.addSimVehicle(index) }
                .onSuccess { added ->
                    if (added) {
                        Diag.log("DEV", "添加模拟车辆 $index 完成")
                        reloadAllLoaded()
                        loadDashboardInternal()
                        toast("已添加模拟车辆 $index")
                    } else {
                        toast("模拟车辆 $index 已存在")
                    }
                }
                .onFailure { e ->
                    Diag.error("DEV", "添加模拟车辆 $index 失败", e)
                    toast("添加失败：${e.message ?: "未知错误"}")
                }
        }
    }

    fun removeDevVehicle(index: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val before = runCatching { repo.activeVid() }.getOrDefault("")
            runCatching { repo.deleteSimVehicle(index) }
                .onSuccess { existed ->
                    if (!existed) {
                        toast("模拟车辆 $index 不存在")
                        return@onSuccess
                    }
                    val after = runCatching { repo.activeVid() }.getOrDefault("")
                    if (before != after) {
                        container.realtimePoller.resetForSwitch()
                        clearLoadedForCarSwitch()
                        loadDashboardInternal()
                        loadStatusInternal()
                    } else {
                        reloadAllLoaded()
                    }
                    Diag.log("DEV", "删除模拟车辆 $index 完成")
                    toast("已删除模拟车辆 $index")
                }
                .onFailure { e ->
                    Diag.error("DEV", "删除模拟车辆 $index 失败", e)
                    toast("删除失败：${e.message ?: "未知错误"}")
                }
        }
    }

    fun devReloadAll() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { reloadAllLoaded() }
            loadDashboardInternal()
            toast("已刷新当前数据")
        }
    }

    /** 把当前页面关键状态写一条到实时日志，便于观察切换车辆/增删模拟车后的变化 */
    fun logDevSnapshot() {
        viewModelScope.launch(Dispatchers.IO) {
            val s = _state.value
            val vid = runCatching { repo.activeVid() }.getOrDefault("")
            val vehicles = runCatching { repo.loadVehicles() }.getOrNull().orEmpty()
            val st = s.status
            Diag.log(
                "DEV",
                "快照 当前车=${vid.ifBlank { "无" }} 可选车=${vehicles.size} " +
                    "电量=${st?.batteryLevel ?: "-"} 续航=${st?.remainingRange ?: "-"} " +
                    "累计=${st?.totalMileage ?: "-"} 行程=${s.trips?.details?.size ?: 0} " +
                    "日志=${Diag.lines.value.size}"
            )
            toast("已写入当前状态日志")
        }
    }

    fun syncNow() {
        if (!_state.value.bound) {
            toast("当前未登录，请先在设置中扫码绑定后同步")
            return
        }
        if (syncJob?.isActive == true || _state.value.syncState.running) return
        syncJob = viewModelScope.launch(Dispatchers.IO) {
            val activeVid = runCatching { repo.activeVid() }.getOrDefault("")
            if (DevSimCars.isSimVid(activeVid)) {
                toast("模拟车辆为本地调试数据，不参与同步")
                return@launch
            }
            try {
                val res = syncEngine.runSync(maxSteps = 10000, timeBudgetMs = 0L)
                if (res.completed) {
                    val deferred = res.cursor.pendingTrips.size
                    toast(if (deferred > 0) "同步完成，$deferred 条行程稍后自动补拉" else "同步完成")
                    runCatching {
                        SyncScheduler.scheduleTripRetry(getApplication<Application>(), res.cursor)
                    }.onFailure { Diag.error("SYNC", "安排行程补拉任务失败", it) }
                } else if (res.busy) {
                    toast("正在同步中")
                    return@launch
                }
                reloadAllLoaded()
            } catch (e: AuthExpiredException) {
                // 仅清除登录态，保留本地已归档数据，允许继续离线查看历史
                Diag.error("AUTH", "登录态失效，需重新扫码", e)
                credentials.clear()
                _state.update { it.copy(bound = false, globalError = null) }
                toast("登录态已失效，可继续查看本地历史数据；重新扫码后可恢复同步")
            } catch (e: NotBoundException) {
                _state.update { it.copy(bound = false) }
                toast("当前未登录，请先在设置中扫码绑定后同步")
            } catch (e: Exception) {
                Diag.error("SYNC", "手动同步失败", e)
                _state.update { it.copy(globalError = e.message) }
                toast("同步失败：${e.message}")
                // 保留已拉取的部分进度，便于先看到已补齐的数据
                runCatching { reloadAllLoaded() }
            }
        }
    }

    private suspend fun reloadAllLoaded() {
        loadDashboardInternal()
        loadStatusInternal()
        refreshTripsLoaded()
        if (_state.value.charging != null) {
            runCatching { repo.loadCharging() }
                .onSuccess { c -> _state.update { it.copy(charging = c) } }
                .onFailure { Diag.error("LOAD", "刷新充电记录失败", it) }
        }
        if (_state.value.efficiency != null) {
            runCatching { repo.loadEfficiency() }
                .onSuccess { e -> _state.update { it.copy(efficiency = e) } }
                .onFailure { Diag.error("LOAD", "刷新能效统计失败", it) }
        }
        val sel = _state.value.selectedTripId
        if (sel.isNotBlank()) {
            runCatching { repo.loadTripDetail(sel) }
                .onSuccess { d -> _state.update { it.copy(selectedTripData = d) } }
                .onFailure { Diag.error("TRIP", "刷新行程详情失败", it) }
        }
    }

    fun startQr() {
        // 保持同步调用：在界面点击仍处于前台时立即启动保活服务并创建扫码会话
        qrSession.start()
    }

    fun cancelQr() {
        qrSession.clear()
    }

    /**
     * 确认扫码后的设备身份：优先用常用设备列表中选中的 deviceId，否则用手动填写的 deviceId；
     * 留空（[deviceId] 为空白）则沿用上次设备号，且只有完全没有历史设备号时才用本次生成的设备号。
     * 留空不会改动显式配置（loginDeviceId/loginEui），但会记录本次实际使用的设备号供下次复用。
     */
    fun confirmDeviceIdentity(deviceId: String, eui: String? = null, remember: Boolean = true) {
        val pending = _state.value.qr.pendingAuth ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(qr = it.qr.copy(deviceListLoading = true, deviceSelectError = null)) }
            val cfg = settingsRepo.current()
            val explicitId = deviceId.trim()
            val targetId = explicitId.ifBlank {
                pickLastUsedDeviceId(
                    cfg.loginDeviceId,
                    cfg.lastLoginDeviceId,
                    credentials.load()?.deviceId.orEmpty()
                ).ifBlank { pending.deviceId }
            }
            val targetEui = (eui ?: cfg.loginEui).trim()
            val finalAuth = try {
                client.bindDeviceIdentity(pending.copy(eui = targetEui), targetId)
            } catch (e: Exception) {
                Diag.error("AUTH", "切换设备身份失败", e)
                _state.update {
                    it.copy(qr = it.qr.copy(deviceListLoading = false, deviceSelectError = e.message))
                }
                toast("切换设备身份失败：${e.message}；可留空沿用上次设备")
                return@launch
            }
            if (remember && explicitId.isNotBlank()) {
                settingsRepo.setLoginIdentity(explicitId, targetEui)
            }
            settingsRepo.setLastLoginDeviceId(finalAuth.deviceId.ifBlank { targetId })
            credentials.save(finalAuth)
            qrSession.clear()
            _state.update { it.copy(bound = true, qr = QrState(), globalError = null) }
            toast(if (explicitId.isNotBlank()) "已按所选设备绑定，开始同步" else "已沿用上次设备绑定，开始同步")
            if (runCatching { settingsRepo.current().keepAliveEnabled }.getOrDefault(false)) {
                KeepAliveService.start(getApplication())
            }
            loadDashboardInternal()
            loadStatusInternal()
            syncNow()
        }
    }

    /** 跳过设备选择，沿用上次设备号（无历史设备号时才用本次扫码生成的设备号） */
    fun skipDeviceIdentity() = confirmDeviceIdentity("")

    /**
     * 非扫码手动配置：需同时填写 deviceId 与 EUI；两项都留空则清除显式配置，
     * 保留上次设备号供复用、不发送 EUI。已登录时会立即以该设备身份续期并重新同步。
     */
    fun applyManualConfig(deviceId: String, eui: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val id = deviceId.trim()
            val e = eui.trim()
            if (id.isBlank() && e.isBlank()) {
                settingsRepo.setLoginIdentity("", "")
                toast("已清除手动配置：沿用上次设备号、不发送 EUI")
                return@launch
            }
            if (id.isBlank() || e.isBlank()) {
                toast("非扫码手动配置需同时填写 deviceId 与 EUI；留空请清空两项")
                return@launch
            }
            settingsRepo.setLoginIdentity(id, e)
            val current = credentials.load()
            if (current != null && current.passToken.isNotBlank()) {
                try {
                    val switched = client.bindDeviceIdentity(current.copy(eui = e), id)
                    credentials.save(switched)
                    toast("已切换到手动配置设备身份，开始同步")
                    syncNow()
                } catch (ex: Exception) {
                    Diag.error("AUTH", "手动配置切换失败", ex)
                    toast("配置已保存，但续期失败：${ex.message}；可重新扫码绑定")
                }
            } else {
                toast("手动配置已保存，下次扫码将使用该设备身份")
            }
        }
    }

    /** 保存当前登录二维码到系统相册，方便无法同时扫码时用其他设备扫码 */
    fun saveQrToGallery() {
        val url = _state.value.qr.qrUrl
        if (url.isBlank()) {
            toast("当前没有可保存的二维码")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { QrImageSaver.saveToGallery(getApplication(), url) }
                .onSuccess {
                    Diag.log("QR", "二维码已保存到相册")
                    toast("二维码已保存到相册")
                }
                .onFailure { e ->
                    Diag.error("QR", "保存二维码失败", e)
                    toast("保存失败：${e.message ?: "未知错误"}")
                }
        }
    }

    /** 收集脱敏后的登录/同步调试信息，供用户复制给开发者排查 */
    suspend fun buildDebugReport(): String {
        val s = _state.value
        val auth = runCatching { credentials.load() }.getOrNull()
        return formatDebugReport(s, auth)
    }

    /** 导出本地原始字段快照（车辆状态 iid、data_page 统计、行程详情字段），用于核对指标口径 */
    suspend fun buildDataSnapshot(): String = withContext(Dispatchers.IO) {
        val json = Json { ignoreUnknownKeys = true; isLenient = true }
        fun parse(raw: String?): JsonObject? =
            raw?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
        val sb = StringBuilder()
        sb.appendLine("=== 米车助手本地字段快照 v${AppInfo.VERSION_NAME} ===")
        val statusObj = parse(runCatching { repo.rawRecords(Sources.STATUS, 1, 0).firstOrNull() }.getOrNull()?.rawJson)
        val iids = statusObj?.arr("iids")?.filterIsInstance<JsonObject>().orEmpty()
        sb.appendLine("--- refreshResults.iids (${iids.size}) ---")
        iids.forEach { item ->
            val v = item["value"]?.toString()?.trim('"').orEmpty()
            sb.appendLine("${item.str("iid") ?: "?"} = $v @ ${item.str("timestamp") ?: ""}")
        }
        val dp = parse(runCatching { repo.rawRecords(Sources.DATA_PAGE, 1, 0).firstOrNull() }.getOrNull()?.rawJson)
        listOf("stat", "energyStat", "noaStat").forEach { key ->
            sb.appendLine("--- data_page.$key ---")
            val obj = dp?.obj(key)
            if (obj == null) sb.appendLine("(空)")
            else obj.forEach { (k, v) -> sb.appendLine("$k = $v") }
        }
        val detail = parse(runCatching { repo.rawRecords(Sources.TRIP_DETAIL, 1, 0).firstOrNull() }.getOrNull()?.rawJson)
        sb.appendLine("--- trip_detail keys ---")
        sb.appendLine(detail?.keys?.sorted()?.joinToString(", ").orEmpty())
        sb.appendLine("--- trip_detail 能耗/NOA/评分字段 ---")
        detail?.forEach { (k, v) ->
            if (k.contains("noa", true) || k.contains("pilot", true) || k.contains("energy", true) ||
                k.contains("Performance", true) || k.contains("mileage", true)
            ) sb.appendLine("$k = $v")
        }
        sb.toString().trimEnd()
    }

    /**
     * 汇总调试 ZIP 所需的全部文本：调试报告、字段快照、环境、设置、同步游标、
     * 诊断日志、最近异常堆栈与上次崩溃记录。写入压缩包前会再次脱敏。
     */
    private suspend fun collectDebugFiles(): Triple<String, String, Map<String, String>> =
        withContext(Dispatchers.IO) {
            val app = getApplication<Application>()
            val now = System.currentTimeMillis()
            val stamp = DebugArchive.stamp(now)
            val time = DebugArchive.readableTime(now)
            val s = _state.value
            val auth = runCatching { credentials.load() }.getOrNull()
            val settings = runCatching { settingsRepo.current() }.getOrNull() ?: s.settings
            val cursor = runCatching { syncEngine.loadCursor() }.getOrNull()
            val files = linkedMapOf<String, String>()
            val pacer = client.pacer.snapshot()
            val crash = CrashStore.read(app)?.takeIf { it.isNotBlank() }
            val errors = Diag.errors.value
            val logStats = DiagLogFiles.statsText(now)
            val requestSummary = ApiTrace.summaryText()
            val cursorOrNull = cursor
            files["diagnosis.txt"] = DebugArchive.diagnosisText(
                DebugArchive.DiagnosisInput(
                    now = now,
                    bound = s.bound,
                    hasLocalData = s.hasLocalData,
                    sync = s.syncState,
                    cursor = cursorOrNull,
                    errorCount = errors.size,
                    lastErrorSummary = errors.lastOrNull()?.let { "${it.tag}: ${it.message}" }.orEmpty(),
                    hasCrash = crash != null,
                    requestSummary = requestSummary,
                    pacer = pacer,
                    logStats = logStats
                )
            )
            files["debug-report.txt"] = formatDebugReport(s, auth)
            files["environment.txt"] = DebugArchive.environmentText(now)
            files["sync-status.txt"] = cursor?.let { DebugArchive.cursorText(it) } ?: "暂无同步游标"
            files["pacer-status.txt"] = DebugArchive.pacerText(pacer, now)
            files["request-trace.txt"] = ApiTrace.text()
            files["settings.txt"] = DebugArchive.settingsText(settings)
            files["data-snapshot.txt"] = buildDataSnapshot()
            files["diag-log.txt"] = Diag.text().ifBlank { "暂无日志" }
            // 持久化日志按天落盘且限制保留天数，这里只带最近若干文件（尾部截取），ZIP 会再次脱敏
            DiagLogFiles.exportResults().forEach { log ->
                val banner = if (log.truncated) "（仅保留最近 ${log.content.length} 字符）\n" else ""
                files["logs/${log.name}"] = banner + log.content
            }
            files["errors.txt"] = Diag.errorsText()
            crash?.let { files["last-crash.txt"] = it }
            files["README.txt"] = DebugArchive.readme(time, files.keys.toList())
            Triple(stamp, time, files)
        }

    /** 生成脱敏后的调试 ZIP（返回文件名与字节） */
    suspend fun buildDebugZip(): Pair<String, ByteArray> = withContext(Dispatchers.IO) {
        val (stamp, _, files) = collectDebugFiles()
        DebugArchive.fileName(stamp) to DebugArchive.pack(files)
    }

    /** 导出调试 ZIP 到用户通过系统文件选择器指定的位置 */
    fun exportDebugBundle(uri: Uri) {
        _state.update { it.copy(busyMessage = "正在生成调试压缩包…") }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val app = getApplication<Application>()
                val (name, bytes) = buildDebugZip()
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: throw IllegalStateException("无法写入目标文件")
                Diag.log("DEBUG", "导出调试包 $name bytes=${bytes.size}")
                bytes.size
            }.onSuccess {
                _state.update { it.copy(busyMessage = null) }
                toast("调试压缩包已导出（已脱敏），可直接发给开发者排查")
            }.onFailure { e ->
                _state.update { it.copy(busyMessage = null) }
                Diag.error("DEBUG", "导出调试包失败", e)
                toast("导出失败：${e.message ?: "未知错误"}")
            }
        }
    }

    /** 生成调试 ZIP 并通过系统分享面板发送（缓存目录 + FileProvider） */
    fun shareDebugBundle() {
        _state.update { it.copy(busyMessage = "正在生成调试压缩包…") }
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val app = getApplication<Application>()
                val (name, bytes) = buildDebugZip()
                name to DebugShare.prepareUri(app, name, bytes)
            }
            withContext(Dispatchers.Main) {
                _state.update { it.copy(busyMessage = null) }
                result.onSuccess { (name, uri) ->
                    val app = getApplication<Application>()
                    runCatching { app.startActivity(DebugShare.buildShareIntent(uri, name)) }
                        .onSuccess { Diag.log("DEBUG", "分享调试包 $name uri=$uri") }
                        .onFailure { e ->
                            Diag.error("DEBUG", "打开调试包分享面板失败", e)
                            toast("无法打开分享面板：${e.message}")
                        }
                }.onFailure { e ->
                    Diag.error("DEBUG", "生成调试包失败", e)
                    toast("生成调试包失败：${e.message ?: "未知错误"}")
                }
            }
        }
    }

    /** 清空调试日志（内存与本地持久化文件）、异常记录、请求追踪与上次崩溃记录 */
    fun clearDebugData() {
        Diag.clear()
        ApiTrace.clear()
        runCatching { CrashStore.clear(getApplication()) }
    }

    fun logout() {
        qrSession.clear()
        credentials.clear()
        KeepAliveService.stop(getApplication())
        container.realtimePoller.onDisabled()
        // 退出登录只清除凭据，本地历史数据仍可离线查看；无本地数据时回到登录页
        _state.update { it.copy(bound = false, qr = QrState(), globalError = null) }
    }

    fun dismissError() {
        _state.update { it.copy(globalError = null) }
    }

    // 设置
    fun setTheme(v: String) = launchIo { settingsRepo.setTheme(v) }
    fun setMapEnabled(v: Boolean) = launchIo { settingsRepo.setMapEnabled(v) }
    fun setMapProvider(v: String) = launchIo { settingsRepo.setMapProvider(v) }
    fun setAmapKey(v: String) = launchIo { settingsRepo.setAmapKey(v) }
    fun setAmapPrivacyAgreed(v: Boolean) = launchIo { settingsRepo.setAmapPrivacyAgreed(v) }
    fun setReplayEnabled(v: Boolean) = launchIo { settingsRepo.setReplayEnabled(v) }
    fun setAutoSyncEnabled(v: Boolean) = launchIo { settingsRepo.setAutoSyncEnabled(v) }
    fun setSyncIntervalMinutes(v: Long) = launchIo {
        val normalized = RealtimePolicy.normalizeSyncIntervalMinutes(v)
        settingsRepo.setSyncIntervalMinutes(normalized)
        toast("自动同步间隔已设为 ${formatSyncInterval(normalized)}")
    }

    fun setRealtimeEnabled(v: Boolean) {
        launchIo {
            settingsRepo.setRealtimeEnabled(v)
            if (!v) container.realtimePoller.onDisabled()
            toast(if (v) "已开启实时状态轮询" else "已关闭实时状态轮询")
        }
    }

    fun setRealtimeIntervalSeconds(v: Long) {
        launchIo {
            val normalized = RealtimePolicy.normalizeIntervalSeconds(v)
            settingsRepo.setRealtimeIntervalSeconds(normalized)
            toast("实时刷新间隔已设为 ${formatRealtimeInterval(normalized)}")
        }
    }

    fun setNotifyEnabled(v: Boolean) {
        launchIo {
            settingsRepo.setNotifyEnabled(v)
            if (!v) container.realtimePoller.onNotificationsDisabled()
            toast(if (v) "已开启车辆异常通知" else "已关闭车辆异常通知")
        }
    }

    fun setNotifyCategory(category: AlertCategory, v: Boolean) {
        launchIo {
            when (category) {
                AlertCategory.LOCK -> settingsRepo.setNotifyLock(v)
                AlertCategory.DOOR -> settingsRepo.setNotifyDoor(v)
                AlertCategory.WINDOW -> settingsRepo.setNotifyWindow(v)
                AlertCategory.TIRE -> settingsRepo.setNotifyTire(v)
            }
            if (!v) VehicleNotifications.cancelAlert(getApplication(), category)
        }
    }

    fun setKeepAliveEnabled(v: Boolean) {
        launchIo {
            settingsRepo.setKeepAliveEnabled(v)
            toast(if (v) "已开启后台保活，建议同时允许忽略电池优化" else "已关闭后台保活")
        }
    }

    private fun formatSyncInterval(minutes: Long): String = when {
        minutes >= 60 && minutes % 60 == 0L -> "${minutes / 60} 小时"
        minutes >= 60 -> "${minutes / 60} 小时 ${minutes % 60} 分钟"
        else -> "$minutes 分钟"
    }

    private fun formatRealtimeInterval(seconds: Long): String = when {
        seconds >= 3600 && seconds % 3600 == 0L -> "${seconds / 3600} 小时"
        seconds >= 60 && seconds % 60 == 0L -> "${seconds / 60} 分钟"
        else -> "$seconds 秒"
    }

    /** 保存分时电价配置（慢充/快充时段与电价） */
    fun saveTariff(config: TariffConfig) = launchIo {
        settingsRepo.setTariff(config)
        toast("电价设置已保存")
    }

    /** 保存自定义布局（模块 / 卡片组 / 卡片）；先乐观更新界面，写入失败回滚 */
    fun saveLayout(config: LayoutConfig) {
        val previous = _state.value.settings.layout
        val next = LayoutOps.normalize(config)
        _state.update { it.copy(settings = it.settings.copy(layout = next)) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { settingsRepo.setLayout(next) }
                .onFailure { e ->
                    Diag.error("SETTINGS", "保存布局失败", e)
                    _state.update { it.copy(settings = it.settings.copy(layout = previous)) }
                    toast("保存布局失败：${e.message ?: "未知错误"}")
                }
        }
    }

    /** 恢复默认布局 */
    fun resetLayout() {
        saveLayout(LayoutConfig.default())
        toast("已恢复默认布局")
    }

    /** 界面提示 */
    fun notify(message: String) = toast(message)

    /** 设置/清除单条充电记录的实际电费（null 表示清除，回退估算） */
    fun setActualFee(key: String, amount: Double?) {
        val current = _state.value.settings.actualFees
        val updated = if (amount == null) current - key else current + (key to amount)
        // 乐观更新让卡片与统计立即刷新；写入失败再回滚
        _state.update { it.copy(settings = it.settings.copy(actualFees = updated)) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { settingsRepo.setActualFees(updated) }
                .onSuccess { toast(if (amount == null) "已清除实际电费，回退估算" else "已保存实际电费") }
                .onFailure { e ->
                    Diag.error("SETTINGS", "保存实际电费失败", e)
                    _state.update { it.copy(settings = it.settings.copy(actualFees = current)) }
                    toast("保存失败：${e.message ?: "未知错误"}")
                }
        }
    }

    /** 顶栏眼睛按钮：一键切换隐私模式（闭眼脱敏车牌/地址，睁眼显示完整信息） */
    fun togglePrivacyMode() {
        val target = !_state.value.settings.privacyMode
        // 先乐观更新图标状态，保证点击反馈即时；写入失败再回滚
        _state.update { it.copy(settings = it.settings.copy(privacyMode = target)) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { settingsRepo.setPrivacyMode(target) }
                .onSuccess {
                    toast(
                        if (target) "隐私模式已开启：车牌与地址已脱敏"
                        else "隐私模式已关闭：显示完整车牌与地址"
                    )
                }
                .onFailure { e ->
                    Diag.error("SETTINGS", "切换隐私模式失败", e)
                    _state.update { it.copy(settings = it.settings.copy(privacyMode = !target)) }
                    toast("切换隐私模式失败：${e.message ?: "未知错误"}")
                }
        }
    }

    private fun launchIo(block: suspend () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { block() }.onFailure {
                Diag.error("SETTINGS", "保存设置失败", it)
                toast(it.message ?: "保存失败")
            }
        }
    }

    // 原始记录
    fun loadRecords(source: String) {
        _state.update { it.copy(recordSource = source, recordsLoading = true) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val rows = repo.rawRecords(source, PAGE_SIZE, 0)
                val total = repo.countBySource(source)
                _state.update { it.copy(records = rows, recordTotal = total, recordsLoading = false) }
            }.onFailure { e ->
                _state.update { it.copy(recordsLoading = false, globalError = e.message) }
            }
        }
    }

    /** 探测 refreshResults 的未知 iid：按表达式解析后请求，只展示结果不写入本地记录 */
    fun probeIids(expression: String) {
        val iids = IidProbe.parse(expression)
        if (iids.isEmpty()) {
            _state.update {
                it.copy(
                    iidProbe = IidProbeState(
                        expression = expression,
                        error = "请输入有效的 iid 或范围，例如 13.1.8-13.1.10"
                    )
                )
            }
            return
        }
        if (_state.value.iidProbe.loading) return
        _state.update {
            it.copy(iidProbe = IidProbeState(loading = true, expression = expression, requested = iids))
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val auth = credentials.load() ?: throw IllegalStateException("尚未登录，请先扫码登录")
                val vid = _state.value.dashboard?.vehicle?.vid?.takeIf { it.isNotBlank() }
                    ?: runCatching { syncEngine.loadCursor()?.vid }.getOrNull().orEmpty()
                if (vid.isBlank()) throw IllegalStateException("未获取到车辆 vid，请先同步")
                val resp = client.getRefreshResults(auth, vid, iids)
                val data = resp.obj("data")
                val items = data?.arr("iids")?.filterIsInstance<JsonObject>().orEmpty().mapNotNull { o ->
                    val iid = o.str("iid") ?: return@mapNotNull null
                    IidProbeItem(
                        iid = iid,
                        value = o.str("value") ?: "null",
                        timestamp = o.long("timestamp")?.let { TimeUtil.parseTime(it) },
                        known = Constants.REFRESH_IIDS.contains(iid)
                    )
                }
                val raw = data?.toString() ?: resp.toString()
                _state.update {
                    it.copy(
                        iidProbe = IidProbeState(
                            expression = expression,
                            requested = iids,
                            items = items,
                            rawJson = raw
                        )
                    )
                }
                Diag.log("PROBE", "iids=${iids.size} returned=${items.size}")
            }.onFailure { e ->
                Diag.error("PROBE", "iid 探测失败", e)
                _state.update {
                    it.copy(iidProbe = it.iidProbe.copy(loading = false, error = e.message ?: "探测失败"))
                }
            }
        }
    }

    fun loadMoreRecords() {
        val s = _state.value
        if (s.recordsLoading) return
        _state.update { it.copy(recordsLoading = true) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val rows = repo.rawRecords(s.recordSource, PAGE_SIZE, s.records.size)
                _state.update { it.copy(records = it.records + rows, recordsLoading = false) }
            }.onFailure { e ->
                _state.update { it.copy(recordsLoading = false, globalError = e.message) }
            }
        }
    }

    // 导入导出
    /**
     * 导出备份为 zip：password 非空时 AES-256 加密，留空仅普通压缩（内含与网页版兼容的 JSON）。
     * sanitized=true 时导出脱敏分析备份（隐藏车牌、VIN、地址、坐标等，不能导入恢复）。
     */
    fun exportTo(uri: Uri, password: String? = null, sanitized: Boolean = false) {
        val encrypt = !password.isNullOrBlank()
        _state.update {
            it.copy(
                busyMessage = when {
                    sanitized -> "正在生成脱敏分析备份…"
                    encrypt -> "正在加密导出备份…"
                    else -> "正在压缩导出备份…"
                }
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val app = getApplication<Application>()
                val raw = repo.exportJson(settingsRepo.exportBackupJson())
                val text = if (sanitized) BackupSanitizer.sanitizeJson(raw) else raw
                val bytes = BackupArchive.pack(text, password)
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: throw IllegalStateException("无法写入目标文件")
                Diag.log("BACKUP", "export zip bytes=${bytes.size} encrypted=$encrypt sanitized=$sanitized")
            }.onSuccess {
                _state.update { it.copy(busyMessage = null) }
                toast(
                    when {
                        sanitized -> "脱敏分析备份已导出（仅供分析，不能导入恢复）"
                        encrypt -> "加密备份已导出（请妥善保存解压密码）"
                        else -> "备份已导出"
                    }
                )
            }.onFailure { e ->
                _state.update { it.copy(busyMessage = null) }
                Diag.error("BACKUP", "导出备份失败", e)
                toast("导出失败：${e.message}")
            }
        }
    }

    /**
     * 导入备份：兼容旧版纯 JSON 与 zip（可选 AES 加密）。
     * 若 zip 已加密且未提供密码，进入密码输入状态；密码错误则提示重试。
     */
    fun importFrom(uri: Uri, password: String? = null) {
        _state.update {
            it.copy(
                busyMessage = if (!password.isNullOrBlank()) "正在解密并导入备份…" else "正在导入备份…",
                importPasswordError = null
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val app = getApplication<Application>()
                val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("无法读取文件")
                val text = BackupArchive.unpack(bytes, password)
                if (BackupSanitizer.isSanitized(text)) {
                    throw BackupFormatException("这是脱敏分析备份，不能导入恢复，请使用未脱敏的完整备份")
                }
                val res = repo.importJson(text)
                val settingsRestored = settingsRepo.importBackupJson(text)
                Triple(res, settingsRestored, settingsRepo.current())
            }.onSuccess { (res, settingsRestored, restoredSettings) ->
                pendingImportUri = null
                _state.update {
                    it.copy(
                        settings = restoredSettings,
                        busyMessage = null,
                        importPasswordPrompt = false,
                        importPasswordError = null
                    )
                }
                val msg = buildString {
                    if (res.imported > 0 || res.failed > 0) append(res.message)
                    if (settingsRestored) {
                        if (isNotEmpty()) append("，")
                        append("已恢复本地设置")
                    }
                    if (isEmpty()) append(res.message)
                }
                Diag.log("BACKUP", "import done ${res.message} settingsRestored=$settingsRestored")
                toast(msg)
                reloadAllLoaded()
                // 若本地此前无数据但已导入，刷新离线数据状态
                if (res.imported > 0) {
                    _state.update { it.copy(hasLocalData = true) }
                }
            }.onFailure { e ->
                when (e) {
                    is BackupPasswordRequiredException -> {
                        pendingImportUri = uri
                        _state.update {
                            it.copy(
                                busyMessage = null,
                                importPasswordPrompt = true,
                                importPasswordError = null
                            )
                        }
                        toast("压缩包已加密，请输入解压密码")
                    }
                    is BackupWrongPasswordException -> {
                        pendingImportUri = uri
                        _state.update {
                            it.copy(
                                busyMessage = null,
                                importPasswordPrompt = true,
                                importPasswordError = e.message ?: "解压密码错误"
                            )
                        }
                        toast("解压密码错误，请重试")
                    }
                    else -> {
                        pendingImportUri = null
                        _state.update {
                            it.copy(
                                busyMessage = null,
                                importPasswordPrompt = false,
                                importPasswordError = null
                            )
                        }
                        val msg = if (e is BackupFormatException) e.message else e.message
                        Diag.error("BACKUP", "导入备份失败", e)
                        toast("导入失败：${msg ?: "未知错误"}")
                    }
                }
            }
        }
    }

    /** 提交导入密码：复用已选择的备份文件重新读取 */
    fun submitImportPassword(password: String) {
        if (password.isBlank()) {
            _state.update { it.copy(importPasswordError = "请输入解压密码") }
            return
        }
        val uri = pendingImportUri
        if (uri == null) {
            _state.update { it.copy(importPasswordPrompt = false, importPasswordError = null) }
            toast("请重新选择备份文件")
            return
        }
        importFrom(uri, password)
    }

    fun cancelImportPassword() {
        pendingImportUri = null
        _state.update { it.copy(importPasswordPrompt = false, importPasswordError = null) }
    }

    /** 通过系统分享面板分享当前安装包（米车助手-v版本号.apk） */
    fun shareApk() {
        val app = getApplication<Application>()
        _state.update { it.copy(busyMessage = "正在准备分享安装包…") }
        viewModelScope.launch(Dispatchers.IO) {
            val prepared = runCatching { ApkShare.prepareUri(app) }
            withContext(Dispatchers.Main) {
                _state.update { it.copy(busyMessage = null) }
                prepared.onSuccess { uri ->
                    runCatching { app.startActivity(ApkShare.buildShareIntent(app, uri)) }
                        .onSuccess { Diag.log("SHARE", "apk=${ApkShare.shareFileName()} uri=$uri") }
                        .onFailure { e ->
                            Diag.error("SHARE", "打开安装包分享面板失败", e)
                            toast("无法打开分享面板：${e.message}")
                        }
                }.onFailure { e ->
                    Diag.error("SHARE", "准备分享安装包失败", e)
                    toast("准备安装包失败：${e.message}")
                }
            }
        }
    }

    fun clearData() {
        _state.update { it.copy(busyMessage = "正在清空本地数据…") }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repo.clearData() }
                .onSuccess {
                    tripsJob?.cancel()
                    tracksJob?.cancel()
                    tripsLoadedAt = 0L
                    tracksLoadedAt = 0L
                    tripsRefreshPending = false
                    tracksRefreshPending = false
                    _state.update {
                        it.copy(
                            busyMessage = null,
                            dashboard = null,
                            trips = null,
                            tripsLoading = false,
                            tripsDetailsLoadingMore = false,
                            tripsTracksLoading = false,
                            tripsTracksLoaded = false,
                            charging = null,
                            efficiency = null,
                            status = null,
                            selectedTripId = "",
                            selectedTripData = null,
                            records = emptyList(),
                            recordTotal = 0,
                            hasLocalData = false
                        )
                    }
                    toast("本地数据已清空")
                    if (_state.value.bound) {
                        loadDashboardInternal()
                        loadStatusInternal()
                    }
                }
                .onFailure { e ->
                    Diag.error("DATA", "清空本地数据失败", e)
                    _state.update { it.copy(busyMessage = null) }
                    toast("清空失败：${e.message}")
                }
        }
    }

    fun clearError() {
        _state.update { it.copy(globalError = null) }
    }

    companion object {
        const val PAGE_SIZE = 50
        /** 行程页首批详情条数：只解析这些即可上屏 */
        const val TRIPS_FIRST_BATCH = 60
        /** 其余详情的后台分批大小 */
        const val TRIP_CHUNK = 200
    }

    // ---------- 应用更新检查 ----------

    /**
     * 每天首次启动 / 回到前台跨天时自动检查一次：
     * 成功发现新版本且未被忽略、未在当天被延后时，优先发送更新通知；
     * 没有通知权限时直接弹出更新框，避免错过提醒。
     */
    fun onAppForegrounded() {
        if (autoUpdateJob?.isActive == true) return
        autoUpdateJob = viewModelScope.launch(Dispatchers.IO) {
            val today = UpdatePolicy.today()
            val prefs = runCatching { settingsRepo.updatePromptState() }.getOrNull() ?: return@launch
            if (prefs.lastCheckDay == today) return@launch
            runCatching { settingsRepo.setUpdateLastCheckDay(today) }
            updateChecker.check()
                .onSuccess { info ->
                    if (info == null) return@onSuccess
                    if (!UpdatePolicy.shouldAutoPrompt(
                            remoteVersion = info.version,
                            ignoredVersion = prefs.ignoredVersion,
                            snoozeVersion = prefs.snoozeVersion,
                            snoozeDay = prefs.snoozeDay,
                            today = today
                        )
                    ) return@onSuccess
                    val app = getApplication<Application>()
                    if (UpdateNotifier.canPost(app)) {
                        UpdateNotifier.notifyUpdate(app, info)
                    } else {
                        _state.update { it.copy(updateDialog = info) }
                    }
                }
                .onFailure { e -> Diag.log("UPDATE", "自动检查更新失败：${e.message}") }
        }
    }

    /** 设置→关于→检查更新：手动检查忽略忽略/延后状态，发现新版本直接弹出更新框 */
    fun checkUpdateManual() {
        if (_state.value.updateChecking) return
        _state.update { it.copy(updateChecking = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val today = UpdatePolicy.today()
            runCatching { settingsRepo.setUpdateLastCheckDay(today) }
            val result = updateChecker.check()
            _state.update { it.copy(updateChecking = false) }
            result
                .onSuccess { info ->
                    if (info == null) {
                        toast("当前已是最新版本 v${AppInfo.VERSION_NAME}")
                    } else {
                        UpdateNotifier.cancelUpdate(getApplication())
                        _state.update { it.copy(updateDialog = info) }
                    }
                }
                .onFailure { e ->
                    Diag.log("UPDATE", "手动检查更新失败：${e.message}")
                    toast("检查更新失败，请检查网络后重试")
                }
        }
    }

    /** 点击更新通知后弹出更新框 */
    fun showUpdateFromNotification(info: UpdateInfo) {
        UpdateNotifier.cancelUpdate(getApplication())
        _state.update { it.copy(updateDialog = info) }
    }

    fun dismissUpdateDialog() {
        _state.update { it.copy(updateDialog = null) }
    }

    /** 开发者调试：不依赖 GitHub 发布，直接弹出模拟更新框预览样式 */
    fun showSimulatedUpdateDialog() {
        val sim = UpdateInfo(
            version = "1.14.0",
            notes = "优化多车切换与总览大框体验，修复若干细节问题。\n提升数据同步稳定性与轨迹加载速度。",
            htmlUrl = AppInfo.RELEASES_URL,
            simulated = true
        )
        Diag.log("DEV", "触发模拟更新弹框 v${sim.version}（仅预览，不写入提醒状态）")
        _state.update { it.copy(updateDialog = sim) }
    }

    /** 忽略本次更新：记录该版本，后续自动检查不再提醒；出现更高版本时恢复提醒 */
    fun ignoreUpdate(info: UpdateInfo) {
        if (info.simulated) {
            _state.update { it.copy(updateDialog = null) }
            toast("模拟预览：已忽略 v${info.version}")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { settingsRepo.setUpdateIgnoredVersion(info.version) }
            UpdateNotifier.cancelUpdate(getApplication())
            _state.update { it.copy(updateDialog = null) }
            toast("已忽略 v${info.version}，有更高版本时会再次提醒")
        }
    }

    /** 下次提醒：仅当天抑制，次日自动检查时会重新检查并提醒（有新版本也会提示新版本） */
    fun snoozeUpdate(info: UpdateInfo) {
        if (info.simulated) {
            _state.update { it.copy(updateDialog = null) }
            toast("模拟预览：已延后提醒")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val today = UpdatePolicy.today()
            runCatching { settingsRepo.setUpdateSnooze(info.version, today) }
            UpdateNotifier.cancelUpdate(getApplication())
            _state.update { it.copy(updateDialog = null) }
            toast("已延后提醒，明天检查更新时会再次提示")
        }
    }

    /** 更新：打开 GitHub Release 下载页 */
    fun openUpdatePage(info: UpdateInfo) {
        if (info.simulated) {
            _state.update { it.copy(updateDialog = null) }
            toast("模拟预览：实际更新会打开 GitHub Release 下载页")
            return
        }
        val url = info.htmlUrl.ifBlank { AppInfo.RELEASES_URL }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { getApplication<Application>().startActivity(intent) }
            .onSuccess {
                UpdateNotifier.cancelUpdate(getApplication())
                _state.update { it.copy(updateDialog = null) }
            }
            .onFailure { toast("无法打开更新页面") }
    }
}
