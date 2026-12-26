package com.ldstudio.micarassistant.data.sync

import android.os.SystemClock
import com.ldstudio.micarassistant.core.ApiTrace
import com.ldstudio.micarassistant.core.Constants
import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.core.Sources
import com.ldstudio.micarassistant.core.SyncPhases
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.core.arr
import com.ldstudio.micarassistant.core.long
import com.ldstudio.micarassistant.core.num
import com.ldstudio.micarassistant.core.obj
import com.ldstudio.micarassistant.core.str
import com.ldstudio.micarassistant.data.local.MicarDatabase
import com.ldstudio.micarassistant.data.local.RawRecordEntity
import com.ldstudio.micarassistant.data.local.SyncStateEntity
import com.ldstudio.micarassistant.data.local.VehicleEntity
import com.ldstudio.micarassistant.data.remote.ApiBusinessException
import com.ldstudio.micarassistant.data.remote.ApiProfile
import com.ldstudio.micarassistant.data.remote.AuthExpiredException
import com.ldstudio.micarassistant.data.remote.NotBoundException
import com.ldstudio.micarassistant.data.remote.RateLimitException
import com.ldstudio.micarassistant.data.remote.SyncRetryableException
import com.ldstudio.micarassistant.data.remote.XiaomiAuth
import com.ldstudio.micarassistant.data.remote.XiaomiClient
import com.ldstudio.micarassistant.data.remote.XiaomiException
import com.ldstudio.micarassistant.data.secure.CredentialStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

@Serializable
data class SyncCursor(
    val phase: String = SyncPhases.CARS,
    val vid: String = "",
    val months: List<String> = emptyList(),
    val monthIdx: Int = 0,
    val chargeMonths: List<String> = emptyList(),
    val chargeIdx: Int = 0,
    val doneChargeMonths: List<String> = emptyList(),
    val activeDays: List<String> = emptyList(),
    val dayIdx: Int = 0,
    val pendingTrips: List<String> = emptyList(),
    /** 进入详情阶段时的待补总数（用于进度条，完成后清零） */
    val detailTotal: Int = 0,
    val emptyDays: List<String> = emptyList(),
    /** 行程详情/轨迹拉取失败次数（跨同步累计，达到上限后跳过） */
    val tripAttempts: Map<String, Int> = emptyMap(),
    /** 连续失败超过上限而暂时跳过的行程 id -> 跳过时间（24 小时后自动重试） */
    val skippedTrips: Map<String, Long> = emptyMap(),
    val lastRun: Long? = null,
    val lastOk: Long? = null,
    val lastError: String? = null,
    val records: Int = 0,
    /** 游标修复版本：低于当前值的旧版游标会在下次同步前重置为完整巡检，修复历史缺失与陈旧缓存 */
    val repairVersion: Int = 0
)

/** 当前游标修复版本，升级后自动清理旧版残留的 emptyDays/pending 状态并跑一轮完整巡检 */
internal const val CURSOR_REPAIR_VERSION = 1

/** 旧版游标没有 repairVersion，升级后重置为完整巡检并清空陈旧缓存；当前版本原样返回 */
internal fun normalizeCursor(c: SyncCursor): SyncCursor {
    if (c.repairVersion >= CURSOR_REPAIR_VERSION) return c
    return c.copy(
        phase = SyncPhases.CARS,
        monthIdx = 0,
        chargeIdx = 0,
        doneChargeMonths = emptyList(),
        activeDays = emptyList(),
        dayIdx = 0,
        pendingTrips = emptyList(),
        detailTotal = 0,
        emptyDays = emptyList(),
        tripAttempts = emptyMap(),
        skippedTrips = emptyMap(),
        repairVersion = CURSOR_REPAIR_VERSION,
        lastError = null
    )
}

/** 月度统计已确认有里程的活跃日不应再被 emptyDays 跳过 */
internal fun clearActiveFromEmptyDays(emptyDays: List<String>, activeDays: List<String>): List<String> {
    if (emptyDays.isEmpty() || activeDays.isEmpty()) return emptyDays
    val active = activeDays.toSet()
    return emptyDays.filter { it !in active }
}

/** 是否存在未完成的同步进度或待修复的旧版游标（用于进程被杀后自动续跑） */
internal fun cursorNeedsWork(c: SyncCursor): Boolean =
    c.repairVersion < CURSOR_REPAIR_VERSION ||
        c.phase != SyncPhases.CARS ||
        c.pendingTrips.isNotEmpty() ||
        c.monthIdx > 0 ||
        c.chargeIdx > 0 ||
        c.dayIdx > 0

data class SyncUiState(
    val running: Boolean = false,
    val phase: String = SyncPhases.CARS,
    val message: String = "",
    val records: Int = 0,
    val lastOk: Long? = null,
    val lastRun: Long? = null,
    val lastError: String? = null,
    val completed: Boolean = false,
    /** 阶段序号、当前阶段内进度与整体进度 */
    val progress: SyncProgress = SyncProgress(),
    /** 本次同步开始时间（毫秒时间戳，0 表示未在同步） */
    val startedAt: Long = 0L
)

data class SyncRunResult(
    val completed: Boolean,
    val busy: Boolean = false,
    val cursor: SyncCursor
)

