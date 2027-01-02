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
import com.ldstudio.micarassistant.core.bool
import com.ldstudio.micarassistant.core.str
import com.ldstudio.micarassistant.domain.CarOption
import com.ldstudio.micarassistant.domain.CarSelection
import com.ldstudio.micarassistant.domain.DevSimCars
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
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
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
    /** 行程详情/轨迹拉取失败次数（跨同步累计，用于按次数计算退避间隔，成功后清除） */
    val tripAttempts: Map<String, Int> = emptyMap(),
    /** 待补行程的下次可重试时间（tripId -> 毫秒时间戳）；未到点的行程保留在待补队列中等待 */
    val tripRetryAt: Map<String, Long> = emptyMap(),
    /** 旧版（<=1.0.45）连续失败后的 24 小时冷却记录，仅用于升级迁移，新版本不再使用 */
    val skippedTrips: Map<String, Long> = emptyMap(),
    val lastRun: Long? = null,
    val lastOk: Long? = null,
    /** 最近一次完整同步流程结束的时间（阶段提交不更新；用于补全上次同步后新增的数据） */
    val lastDone: Long? = null,
    val lastError: String? = null,
    val records: Int = 0,
    /** 游标修复版本：低于当前值的旧版游标会在下次同步前重置为完整巡检，修复历史缺失与陈旧缓存 */
    val repairVersion: Int = 0
)

/** 当前游标修复版本，升级后自动清理旧版残留的 emptyDays/pending 状态并跑一轮完整巡检 */
internal const val CURSOR_REPAIR_VERSION = 1

/** 旧版游标没有 repairVersion，升级后重置为完整巡检并清空陈旧缓存；当前版本原样返回 */
internal fun normalizeCursor(c: SyncCursor): SyncCursor {
    if (c.repairVersion < CURSOR_REPAIR_VERSION) {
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
            tripRetryAt = emptyMap(),
            skippedTrips = emptyMap(),
            repairVersion = CURSOR_REPAIR_VERSION,
            lastError = null
        )
    }
    if (c.skippedTrips.isEmpty()) return c
    // 旧版 24 小时冷却记录迁移：保留在待补队列，不再冷却 24 小时，下次同步立即重试
    val pending = (c.pendingTrips + c.skippedTrips.keys)
        .filter { it.isNotBlank() }
        .distinct()
    val attempts = c.tripAttempts.toMutableMap()
    for (id in c.skippedTrips.keys) {
        // 旧版在连续失败 3 次后丢弃并冷却，迁移后保留失败计数，下一次失败按第 4 档退避
        if ((attempts[id] ?: 0) < 3) attempts[id] = 3
    }
    return c.copy(
        pendingTrips = pending,
        tripAttempts = attempts,
        tripRetryAt = c.tripRetryAt - c.skippedTrips.keys,
        skippedTrips = emptyMap()
    )
}

/** 行程失败后的退避间隔：1分 → 3分 → 10分 → 30分 → 1时 → 2时 → 4时（之后维持 4 时） */
internal fun tripRetryDelayMs(failures: Int): Long {
    val list = Constants.TRIP_RETRY_BACKOFF_MS
    val idx = (failures - 1).coerceIn(0, list.lastIndex)
    return list[idx]
}

/** 本轮到期的待补行程（未设置重试时间或已到重试时间） */
internal fun duePendingTripIds(c: SyncCursor, now: Long = System.currentTimeMillis()): List<String> =
    c.pendingTrips.filter { (c.tripRetryAt[it] ?: 0L) <= now }

/** 待补队列中最早的下次重试时间；队列为空返回 null，立即到期（缺省）返回 0 */
internal fun nextTripRetryAt(c: SyncCursor): Long? {
    if (c.pendingTrips.isEmpty()) return null
    return c.pendingTrips.minOf { c.tripRetryAt[it] ?: 0L }
}

/** 后台行程补拉任务的延迟毫秒数；同步进行中或无待补行程时返回 null */
internal fun nextTripRetryDelayMs(c: SyncCursor, now: Long = System.currentTimeMillis()): Long? {
    if (c.phase != SyncPhases.CARS) return null
    val nextAt = nextTripRetryAt(c) ?: return null
    return (nextAt - now).coerceAtLeast(0L)
}

/**
 * 是否需要请求某天的行程列表：
 * - 超过保留期的日期不再请求；
 * - 最近 N 天（含当天）无条件重拉，覆盖当天记录并发现当天后续新增的行程；
 * - 更早日期沿用「已存在即跳过」与空日期缓存。
 */
internal fun shouldFetchTripList(
    day: String,
    recheckFrom: String,
    exists: Boolean,
    emptyDays: Set<String>,
    expired: Boolean
): Boolean {
    if (expired) return false
    if (day < recheckFrom && day in emptyDays) return false
    return day >= recheckFrom || !exists
}

/** 月度统计已确认有里程的活跃日不应再被 emptyDays 跳过 */
internal fun clearActiveFromEmptyDays(emptyDays: List<String>, activeDays: List<String>): List<String> {
    if (emptyDays.isEmpty() || activeDays.isEmpty()) return emptyDays
    val active = activeDays.toSet()
    return emptyDays.filter { it !in active }
}

/**
 * 行程列表无条件重拉的起始日（紧凑 8 位日期）：
 * - 有上次完整同步时间时，从该日（含）起全部重拉，覆盖退出当天稍后新增的行程；
 * - 没有时退化为最近 TRIP_RECENT_RECHECK_DAYS 天（含今天）。
 */
internal fun tripRecheckFrom(
    lastDone: Long?,
    now: Long = System.currentTimeMillis()
): String {
    val zone = TimeUtil.zone
    if (lastDone != null) {
        return Instant.ofEpochMilli(lastDone).atZone(zone).format(DateTimeFormatter.ofPattern("yyyyMMdd", Locale.CHINA))
    }
    val offset = -(Constants.TRIP_RECENT_RECHECK_DAYS - 1).coerceAtLeast(0)
    return Instant.ofEpochMilli(now).atZone(zone).plusDays(offset.toLong())
        .format(DateTimeFormatter.ofPattern("yyyyMMdd", Locale.CHINA))
}

/** 清理超过有效期的空日期缓存：到期后重新探测一次，保证延后入库的行程能被补回 */
internal fun trimEmptyDays(
    emptyDays: List<String>,
    now: Long = System.currentTimeMillis()
): List<String> {
    val floor = Instant.ofEpochMilli(now).atZone(TimeUtil.zone)
        .minusDays(Constants.TRIP_EMPTY_CACHE_DAYS.toLong())
        .format(DateTimeFormatter.ofPattern("yyyyMMdd", Locale.CHINA))
    return emptyDays.filter { it >= floor }
}