class SyncEngine(
    private val db: MicarDatabase,
    private val client: XiaomiClient,
    private val credentials: CredentialStore
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()
    private val rawDao = db.rawRecordDao()
    private val stateDao = db.syncStateDao()
    private val vehicleDao = db.vehicleDao()

    private val _state = MutableStateFlow(SyncUiState())
    val state: StateFlow<SyncUiState> = _state.asStateFlow()

    fun hasAuth(): Boolean = credentials.load() != null

    suspend fun hasPendingWork(): Boolean = cursorNeedsWork(loadCursor())

    fun currentAuth(): XiaomiAuth? = credentials.load()

    suspend fun loadCursor(): SyncCursor {
        val raw = stateDao.get(CURSOR_KEY) ?: return SyncCursor()
        return runCatching { json.decodeFromString<SyncCursor>(raw) }.getOrDefault(SyncCursor())
    }

    private suspend fun saveCursor(cursor: SyncCursor) {
        stateDao.put(SyncStateEntity(CURSOR_KEY, json.encodeToString(cursor), System.currentTimeMillis()))
    }

    private suspend fun exists(source: String, bizKey: String): Boolean = rawDao.byKey(source, bizKey) != null

    private fun formatDate(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val s = raw.trim()
        if (Regex("^\\d{8}$").matches(s)) return "${s.take(4)}-${s.substring(4, 6)}-${s.substring(6, 8)}"
        if (Regex("^\\d{6}$").matches(s)) return "${s.take(4)}-${s.substring(4, 6)}"
        if (Regex("^\\d{4}-\\d{2}-\\d{2}").containsMatchIn(s)) return s.take(10)
        if (Regex("^\\d{4}-\\d{2}$").matches(s)) return s
        val t = TimeUtil.parseTime(s) ?: return null
        return TimeUtil.formatDate(t)
    }

    private fun metaFor(source: String, obj: JsonObject, vid: String?): Pair<String, String?> {
        val d = obj.obj("data") ?: obj
        var bizKey = ""
        var occurredOn: String? = null
        when (source) {
            Sources.CARS -> {
                bizKey = client.decodeVid(obj).ifBlank {
                    obj.str("carPlate") ?: obj.str("carName") ?: ""
                }
            }
            Sources.TRIP_MONTHS -> bizKey = "catalog"
            Sources.MONTH_STATS -> {
                bizKey = obj.str("month") ?: d.str("month") ?: vid ?: ""
                occurredOn = formatDate(bizKey)
            }
            Sources.DATA_PAGE -> bizKey = "summary"
            Sources.TRIP_LIST -> {
                val rawDay = obj.str("dayStr") ?: obj.str("tripId") ?: ""
                bizKey = TimeUtil.compactKey(rawDay).ifBlank { rawDay }
                occurredOn = formatDate(obj.str("dayStr") ?: obj.str("tripStartTime") ?: obj.str("startTime"))
            }
            Sources.TRIP_DETAIL, Sources.TRIP_TRACK -> {
                bizKey = obj.str("tripId") ?: d.str("tripId") ?: ""
                occurredOn = formatDate(obj.str("tripStartTime") ?: obj.str("startTime") ?: obj.str("createTime"))
            }
            Sources.CHARGE_MONTHS -> bizKey = "months"
            Sources.CHARGE_MONTH -> {
                bizKey = obj.str("month") ?: ""
                occurredOn = formatDate(bizKey)
            }
            Sources.CHARGE_RECORD -> {
                bizKey = obj.str("chargeId") ?: "${obj.str("startTime")}_${obj.str("energy")}"
                occurredOn = formatDate(obj.str("startTime"))
            }
            Sources.PARKING -> bizKey = "parking"
            Sources.STATUS -> bizKey = "latest"
            else -> {
                for (k in listOf("tripId", "chargeId", "id", "recordId", "month", "date")) {
                    val v = obj.str(k)
                    if (!v.isNullOrBlank()) {
                        bizKey = v
                        break
                    }
                }
                occurredOn = formatDate(
                    obj.str("date") ?: obj.str("startTime") ?: obj.str("day")
                        ?: obj.str("month") ?: obj.str("statisticsMonth")
                )
            }
        }
        if (bizKey.isBlank()) bizKey = "${vid ?: ""}:${occurredOn ?: UUID.randomUUID()}"
        return bizKey to occurredOn
    }

    suspend fun saveRaw(source: String, obj: JsonObject, vid: String? = null): String {
        val (bizKey, occurredOn) = metaFor(source, obj, vid)
        val now = System.currentTimeMillis()
        rawDao.upsert(
            RawRecordEntity(
                source = source,
                bizKey = bizKey,
                vid = vid,
                occurredOn = occurredOn,
                rawJson = obj.toString(),
                firstSeen = now,
                updatedAt = now
            )
        )
        return bizKey
    }

    suspend fun saveRawElement(source: String, element: JsonElement, vid: String? = null) {
        if (element is JsonObject) saveRaw(source, element, vid)
    }

    suspend fun saveVehicle(car: JsonObject): String {
        val vid = client.decodeVid(car)
        if (vid.isBlank()) return ""
        val now = System.currentTimeMillis()
        vehicleDao.upsert(
            VehicleEntity(
                vid = vid,
                carModel = car.str("carModel") ?: "",
                carPlate = car.str("carPlate") ?: "",
                vin = car.str("vin") ?: "",
                rawJson = car.toString(),
                updatedAt = now
            )
        )
        return vid
    }

    private fun expandTripMonths(list: List<JsonElement>): List<String> {
        val out = mutableListOf<String>()
        for (e in list) {
            val y = e as? JsonObject ?: continue
            val year = y.str("year") ?: continue
            for (m in y.arr("months")) {
                val mv = m.toString().trim('"')
                if (mv.isNotBlank()) out.add(year + mv.padStart(2, '0'))
            }
        }
        return out.distinct().sorted()
    }

    private fun expandChargeMonths(d: JsonObject?): List<String> {
        if (d == null) return emptyList()
        val beginYear = d.long("beginYear") ?: return emptyList()
        val endYear = d.long("endYear") ?: return emptyList()
        val beginMonth = d.long("beginMonth") ?: 1L
        val endMonth = d.long("endMonth") ?: 12L
        val begin = beginYear * 12 + beginMonth
        val end = endYear * 12 + endMonth
        val out = mutableListOf<String>()
        var v = minOf(begin, end)
        while (v <= maxOf(begin, end)) {
            val y = (v - 1) / 12
            val m = ((v - 1) % 12) + 1
            out.add("$y${m.toString().padStart(2, '0')}")
            v++
        }
        return out.reversed()
    }

    private fun activeDaysFromStats(rows: List<JsonObject>): List<String> {
        val out = mutableListOf<String>()
        for (row in rows) {
            val list = row.obj("dayStats")?.arr("dayMileages") ?: continue
            for (e in list) {
                val d = e as? JsonObject ?: continue
                val date = TimeUtil.compactKey(d.str("date"))
                if (date.isNotBlank() && (d.num("mileage") ?: 0.0) > 0.0) out.add(date)
            }
        }
        return out
    }

    /**
     * 行程候选日 = 月度统计活跃日 + 最近 7 天 + 最近 TRIP_PROBE_DAYS 天。
     * 月度统计只覆盖已驱动的日期，若某天当时没同步过就会漏掉；主动探测最近若干天可把空档补回来。
     * 按日期倒序，优先修复最近的数据。
     */
    internal fun buildTripDays(active: List<String>): List<String> {
        val recent = TimeUtil.recentCompactDays(7)
        val probe = (1..Constants.TRIP_PROBE_DAYS).map { TimeUtil.compactDay(-it) }
        val cutoff = TimeUtil.compactDay(-Constants.TRIP_RETENTION_DAYS)
        return mergeTripDays(active, recent, probe, cutoff)
    }

    private fun pruneSkipped(map: Map<String, Long>): Map<String, Long> {
        val nowMs = System.currentTimeMillis()
        val fresh = map.filterValues { nowMs - it < SKIPPED_TRIP_COOLDOWN_MS }.toMutableMap()
        while (fresh.size > 200) {
            val oldest = fresh.entries.minByOrNull { it.value }?.key ?: break
            fresh.remove(oldest)
        }
        return fresh
    }

    private suspend fun tripListExists(day: String): Boolean {
        if (exists(Sources.TRIP_LIST, day)) return true
        if (day.length == 8) {
            val dashed = "${day.take(4)}-${day.substring(4, 6)}-${day.substring(6, 8)}"
            return exists(Sources.TRIP_LIST, dashed)
        }
        return false
    }

    /** 扫描本地全部行程列表，找出缺少详情或轨迹的行程 id（用于补漏） */
    private suspend fun missingTripIds(): List<String> {
        val ids = LinkedHashSet<String>()
        for (row in rawDao.bySource(Sources.TRIP_LIST, 1000)) {
            val obj = runCatching { client.parseElement(row.rawJson) as? JsonObject }.getOrNull() ?: continue
            for (t in obj.arr("carTripList")) {
                val trip = t as? JsonObject ?: continue
                val id = trip.str("tripId") ?: continue
                if (id.isNotBlank()) ids.add(id)
            }
        }
        val out = mutableListOf<String>()
        for (id in ids) {
            if (!exists(Sources.TRIP_DETAIL, id) || !exists(Sources.TRIP_TRACK, id)) out.add(id)
        }
        return out
    }

    /**
     * 统一的可重试调用：
     * - 网络异常、HTTP 5xx/业务错误按指数退避重试（最多 API_RETRY_TIMES 次）；
     * - 限流/系统繁忙类错误允许更多次尝试（API_RATE_LIMIT_RETRY_TIMES 次），
     *   实际等待由 XiaomiClient 的自适应节流器按冷却时间执行，并在界面提示等待重试；
     * - 登录态失效与未绑定立即上抛，不在这里重试。
     */
    private suspend fun <T> callWithRetry(label: String, block: suspend () -> T): T {
        var last: Exception? = null
        var genericFailures = 0
        var rateLimitFailures = 0
        val maxAttempts = maxOf(Constants.API_RETRY_TIMES, Constants.API_RATE_LIMIT_RETRY_TIMES)
        for (attempt in 1..maxAttempts) {
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthExpiredException) {
                throw e
            } catch (e: NotBoundException) {
                throw e
            } catch (e: RateLimitException) {
                last = e
                rateLimitFailures++
                if (rateLimitFailures >= Constants.API_RATE_LIMIT_RETRY_TIMES) break
                val retryNo = rateLimitFailures
                Diag.log(
                    "SYNC",
                    "$label 接口限流，自适应等待后重试 第$retryNo/${Constants.API_RATE_LIMIT_RETRY_TIMES - 1}次：${e.message}"
                )
                ApiTrace.retry(label, retryNo, e.message ?: "接口限流")
                _state.value = _state.value.copy(message = "$label 接口限流，等待后重试（$retryNo/${Constants.API_RATE_LIMIT_RETRY_TIMES - 1}）")
                delay(120L)
            } catch (e: ApiBusinessException) {
                if (e.rateLimited) {
                    last = e
                    rateLimitFailures++
                    if (rateLimitFailures >= Constants.API_RATE_LIMIT_RETRY_TIMES) break
                    val retryNo = rateLimitFailures
                    Diag.log(
                        "SYNC",
                        "$label 接口限流/繁忙，自适应等待后重试 第$retryNo/${Constants.API_RATE_LIMIT_RETRY_TIMES - 1}次：${e.message}"
                    )
                    ApiTrace.retry(label, retryNo, e.message ?: "接口限流/繁忙")
                    _state.value = _state.value.copy(message = "$label 接口限流/繁忙，等待后重试（$retryNo/${Constants.API_RATE_LIMIT_RETRY_TIMES - 1}）")
                    delay(120L)
                } else {
                    last = e
                    genericFailures++
                    if (genericFailures >= Constants.API_RETRY_TIMES) break
                    val waitMs = Constants.API_RETRY_BASE_MS * (1L shl (genericFailures - 1))
                    Diag.log("SYNC", "$label 失败 第$genericFailures/${Constants.API_RETRY_TIMES}次：${e.message}，${waitMs}ms 后重试")
                    ApiTrace.retry(label, genericFailures, e.message ?: "业务错误")
                    _state.value = _state.value.copy(message = "$label 接口异常，${waitMs}ms 后重试（第 $genericFailures 次）")
                    delay(waitMs)
                }
            } catch (e: Exception) {
                last = e
                genericFailures++
                if (genericFailures >= Constants.API_RETRY_TIMES) break
                val waitMs = Constants.API_RETRY_BASE_MS * (1L shl (genericFailures - 1))
                Diag.log("SYNC", "$label 失败 第$genericFailures/${Constants.API_RETRY_TIMES}次：${e.message}，${waitMs}ms 后重试")
                ApiTrace.retry(label, genericFailures, e.message ?: e.javaClass.simpleName)
                _state.value = _state.value.copy(message = "$label 网络/接口异常，${waitMs}ms 后重试（第 $genericFailures 次）")
                delay(waitMs)
            }
        }
        throw last ?: XiaomiException("$label 失败")
    }

    private fun emit(cursor: SyncCursor, message: String, running: Boolean = true, completed: Boolean = false) {
        val existing = _state.value
        val now = System.currentTimeMillis()
        val startedAt = if (running) {
            existing.startedAt.takeIf { existing.running && it > 0L } ?: now
        } else {
            existing.startedAt
        }
        val progress = if (completed) {
            SyncProgress(SYNC_PHASE_COUNT, SYNC_PHASE_COUNT, 1, 1, 1f)
        } else {
            syncProgressOf(cursor)
        }
        _state.value = SyncUiState(
            running = running,
            phase = cursor.phase,
            message = message,
            records = cursor.records,
            lastOk = cursor.lastOk,
            lastRun = cursor.lastRun,
            lastError = cursor.lastError,
            completed = completed,
            progress = progress,
            startedAt = startedAt
        )
    }

    private data class StepOutcome(val cursor: SyncCursor, val completed: Boolean)

    private suspend fun stepOnce(auth: XiaomiAuth, cursor: SyncCursor): StepOutcome {
        var steps = 0
        val budget = { steps < Constants.SYNC_BATCH }
        val now = System.currentTimeMillis()

        suspend fun commit(next: SyncCursor, message: String): StepOutcome {
            val c = next.copy(lastError = null, lastOk = now, lastRun = now)
            saveCursor(c)
            emit(c, message)
            return StepOutcome(c, false)
        }

        when (cursor.phase) {
            SyncPhases.CARS -> {
                emit(cursor, "检查车辆…")
                val resp = callWithRetry("车辆列表") { client.getCarList(auth) }
                val data = resp.obj("data")
                val cars = mutableListOf<JsonObject>()
                data?.arr("ownCarList")?.filterIsInstance<JsonObject>()?.let { cars.addAll(it) }
                data?.arr("authorizedCarList")?.filterIsInstance<JsonObject>()?.let { cars.addAll(it) }
                val vids = mutableListOf<String>()
                for (c in cars) {
                    val vid = client.decodeVid(c)
                    saveRaw(Sources.CARS, c, vid)
                    val saved = saveVehicle(c)
                    if (saved.isNotBlank()) vids.add(saved)
                }
                if (vids.isEmpty()) throw IllegalStateException("账号下未找到车辆")
                return commit(cursor.copy(vid = vids.first(), phase = SyncPhases.MONTHS), "检查车辆完成")
            }

            SyncPhases.MONTHS -> {
                val vid = cursor.vid
                val resp = callWithRetry("行程月份") { client.getTripMonths(auth, vid) }
                val data = resp.obj("data")
                saveRaw(Sources.TRIP_MONTHS, data ?: resp, vid)
                val months = expandTripMonths(data?.arr("list") ?: emptyList())
                return commit(cursor.copy(months = months, monthIdx = 0, phase = SyncPhases.MONTH_STATS), "月份目录已更新")
            }

            SyncPhases.MONTH_STATS -> {
                val vid = cursor.vid
                var idx = cursor.monthIdx
                var records = cursor.records
                val months = cursor.months
                // 每次同步都刷新月度统计：只存一次会导致当月新增行程日永远进不了候选日
                while (budget() && idx < months.size) {
                    val month = months[idx++]
                    val resp = callWithRetry("月度统计 $month") { client.getMonthStats(auth, vid, month) }
                    val data = resp.obj("data")
                    if (data != null) {
                        val merged = LinkedHashMap<String, JsonElement>()
                        merged["month"] = JsonPrimitive(month)
                        data.forEach { (k, v) -> merged[k] = v }
                        saveRaw(Sources.MONTH_STATS, JsonObject(merged), vid)
                        records++
                    } else {
                        Diag.log("SYNC", "月度统计 $month 响应缺少 data，保留旧数据")
                    }
                    steps++
                }
                var next = cursor.copy(monthIdx = idx, records = records)
                if (idx >= months.size) {
                    val rows = rawDao.bySource(Sources.MONTH_STATS, 200).mapNotNull {
                        runCatching { client.parseElement(it.rawJson) as? JsonObject }.getOrNull()
                    }
                    val active = activeDaysFromStats(rows)
                    val days = buildTripDays(active)
                    Diag.log("SYNC", "行程候选日：活跃日 ${active.size} 个，合并探测后 ${days.size} 个")
                    next = next.copy(
                        activeDays = days,
                        emptyDays = clearActiveFromEmptyDays(next.emptyDays, active),
                        dayIdx = 0,
                        phase = SyncPhases.DATA_PAGE
                    )
                }
                return commit(next, if (idx < months.size) "刷新月度统计 $idx/${months.size}" else "月度统计完成")
            }

            SyncPhases.DATA_PAGE -> {
                val vid = cursor.vid
                val resp = callWithRetry("总览统计") { client.getDataPage(auth, vid) }
                val data = resp.obj("data")
                if (data != null) saveRaw(Sources.DATA_PAGE, data, vid)
                runCatching {
                    val spot = client.getParkingSpot(auth, vid)
                    spot.obj("data")?.let { saveRaw(Sources.PARKING, it, vid) }
                }
                return commit(cursor.copy(phase = SyncPhases.CHARGE_MONTHS), "总览统计完成")
            }

            SyncPhases.CHARGE_MONTHS -> {
                val vid = cursor.vid
                val resp = callWithRetry("充电月份") { client.getChargeMonths(auth, vid) }
                val data = resp.obj("data")
                if (data != null) saveRaw(Sources.CHARGE_MONTHS, data, vid)
                val months = expandChargeMonths(data)
                return commit(
                    cursor.copy(chargeMonths = months, chargeIdx = 0, doneChargeMonths = emptyList(), phase = SyncPhases.CHARGES),
                    "充电月份已更新"
                )
            }

            SyncPhases.CHARGES -> {
                val vid = cursor.vid
                var idx = cursor.chargeIdx
                var records = cursor.records
                val done = cursor.doneChargeMonths.toMutableList()
                val months = cursor.chargeMonths
                while (budget() && idx < months.size) {
                    val month = months[idx++]
                    // 每次同步都刷新充电月份：同月新增充电记录会随月份列表更新，旧版只拉一次会漏掉后续记录
                    val resp = callWithRetry("充电记录 $month") { client.getChargeList(auth, vid, month) }
                    val list = resp.arr("data").filterIsInstance<JsonObject>()
                    for (m in list) {
                        val mm = m.str("month") ?: continue
                        saveRaw(Sources.CHARGE_MONTH, m, vid)
                        if (!done.contains(mm)) done.add(mm)
                        val recs = m.arr("list").filterIsInstance<JsonObject>()
                        for (r in recs) saveRaw(Sources.CHARGE_RECORD, r, vid)
                        records += recs.size
                    }
                    if (!done.contains(month)) done.add(month)
                    steps++
                }
                val next = cursor.copy(
                    chargeIdx = idx,
                    doneChargeMonths = done.distinct(),
                    records = records,
                    phase = if (idx < months.size) SyncPhases.CHARGES else SyncPhases.STATUS
                )
                return commit(next, if (idx < months.size) "补拉充电记录 $idx/${months.size}" else "充电记录完成")
            }

            SyncPhases.STATUS -> {
                val vid = cursor.vid
                val resp = callWithRetry("实时车况") { client.getRefreshResults(auth, vid) }
                val data = resp.obj("data")
                if (data != null) saveRaw(Sources.STATUS, data, vid)
                return commit(cursor.copy(phase = SyncPhases.TRIP_DAYS), "实时车况已刷新")
            }

            SyncPhases.TRIP_DAYS -> {
                val vid = cursor.vid
                var idx = cursor.dayIdx
                val activeDays = cursor.activeDays.ifEmpty { buildTripDays(emptyList()) }
                val emptyDays = cursor.emptyDays.toMutableList()
                val pending = cursor.pendingTrips.toMutableList()
                val cutoff = TimeUtil.compactDay(-Constants.TRIP_RETENTION_DAYS)
                val recheckFrom = TimeUtil.compactDay(-Constants.TRIP_RECENT_RECHECK_DAYS)
                while (budget() && idx < activeDays.size) {
                    val day = activeDays[idx++]
                    val expired = day < cutoff
                    if (emptyDays.contains(day) && day < recheckFrom) continue
                    if (expired && emptyDays.contains(day)) continue
                    if (!tripListExists(day)) {
                        val resp = callWithRetry("行程列表 $day") { client.getTripList(auth, vid, day) }
                        val dataEl = resp["data"]
                        if (dataEl == null || dataEl is JsonNull) {
                            throw ApiBusinessException("/trip/list", resp.long("code") ?: -1L, "响应缺少 data")
                        }
                        val list = resp.arr("data").filterIsInstance<JsonObject>()
                        for (d in list) {
                            val rawDay = d.str("dayStr") ?: ""
                            val dayStr = TimeUtil.compactKey(rawDay)
                            val legacyKey = if (dayStr.length == 8) {
                                "${dayStr.take(4)}-${dayStr.substring(4, 6)}-${dayStr.substring(6, 8)}"
                            } else ""
                            // 兼容旧版本以 yyyy-MM-dd 为 bizKey 保存的记录，避免同一天重复入库
                            val savedKey = if (legacyKey.isNotEmpty() && legacyKey != dayStr &&
                                exists(Sources.TRIP_LIST, legacyKey)
                            ) {
                                legacyKey
                            } else {
                                saveRaw(Sources.TRIP_LIST, d, vid)
                            }
                            val keyDay = dayStr.ifBlank { TimeUtil.compactKey(savedKey) }
                            if (keyDay.isNotBlank()) emptyDays.remove(keyDay)
                            for (t in d.arr("carTripList").filterIsInstance<JsonObject>()) {
                                val id = t.str("tripId")
                                if (!id.isNullOrBlank()) pending.add(id)
                            }
                        }
                        if (list.isEmpty() && day < recheckFrom) emptyDays.add(day)
                        if (list.isNotEmpty()) emptyDays.remove(day)
                        steps++
                    }
                }
                val trimmedEmpty = emptyDays.filter { it >= cutoff }.distinct()
                val nowMs = System.currentTimeMillis()
                val freshSkipped = cursor.skippedTrips.filterValues { nowMs - it < SKIPPED_TRIP_COOLDOWN_MS }
                val nextPending = if (idx >= activeDays.size) {
                    // 修复：扫描已保存的全部行程列表，把历史上漏掉详情/轨迹的行程重新入队
                    val known = pending.toMutableList()
                    val missing = missingTripIds().filter { it !in freshSkipped && it !in known }
                    if (missing.isNotEmpty()) {
                        Diag.log("SYNC", "行程校验：补回缺失详情/轨迹 ${missing.size} 条（跳过冷却期内 ${freshSkipped.size} 条）")
                    }
                    known.addAll(missing)
                    known
                } else pending
                val distinctPending = nextPending.distinct()
                val enteringDetails = idx >= activeDays.size
                val next = cursor.copy(
                    activeDays = activeDays,
                    dayIdx = idx,
                    emptyDays = trimmedEmpty,
                    pendingTrips = distinctPending,
                    detailTotal = if (enteringDetails) distinctPending.size else cursor.detailTotal,
                    skippedTrips = freshSkipped,
                    phase = if (!enteringDetails) SyncPhases.TRIP_DAYS else SyncPhases.DETAILS
                )
                return commit(
                    next,
                    if (!enteringDetails) "补拉行程列表 $idx/${activeDays.size}"
                    else "行程列表完成，待补详情与轨迹 ${distinctPending.size} 条"
                )
            }

            SyncPhases.DETAILS -> {
                val vid = cursor.vid
                val pending = cursor.pendingTrips.toMutableList()
                val attempts = cursor.tripAttempts.toMutableMap()
                val skipped = cursor.skippedTrips.toMutableMap()
                var records = cursor.records
                var failure: Exception? = null
                while (budget() && pending.isNotEmpty()) {
                    val tripId = pending.first()
                    val needDetail = !exists(Sources.TRIP_DETAIL, tripId)
                    val needTrack = !exists(Sources.TRIP_TRACK, tripId)
                    if (!needDetail && !needTrack) {
                        pending.removeAt(0)
                        attempts.remove(tripId)
                        continue
                    }
                    try {
                        if (needDetail) {
                            val d = callWithRetry("行程详情 ${Diag.brief(tripId)}") {
                                client.getTripDetail(auth, vid, tripId)
                            }
                            val data = d.obj("data")
                                ?: throw ApiBusinessException("/trip/detail", d.long("code") ?: -1L, "响应缺少 data")
                            val merged = LinkedHashMap<String, JsonElement>()
                            merged["tripId"] = JsonPrimitive(tripId)
                            data.forEach { (k, v) -> merged[k] = v }
                            saveRaw(Sources.TRIP_DETAIL, JsonObject(merged), vid)
                            records++
                        }
                        if (needTrack) {
                            val t = callWithRetry("行程轨迹 ${Diag.brief(tripId)}") {
                                client.getTripTrack(auth, vid, tripId)
                            }
                            val data = t.obj("data")
                                ?: throw ApiBusinessException("/trip/track", t.long("code") ?: -1L, "响应缺少 data")
                            val merged = LinkedHashMap<String, JsonElement>()
                            merged["tripId"] = JsonPrimitive(tripId)
                            data.forEach { (k, v) -> merged[k] = v }
                            saveRaw(Sources.TRIP_TRACK, JsonObject(merged), vid)
                            records++
                        }
                        pending.removeAt(0)
                        attempts.remove(tripId)
                        steps++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: AuthExpiredException) {
                        // 先落盘当前进度与未完成队列，再交给 401 恢复流程
                        saveCursor(
                            cursor.copy(
                                pendingTrips = pending.distinct(),
                                detailTotal = maxOf(cursor.detailTotal, pending.size),
                                tripAttempts = attempts,
                                skippedTrips = pruneSkipped(skipped),
                                records = records,
                                phase = SyncPhases.DETAILS
                            )
                        )
                        throw e
                    } catch (e: Exception) {
                        val n = (attempts[tripId] ?: 0) + 1
                        attempts[tripId] = n
                        Diag.log("SYNC", "行程 ${Diag.brief(tripId)} 拉取失败 第$n/${Constants.TRIP_MAX_ATTEMPTS} 次：${e.message}")
                        if (n >= Constants.TRIP_MAX_ATTEMPTS) {
                            pending.removeAt(0)
                            attempts.remove(tripId)
                            skipped[tripId] = System.currentTimeMillis()
                            Diag.log("SYNC", "行程 ${Diag.brief(tripId)} 连续 $n 次失败，已跳过（24 小时后可再次校验）")
                            continue
                        }
                        failure = e
                        break
                    }
                }
                if (failure != null) {
                    val next = cursor.copy(
                        pendingTrips = pending.distinct(),
                        detailTotal = maxOf(cursor.detailTotal, pending.size),
                        tripAttempts = attempts,
                        skippedTrips = pruneSkipped(skipped),
                        records = records,
                        phase = SyncPhases.DETAILS,
                        lastError = failure.message
                    )
                    saveCursor(next)
                    emit(next, "补拉行程失败，保留 ${pending.size} 条待重试", running = false)
                    throw SyncRetryableException(
                        "部分行程详情/轨迹拉取失败，已保留 ${pending.size} 条待下次同步重试：${failure.message}"
                    )
                }
                if (pending.isNotEmpty()) {
                    val next = cursor.copy(
                        pendingTrips = pending.distinct(),
                        detailTotal = maxOf(cursor.detailTotal, pending.size),
                        tripAttempts = attempts,
                        skippedTrips = pruneSkipped(skipped),
                        records = records,
                        phase = SyncPhases.DETAILS
                    )
                    return commit(next, "补拉行程详情与轨迹（剩余 ${pending.size} 条）")
                }
                val done = cursor.copy(
                    pendingTrips = emptyList(),
                    detailTotal = 0,
                    tripAttempts = emptyMap(),
                    skippedTrips = pruneSkipped(skipped),
                    records = records,
                    phase = SyncPhases.CARS
                ).copy(lastError = null, lastOk = now, lastRun = now)
                Diag.log("SYNC", "同步完成：记录 $records 条，跳过行程 ${skipped.size} 条")
                saveCursor(done)
                emit(done, "同步完成", running = false, completed = true)
                return StepOutcome(done, true)
            }

            SyncPhases.DONE -> {
                val done = cursor.copy(phase = SyncPhases.CARS, lastError = null, lastOk = now, lastRun = now)
                saveCursor(done)
                emit(done, "同步完成", running = false, completed = true)
                return StepOutcome(done, true)
            }

            else -> {
                val reset = cursor.copy(phase = SyncPhases.CARS)
                saveCursor(reset)
                return StepOutcome(reset, false)
            }
        }
    }

    /**
     * 推进同步。maxSteps 控制最多推进多少个阶段批次；timeBudgetMs>0 时到点即返回未完成状态，
     * 由 WorkManager 继续排程。返回 completed=true 表示这一轮增量检查已跑完。
     *
     * 默认直接使用现有 serviceToken（扫码刚拿到的 token 优先），业务请求先走与网页版一致的最小配置；
     * 遇到 401 时再走恢复阶梯：切换另一套一致的请求配置（Android 设备头 + loginDevice）→
     * 静默续期（网页配置不带 clientSign、Android 配置带 clientSign）→ 逐个尝试备用 cUserId。
     * 不查询/不使用账号设备列表里小米汽车 App 的设备号，避免与同机小米汽车 App 互相顶掉登录。
     */
    suspend fun runSync(
        maxSteps: Int = 1000,
        timeBudgetMs: Long = 0L
    ): SyncRunResult {
        if (!mutex.tryLock()) {
            return SyncRunResult(completed = false, busy = true, cursor = loadCursor())
        }
        try {
            val originalAuth = credentials.load() ?: throw NotBoundException()
            var auth = originalAuth
            val rawCursor = loadCursor()
            var cursor = normalizeCursor(rawCursor)
            if (cursor != rawCursor) {
                saveCursor(cursor)
                Diag.log("SYNC", "旧版同步游标已重置为完整巡检（repairVersion=$CURSOR_REPAIR_VERSION），将自动补全历史缺失")
            }
            _state.value = _state.value.copy(
                running = true,
                phase = cursor.phase,
                lastError = null,
                message = "准备同步…",
                completed = false,
                progress = syncProgressOf(cursor),
                startedAt = System.currentTimeMillis()
            )
            val start = SystemClock.elapsedRealtime()
            val hardDeadline = start + Constants.SYNC_HARD_TIMEOUT_MINUTES * 60 * 1000L
            var count = 0
            while (count < maxSteps) {
                if (SystemClock.elapsedRealtime() >= hardDeadline) {
                    Diag.log("SYNC", "同步超过 ${Constants.SYNC_HARD_TIMEOUT_MINUTES} 分钟上限，强制结束")
                    throw SyncRetryableException("同步超过 ${Constants.SYNC_HARD_TIMEOUT_MINUTES} 分钟上限，进度已保存，稍后继续")
                }
                if (timeBudgetMs > 0 && SystemClock.elapsedRealtime() - start >= timeBudgetMs) {
                    emit(cursor, "已暂停，稍后继续", running = false, completed = false)
                    return SyncRunResult(false, cursor = cursor)
                }
                val outcome = try {
                    stepOnce(auth, cursor)
                } catch (e: AuthExpiredException) {
                    Diag.log("SYNC", "401（phase=${cursor.phase}）开始凭据恢复")
                    val recovered = recoverFrom401(auth, originalAuth, cursor)
                    if (recovered == null) {
                        Diag.log("SYNC", "凭据恢复失败，需重新扫码")
                        throw e
                    }
                    auth = recovered.first
                    credentials.save(auth)
                    recovered.second
                }
                cursor = outcome.cursor
                count++
                if (outcome.completed) {
                    return SyncRunResult(true, cursor = cursor)
                }
            }
            emit(cursor, "已推进一批同步", running = false, completed = false)
            return SyncRunResult(false, cursor = cursor)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val cur = loadCursor()
            Diag.error("SYNC", "同步失败 phase=${cur.phase}", e)
            val failed = cur.copy(lastError = e.message ?: "同步失败", lastRun = System.currentTimeMillis())
            saveCursor(failed)
            _state.value = SyncUiState(
                running = false,
                phase = failed.phase,
                message = e.message ?: "同步失败",
                records = failed.records,
                lastOk = failed.lastOk,
                lastRun = failed.lastRun,
                lastError = failed.lastError,
                completed = false,
                progress = syncProgressOf(failed),
                startedAt = _state.value.startedAt
            )
            throw e
        } finally {
            mutex.unlock()
        }
    }

    /**
     * 401 恢复阶梯，返回可用的新凭据与成功推进的结果。
     * 两套请求配置各自内部一致：网页版最小请求（默认）与 Android App 完整设备头；
     * 每套都只使用本次扫码生成的独立设备号，绝不使用小米汽车 App 的设备号。
     */
    private suspend fun recoverFrom401(
        current: XiaomiAuth,
        original: XiaomiAuth,
        cursor: SyncCursor
    ): Pair<XiaomiAuth, StepOutcome>? {
        val candidates = mutableListOf<XiaomiAuth>()
        fun add(a: XiaomiAuth) {
            if (a.serviceToken.isBlank()) return
            if (a.xiaomiUserId.isBlank()) return
            val dup = candidates.any {
                it.serviceToken == a.serviceToken &&
                    it.xiaomiUserId == a.xiaomiUserId &&
                    it.apiProfile == a.apiProfile
            }
            if (!dup) candidates.add(a)
        }

        val curProfile = ApiProfile.fromKey(current.apiProfile) ?: ApiProfile.WEB
        val otherProfile = if (curProfile == ApiProfile.WEB) ApiProfile.ANDROID_APP else ApiProfile.WEB

        // 1) 先用另一套一致的请求配置重试当前凭据（不改 token，成本最低）
        add(current.copy(apiProfile = otherProfile.key))

        // 2) 静默续期：网页配置不带 clientSign，Android 配置带 clientSign
        for (profile in listOf(otherProfile, curProfile).distinct()) {
            val refreshed = try {
                val r = client.refreshAuth(current, withClientSign = profile == ApiProfile.ANDROID_APP)
                val mergedAlt = (current.cUserIdAlt + r.cUserIdAlt + listOfNotNull(current.cUserId, r.cUserId))
                    .filter { it.isNotBlank() }.distinct()
                r.copy(cUserIdAlt = mergedAlt, apiProfile = profile.key)
            } catch (e: Exception) {
                Diag.log("AUTH", "refresh(${profile.key}) 失败 ${e.message}")
                null
            }
            if (refreshed != null) {
                Diag.log(
                    "AUTH",
                    "refresh(${profile.key}) 后 token=${Diag.brief(refreshed.serviceToken)} " +
                        "cUserId=${Diag.brief(refreshed.cUserId)}"
                )
                add(refreshed)
            }
        }

        // 3) 备用 cUserId 候选（lp 响应 / 回调 Cookie / 响应体），两套配置各试一次
        val alts = (current.cUserIdAlt + original.cUserIdAlt +
            listOfNotNull(original.cUserId, original.xiaomiUserId, current.cUserId, current.xiaomiUserId))
            .filter { it.isNotBlank() }.distinct()
        for (alt in alts) {
            for (profile in listOf(otherProfile, curProfile).distinct()) {
                add(current.copy(cUserId = alt, xiaomiUserId = alt, apiProfile = profile.key))
            }
        }

        val attempts = candidates.take(6)
        Diag.log("SYNC", "恢复候选 ${attempts.size}/${candidates.size} 个（当前配置=${curProfile.key}）")
        emit(cursor, "登录态校验中，正在恢复…")
        var sawAuthExpired = false
        var transientError: Exception? = null
        for ((idx, cand) in attempts.withIndex()) {
            val profile = ApiProfile.fromKey(cand.apiProfile) ?: ApiProfile.WEB
            emit(cursor, "恢复登录态 ${idx + 1}/${attempts.size}…")
            if (profile == ApiProfile.ANDROID_APP) {
                // Android 配置按公开实现要求先注册本会话设备；只注册本次扫码的独立设备
                client.loginDevice(cand)
            }
            try {
                val outcome = stepOnce(cand, cursor)
                Diag.log(
                    "SYNC",
                    "恢复成功 profile=${profile.key} token=${Diag.brief(cand.serviceToken)} " +
                        "cUserId=${Diag.brief(cand.xiaomiUserId)}"
                )
                return cand to outcome
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthExpiredException) {
                sawAuthExpired = true
                Diag.log(
                    "SYNC",
                    "候选仍 401 profile=${profile.key} token=${Diag.brief(cand.serviceToken)} " +
                        "cUserId=${Diag.brief(cand.xiaomiUserId)}"
                )
            } catch (e: Exception) {
                transientError = e
                Diag.log("SYNC", "候选异常 profile=${profile.key} ${e.message}")
            }
        }
        // 恢复期间全部候选都因断网/接口错误失败，不能据此判定登录态失效，改为可重试错误
        if (!sawAuthExpired && transientError != null) {
            throw SyncRetryableException("登录态恢复因网络或接口异常中断，进度已保存，稍后重试：${transientError.message}")
        }
        return null
    }

    suspend fun resetCursor() {
        stateDao.delete(CURSOR_KEY)
        _state.value = SyncUiState()
    }

    companion object {
        const val CURSOR_KEY = "sync_cursor"
        private const val SKIPPED_TRIP_COOLDOWN_MS = 24 * 60 * 60 * 1000L
    }
}

/** 合并活跃日、最近 7 天与主动探测日，去重并按日期倒序，过滤超期与非法格式 */
internal fun mergeTripDays(
    active: List<String>,
    recent: List<String>,
    probe: List<String>,
    cutoff: String
): List<String> = (active + recent + probe)
    .filter { Regex("^\\d{8}$").matches(it) && it >= cutoff }
    .distinct()
    .sortedDescending()