/** 是否存在未完成的同步进度、到期的待补行程或待修复的旧版游标（用于进程被杀后自动续跑） */
internal fun cursorNeedsWork(c: SyncCursor, now: Long = System.currentTimeMillis()): Boolean =
    c.repairVersion < CURSOR_REPAIR_VERSION ||
        c.phase != SyncPhases.CARS ||
        duePendingTripIds(c, now).isNotEmpty()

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

    suspend fun hasPendingWork(): Boolean {
        val raw = loadCursor()
        val normalized = normalizeCursor(raw)
        if (normalized != raw) saveCursor(normalized)
        return cursorNeedsWork(normalized)
    }

    fun currentAuth(): XiaomiAuth? = credentials.load()

    suspend fun loadCursor(): SyncCursor {
        val raw = stateDao.get(CURSOR_KEY) ?: return SyncCursor()
        return runCatching { json.decodeFromString<SyncCursor>(raw) }.getOrDefault(SyncCursor())
    }

    private suspend fun saveCursor(cursor: SyncCursor) {
        stateDao.put(SyncStateEntity(CURSOR_KEY, json.encodeToString(cursor), System.currentTimeMillis()))
    }

    private suspend fun exists(source: String, vid: String, bizKey: String): Boolean =
        rawDao.byKey(source, vid, bizKey) != null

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
                vid = vid.orEmpty(),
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

    private suspend fun tripListExists(vid: String, day: String): Boolean {
        if (exists(Sources.TRIP_LIST, vid, day)) return true
        if (day.length == 8) {
            val dashed = "${day.take(4)}-${day.substring(4, 6)}-${day.substring(6, 8)}"
            return exists(Sources.TRIP_LIST, vid, dashed)
        }
        return false
    }

    private suspend fun tripNeedsFetch(vid: String, tripId: String): Boolean =
        !exists(Sources.TRIP_DETAIL, vid, tripId) || !exists(Sources.TRIP_TRACK, vid, tripId)

    /**
     * 保存某天的行程列表并返回实际 bizKey：
     * - 统一按 dayStr 的紧凑日期作为 bizKey，重拉时覆盖当天记录；
     * - 同时清理旧版本以 yyyy-MM-dd 为 bizKey 的同一日记录，避免重复与旧数据不更新。
     */
    private suspend fun saveTripListDay(day: String, d: JsonObject, vid: String): String {
        val rawDay = d.str("dayStr")
        val compact = TimeUtil.compactKey(rawDay).ifBlank { day }
        val toSave = if (TimeUtil.compactKey(rawDay).isBlank() && compact.isNotBlank()) {
            JsonObject(d + ("dayStr" to JsonPrimitive(compact)))
        } else {
            d
        }
        val savedKey = saveRaw(Sources.TRIP_LIST, toSave, vid)
        if (compact.length == 8) {
            val dashed = "${compact.take(4)}-${compact.substring(4, 6)}-${compact.substring(6, 8)}"
            if (dashed != savedKey) rawDao.deleteByKeyVid(Sources.TRIP_LIST, vid, dashed)
        }
        return savedKey
    }

    /** 扫描本地全部行程列表，找出缺少详情或轨迹的行程 id（用于补漏） */
    private suspend fun missingTripIds(vid: String): List<String> {
        val ids = LinkedHashSet<String>()
        for (row in rawDao.bySourceVid(Sources.TRIP_LIST, vid, 1000)) {
            val obj = runCatching { client.parseElement(row.rawJson) as? JsonObject }.getOrNull() ?: continue
            for (t in obj.arr("carTripList")) {
                val trip = t as? JsonObject ?: continue
                val id = trip.str("tripId") ?: continue
                if (id.isNotBlank()) ids.add(id)
            }
        }
        val out = mutableListOf<String>()
        for (id in ids) {
            if (!exists(Sources.TRIP_DETAIL, vid, id) || !exists(Sources.TRIP_TRACK, vid, id)) out.add(id)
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
        var genericFailures = 0
        var rateLimitFailures = 0
        while (true) {
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthExpiredException) {
                throw e
            } catch (e: NotBoundException) {
                throw e
            } catch (e: RateLimitException) {
                rateLimitFailures++
                if (rateLimitFailures >= Constants.API_RATE_LIMIT_RETRY_TIMES) throw e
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
                    rateLimitFailures++
                    if (rateLimitFailures >= Constants.API_RATE_LIMIT_RETRY_TIMES) throw e
                    val retryNo = rateLimitFailures
                    Diag.log(
                        "SYNC",
                        "$label 接口限流/繁忙，自适应等待后重试 第$retryNo/${Constants.API_RATE_LIMIT_RETRY_TIMES - 1}次：${e.message}"
                    )
                    ApiTrace.retry(label, retryNo, e.message ?: "接口限流/繁忙")
                    _state.value = _state.value.copy(message = "$label 接口限流/繁忙，等待后重试（$retryNo/${Constants.API_RATE_LIMIT_RETRY_TIMES - 1}）")
                    delay(120L)
                } else {
                    genericFailures++
                    if (genericFailures >= Constants.API_RETRY_TIMES) throw e
                    val waitMs = Constants.API_RETRY_BASE_MS * (1L shl (genericFailures - 1))
                    Diag.log("SYNC", "$label 失败 第$genericFailures/${Constants.API_RETRY_TIMES}次：${e.message}，${waitMs}ms 后重试")
                    ApiTrace.retry(label, genericFailures, e.message ?: "业务错误")
                    _state.value = _state.value.copy(message = "$label 接口异常，${waitMs}ms 后重试（第 $genericFailures 次）")
                    delay(waitMs)
                }
            } catch (e: Exception) {
                genericFailures++
                if (genericFailures >= Constants.API_RETRY_TIMES) throw e
                val waitMs = Constants.API_RETRY_BASE_MS * (1L shl (genericFailures - 1))
                Diag.log("SYNC", "$label 失败 第$genericFailures/${Constants.API_RETRY_TIMES}次：${e.message}，${waitMs}ms 后重试")
                ApiTrace.retry(label, genericFailures, e.message ?: e.javaClass.simpleName)
                _state.value = _state.value.copy(message = "$label 网络/接口异常，${waitMs}ms 后重试（第 $genericFailures 次）")
                delay(waitMs)
            }
        }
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
                val options = mutableListOf<CarOption>()
                val vids = mutableListOf<String>()
                for (c in cars) {
                    val vid = client.decodeVid(c)
                    if (vid.isBlank()) continue
                    saveRaw(Sources.CARS, c, vid)
                    val saved = saveVehicle(c)
                    if (saved.isNotBlank()) {
                        vids.add(saved)
                        options.add(
                            CarOption(
                                vid = saved,
                                currentCar = c.bool("currentCar") ?: false,
                                defaultCar = c.bool("defaultCarMark") ?: false
                            )
                        )
                    }
                }
                if (vids.isEmpty()) throw IllegalStateException("账号下未找到车辆")
                // 清理已解绑车辆（保留各车历史数据，仅车辆列表随账号最新绑定关系更新）；
                // 开发者模拟车辆不在账号车辆列表中，不参与清理，只能从调试界面手动删除
                val keepVids = (vids + vehicleDao.all().map { it.vid }.filter { DevSimCars.isSimVid(it) }).distinct()
                vehicleDao.deleteNotIn(keepVids)
                val selected = stateDao.get(SELECTED_VID_KEY).orEmpty()
                val target = CarSelection.choose(options, selected, cursor.vid)
                stateDao.put(SyncStateEntity(SELECTED_VID_KEY, target, System.currentTimeMillis()))
                if (target.isNotBlank() && target != cursor.vid) {
                    // 账号当前车变化或已解绑 → 切到目标车自己的游标（保存旧车进度，载入新车进度或从头同步）
                    if (cursor.vid.isNotBlank()) saveCarCursor(cursor)
                    val restored = loadCarCursor(target)
                    val base = restored?.copy(vid = target) ?: SyncCursor(vid = target)
                    val next = base.copy(phase = if (base.phase == SyncPhases.CARS) SyncPhases.MONTHS else base.phase)
                    return commit(next, if (cursor.vid.isBlank()) "已选择车辆" else "已切换车辆")
                }
                return commit(cursor.copy(vid = target, phase = SyncPhases.MONTHS), "检查车辆完成")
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
                    val rows = rawDao.bySourceVid(Sources.MONTH_STATS, vid, 200).mapNotNull {
                        runCatching { client.parseElement(it.rawJson) as? JsonObject }.getOrNull()
                    }
                    val active = activeDaysFromStats(rows)
                    val days = buildTripDays(active, cursor.lastDone ?: cursor.lastOk, now)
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
                val activeDays = cursor.activeDays.ifEmpty {
                    buildTripDays(emptyList(), cursor.lastDone ?: cursor.lastOk, now)
                }
                val emptyDays = trimEmptyDays(cursor.emptyDays, now).toMutableList()
                val pending = cursor.pendingTrips.toMutableList()
                val cutoff = TimeUtil.compactDay(-Constants.TRIP_RETENTION_DAYS)
                // 上次完整同步当天（含）起无条件重拉：覆盖退出当天稍后新增的行程；
                // 旧游标无完整同步时间时按最近 N 天处理
                val recheckFrom = tripRecheckFrom(cursor.lastDone ?: cursor.lastOk, now)
                while (budget() && idx < activeDays.size) {
                    val day = activeDays[idx++]
                    val expired = day < cutoff
                    val exists = tripListExists(vid, day)
                    if (!shouldFetchTripList(day, recheckFrom, exists, emptyDays.toSet(), expired)) continue
                    val resp = callWithRetry("行程列表 $day") { client.getTripList(auth, vid, day) }
                    val dataEl = resp["data"]
                    if (dataEl == null || dataEl is JsonNull) {
                        throw ApiBusinessException("/trip/list", resp.long("code") ?: -1L, "响应缺少 data")
                    }
                    val list = resp.arr("data").filterIsInstance<JsonObject>()
                    for (d in list) {
                        val savedKey = saveTripListDay(day, d, vid)
                        val dayStr = TimeUtil.compactKey(d.str("dayStr")).ifBlank { day }
                        val keyDay = dayStr.ifBlank { TimeUtil.compactKey(savedKey) }
                        if (keyDay.isNotBlank()) emptyDays.remove(keyDay)
                        for (t in d.arr("carTripList").filterIsInstance<JsonObject>()) {
                            val id = t.str("tripId")
                            if (!id.isNullOrBlank() && id !in pending && tripNeedsFetch(vid, id)) pending.add(id)
                        }
                    }
                    if (list.isEmpty() && day < recheckFrom) emptyDays.add(day)
                    if (list.isNotEmpty()) emptyDays.remove(day)
                    steps++
                }
                val trimmedEmpty = emptyDays.filter { it >= cutoff }.distinct()
                val enteringDetails = idx >= activeDays.size
                val nextPending = if (enteringDetails) {
                    // 修复：扫描已保存的全部行程列表，把历史上漏掉详情/轨迹的行程重新入队
                    val known = pending.toMutableList()
                    val missing = missingTripIds(vid).filter { it !in known }
                    if (missing.isNotEmpty()) {
                        Diag.log("SYNC", "行程校验：补回缺失详情/轨迹 ${missing.size} 条")
                    }
                    known.addAll(missing)
                    known
                } else {
                    pending
                }
                val distinctPending = nextPending.distinct()
                val pendingSet = distinctPending.toSet()
                val next = cursor.copy(
                    activeDays = activeDays,
                    dayIdx = idx,
                    emptyDays = trimmedEmpty,
                    pendingTrips = distinctPending,
                    detailTotal = if (enteringDetails) distinctPending.size else cursor.detailTotal,
                    tripAttempts = cursor.tripAttempts.filterKeys { it in pendingSet },
                    tripRetryAt = cursor.tripRetryAt.filterKeys { it in pendingSet },
                    skippedTrips = emptyMap(),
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
                val pending = cursor.pendingTrips.distinct().filter { it.isNotBlank() }.toMutableList()
                val attempts = cursor.tripAttempts.toMutableMap()
                val retryAt = cursor.tripRetryAt.toMutableMap()
                var records = cursor.records
                val passStart = System.currentTimeMillis()
                val dueIds = pending.filter { (retryAt[it] ?: 0L) <= passStart }
                var consecutiveFailures = 0
                var abortError: Exception? = null

                fun cleanState() {
                    val set = pending.toSet()
                    attempts.entries.removeAll { it.key !in set }
                    retryAt.entries.removeAll { it.key !in set }
                }

                fun buildDraft(phase: String): SyncCursor {
                    cleanState()
                    return cursor.copy(
                        pendingTrips = pending.distinct(),
                        detailTotal = maxOf(cursor.detailTotal, pending.size),
                        tripAttempts = attempts.toMap(),
                        tripRetryAt = retryAt.toMap(),
                        skippedTrips = emptyMap(),
                        records = records,
                        phase = phase
                    )
                }

                for (tripId in dueIds) {
                    if (!budget()) break
                    val idx = pending.indexOf(tripId)
                    if (idx < 0) continue
                    val needDetail = !exists(Sources.TRIP_DETAIL, vid, tripId)
                    val needTrack = !exists(Sources.TRIP_TRACK, vid, tripId)
                    if (!needDetail && !needTrack) {
                        pending.removeAt(idx)
                        attempts.remove(tripId)
                        retryAt.remove(tripId)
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
                        pending.removeAt(idx)
                        attempts.remove(tripId)
                        retryAt.remove(tripId)
                        consecutiveFailures = 0
                        steps++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: AuthExpiredException) {
                        // 先落盘当前进度与未完成队列，再交给 401 恢复流程
                        saveCursor(buildDraft(SyncPhases.DETAILS))
                        throw e
                    } catch (e: Exception) {
                        val n = (attempts[tripId] ?: 0) + 1
                        attempts[tripId] = n
                        val waitMs = tripRetryDelayMs(n)
                        retryAt[tripId] = System.currentTimeMillis() + waitMs
                        consecutiveFailures++
                        steps++
                        Diag.log(
                            "SYNC",
                            "行程 ${Diag.brief(tripId)} 拉取失败 第$n 次：${e.message}，" +
                                "${formatRetryDelay(waitMs)} 后自动重试"
                        )
                        if (consecutiveFailures >= Constants.TRIP_RETRY_MAX_CONSECUTIVE_FAILURES) {
                            abortError = e
                            break
                        }
                    }
                }

                if (abortError != null) {
                    val next = buildDraft(SyncPhases.DETAILS).copy(lastError = abortError.message)
                    saveCursor(next)
                    emit(next, "部分行程拉取失败，已保留 ${pending.size} 条待补并稍后重试", running = false)
                    throw SyncRetryableException(
                        "部分行程详情/轨迹连续拉取失败，已保留 ${pending.size} 条待补队列稍后自动重试：${abortError.message}",
                        abortError
                    )
                }

                val nowAfter = System.currentTimeMillis()
                val hasDueRemaining = pending.any { (retryAt[it] ?: 0L) <= nowAfter }
                if (hasDueRemaining) {
                    val next = buildDraft(SyncPhases.DETAILS)
                    return commit(next, "补拉行程详情与轨迹（剩余 ${pending.size} 条）")
                }

                val deferred = pending.size
                cleanState()
                val done = cursor.copy(
                    pendingTrips = pending.distinct(),
                    detailTotal = 0,
                    tripAttempts = attempts.toMap(),
                    tripRetryAt = retryAt.toMap(),
                    skippedTrips = emptyMap(),
                    records = records,
                    phase = SyncPhases.CARS,
                    monthIdx = 0,
                    chargeIdx = 0,
                    doneChargeMonths = emptyList(),
                    activeDays = emptyList(),
                    dayIdx = 0
                ).copy(lastError = null, lastOk = now, lastDone = now, lastRun = now)
                if (deferred == 0) {
                    Diag.log("SYNC", "同步完成：记录 $records 条")
                } else {
                    Diag.log("SYNC", "同步完成：记录 $records 条，$deferred 条行程待退避补拉")
                }
                saveCursor(done)
                emit(
                    done,
                    if (deferred == 0) "同步完成" else "同步完成，$deferred 条行程稍后自动补拉",
                    running = false,
                    completed = true
                )
                return StepOutcome(done, true)
            }

            SyncPhases.DONE -> {
                val done = cursor.copy(
                    phase = SyncPhases.CARS,
                    lastError = null,
                    lastOk = now,
                    lastDone = now,
                    lastRun = now,
                    monthIdx = 0,
                    chargeIdx = 0,
                    doneChargeMonths = emptyList(),
                    activeDays = emptyList(),
                    dayIdx = 0,
                    detailTotal = 0
                )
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
        timeBudgetMs: Long = 0L,
        onlyPendingTrips: Boolean = false
    ): SyncRunResult {
        if (!mutex.tryLock()) {
            return SyncRunResult(completed = false, busy = true, cursor = loadCursor())
        }
        try {
            val originalAuth = credentials.load() ?: throw NotBoundException()
            var auth = originalAuth
            val rawCursor = loadCursor()
            // 开发者模拟车辆仅用于本地调试：当前停在模拟车时不发起任何同步，也不改动车辆/游标
            val selectedVid = stateDao.get(SELECTED_VID_KEY).orEmpty()
            if (DevSimCars.isSimVid(rawCursor.vid) || DevSimCars.isSimVid(selectedVid)) {
                return SyncRunResult(completed = true, cursor = rawCursor)
            }
            var cursor = normalizeCursor(rawCursor)
            if (cursor != rawCursor) {
                saveCursor(cursor)
                Diag.log("SYNC", "同步游标已修复/迁移（repairVersion=$CURSOR_REPAIR_VERSION），将自动补全缺失")
            }
            if (onlyPendingTrips && cursor.phase == SyncPhases.CARS) {
                val due = duePendingTripIds(cursor, System.currentTimeMillis())
                if (due.isEmpty()) return SyncRunResult(completed = true, cursor = cursor)
                if (cursor.vid.isNotBlank()) {
                    cursor = cursor.copy(phase = SyncPhases.DETAILS, detailTotal = cursor.pendingTrips.size)
                    saveCursor(cursor)
                }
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
                    // 某些阶段（如详情阶段失败落盘后）可能已保存更细的进度，恢复时以落盘游标为准
                    val latest = runCatching { loadCursor() }.getOrDefault(cursor)
                    val recovered = recoverFrom401(auth, originalAuth, latest)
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
            // 非车辆检查阶段的业务失败（如车辆已解绑导致旧 vid 失效）→ 回退到车辆检查阶段，
            // 下次同步重新拉取车辆列表并按最新绑定关系切换/恢复，避免游标卡死在失效车辆上
            val cause = (e as? SyncRetryableException)?.cause
            val resetToCars = cur.phase != SyncPhases.CARS &&
                (e is ApiBusinessException || cause is ApiBusinessException)
            if (resetToCars) {
                Diag.log("SYNC", "业务失败发生在 ${cur.phase}，游标重置为车辆检查阶段，下次同步重新确认车辆")
            }
            val base = if (resetToCars) cur.copy(phase = SyncPhases.CARS) else cur
            val failed = base.copy(lastError = e.message ?: "同步失败", lastRun = System.currentTimeMillis())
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

    /** 仅处理到期待补行程的后台补拉入口，不重复跑其他同步阶段 */
    suspend fun runTripRetry(
        maxSteps: Int = 200,
        timeBudgetMs: Long = 0L
    ): SyncRunResult = runSync(maxSteps = maxSteps, timeBudgetMs = timeBudgetMs, onlyPendingTrips = true)

    suspend fun resetCursor() {
        stateDao.deleteLike("$CURSOR_KEY%")
        stateDao.delete(SELECTED_VID_KEY)
        _state.value = SyncUiState()
    }

    /** 用户在多车之间切换：保存当前车同步进度，载入目标车进度并设为当前同步目标 */
    suspend fun switchCar(vid: String): SyncCursor? {
        if (vid.isBlank()) return null
        if (!mutex.tryLock()) return null
        try {
            val cur = normalizeCursor(loadCursor())
            if (cur.vid == vid) {
                stateDao.put(SyncStateEntity(SELECTED_VID_KEY, vid, System.currentTimeMillis()))
                return cur
            }
            if (cur.vid.isNotBlank()) saveCarCursor(cur)
            stateDao.put(SyncStateEntity(SELECTED_VID_KEY, vid, System.currentTimeMillis()))
            val restored = loadCarCursor(vid)?.let { normalizeCursor(it) }
            val next = restored?.copy(vid = vid) ?: SyncCursor(vid = vid, phase = SyncPhases.CARS)
            saveCursor(next)
            _state.value = _state.value.copy(
                phase = next.phase,
                message = "已切换车辆",
                lastError = null,
                completed = false,
                progress = syncProgressOf(next)
            )
            return next
        } finally {
            mutex.unlock()
        }
    }

    /** 每辆车独立保存同步进度，切换回来无需重新全量拉取 */
    private suspend fun saveCarCursor(cursor: SyncCursor) {
        if (cursor.vid.isBlank()) return
        stateDao.put(
            SyncStateEntity(
                carCursorKey(cursor.vid),
                json.encodeToString(cursor),
                System.currentTimeMillis()
            )
        )
    }

    private suspend fun loadCarCursor(vid: String): SyncCursor? {
        val raw = stateDao.get(carCursorKey(vid)) ?: return null
        return runCatching { json.decodeFromString<SyncCursor>(raw) }.getOrNull()
    }

    companion object {
        const val CURSOR_KEY = "sync_cursor"
        const val SELECTED_VID_KEY = "selected_car_vid"
        fun carCursorKey(vid: String): String = "${CURSOR_KEY}_car_$vid"
    }
}

private fun formatRetryDelay(ms: Long): String = when {
    ms >= 3_600_000L && ms % 3_600_000L == 0L -> "${ms / 3_600_000L} 小时"
    ms >= 60_000L && ms % 60_000L == 0L -> "${ms / 60_000L} 分钟"
    else -> "${ms / 1000} 秒"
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

/**
 * 行程候选日 = 月度统计活跃日 + 最近 7 天 + 最近 TRIP_PROBE_DAYS 天
 * + 上次完整同步日（含）至今的每一天。
 * 最后一段用于补全长时间未打开 App 期间新增的日期；超过保留期（365 天）的日期会被过滤。
 * 按日期倒序，优先修复最近的数据。
 */
internal fun buildTripDays(
    active: List<String>,
    lastDone: Long? = null,
    now: Long = System.currentTimeMillis()
): List<String> {
    val today = Instant.ofEpochMilli(now).atZone(TimeUtil.zone).toLocalDate()
    val dayFmt = DateTimeFormatter.ofPattern("yyyyMMdd", Locale.CHINA)
    fun compact(offsetDays: Long): String = today.plusDays(offsetDays).format(dayFmt)
    val recent = (0 until 7).map { compact(-it.toLong()) }
    val probe = (1..Constants.TRIP_PROBE_DAYS).map { compact(-it.toLong()) }.toMutableList()
    if (lastDone != null) {
        val lastDay = Instant.ofEpochMilli(lastDone).atZone(TimeUtil.zone).toLocalDate()
        val earliest = today.minusDays(Constants.TRIP_RETENTION_DAYS.toLong())
        var d = if (lastDay < earliest) earliest else lastDay
        // 上次完整同步当天及之后逐日探测：覆盖退出当天稍后新增与多天未打开期间的全部日期
        while (!d.isAfter(today)) {
            probe.add(d.format(dayFmt))
            d = d.plusDays(1)
        }
    }
    val cutoff = compact(-Constants.TRIP_RETENTION_DAYS.toLong())
    return mergeTripDays(active, recent, probe, cutoff)
}
