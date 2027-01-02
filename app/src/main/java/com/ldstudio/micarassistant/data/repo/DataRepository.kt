package com.ldstudio.micarassistant.data.repo

import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.core.Sources
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.core.arr
import com.ldstudio.micarassistant.core.bool
import com.ldstudio.micarassistant.core.long
import com.ldstudio.micarassistant.core.num
import com.ldstudio.micarassistant.core.obj
import com.ldstudio.micarassistant.core.str
import com.ldstudio.micarassistant.data.local.MicarDatabase
import com.ldstudio.micarassistant.data.local.RawRecordEntity
import com.ldstudio.micarassistant.data.local.SourceCount
import com.ldstudio.micarassistant.data.local.VehicleEntity
import com.ldstudio.micarassistant.data.remote.XiaomiClient
import com.ldstudio.micarassistant.data.settings.BackupSanitizer
import com.ldstudio.micarassistant.data.sync.SyncEngine
import com.ldstudio.micarassistant.domain.ChargeRecord
import com.ldstudio.micarassistant.domain.ChargingData
import com.ldstudio.micarassistant.domain.DashboardData
import com.ldstudio.micarassistant.domain.DataPageSummary
import com.ldstudio.micarassistant.domain.DataParsers
import com.ldstudio.micarassistant.domain.DevSimCars
import com.ldstudio.micarassistant.domain.EfficiencyData
import com.ldstudio.micarassistant.domain.ExtremesCalculator
import com.ldstudio.micarassistant.domain.ImportResult
import com.ldstudio.micarassistant.domain.MileageCalculator
import com.ldstudio.micarassistant.domain.MonthStats
import com.ldstudio.micarassistant.domain.CoordTransform
import com.ldstudio.micarassistant.domain.ParkingPosition
import com.ldstudio.micarassistant.domain.StatusCalculator
import com.ldstudio.micarassistant.domain.StatusInfo
import com.ldstudio.micarassistant.domain.TrackPoint
import com.ldstudio.micarassistant.domain.TripDetail
import com.ldstudio.micarassistant.domain.TripDetailData
import com.ldstudio.micarassistant.domain.TripSummary
import com.ldstudio.micarassistant.domain.TripsData
import com.ldstudio.micarassistant.domain.VehicleInfo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant

class DataRepository(
    private val db: MicarDatabase,
    private val client: XiaomiClient,
    private val syncEngine: SyncEngine
) {
    private val rawDao = db.rawRecordDao()
    private val vehicleDao = db.vehicleDao()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun parseObj(raw: String): JsonObject? =
        runCatching { client.parseElement(raw) as? JsonObject }.getOrNull()

    suspend fun sourceCounts(): List<SourceCount> = rawDao.countsBySource()
    suspend fun countAll(): Int = rawDao.countAll()

    /**
     * 当前查看/同步的车辆 vid：同步游标里的车优先，未同步过（仅导入备份）时取数据最多的车辆。
     * 多车场景下所有页面读取都按该 vid 过滤，切换车辆由同步引擎改写游标完成。
     */
    suspend fun activeVid(): String =
        syncEngine.loadCursor().vid.ifBlank { rawDao.mostCommonVid().orEmpty() }

    private fun vehicleInfoOf(v: VehicleEntity): VehicleInfo {
        val raw = parseObj(v.rawJson)
        return VehicleInfo(
            vid = v.vid,
            carName = raw?.str("carName") ?: v.carModel ?: "",
            carModel = v.carModel ?: "",
            carPlate = v.carPlate ?: "",
            vin = v.vin ?: "",
            rawJson = v.rawJson,
            currentCar = raw?.bool("currentCar") ?: false,
            defaultCar = raw?.bool("defaultCarMark") ?: false
        )
    }

    suspend fun loadVehicle(): VehicleInfo? {
        val vid = activeVid()
        val v = (if (vid.isNotBlank()) vehicleDao.byVid(vid) else null) ?: vehicleDao.first() ?: return null
        return vehicleInfoOf(v)
    }

    /** 账号下全部已绑定车辆，当前车排在首位，其余按列表原顺序 */
    suspend fun loadVehicles(): List<VehicleInfo> {
        val vid = activeVid()
        val all = vehicleDao.all().map { vehicleInfoOf(it) }
        if (all.isEmpty()) return emptyList()
        val current = all.firstOrNull { it.vid == vid }
        val rest = all.filter { it.vid != vid }
        return (listOfNotNull(current) + rest).sortedBy { if (it.vid == vid) 0 else 1 }
    }

    suspend fun loadStatusRaw(): JsonObject? =
        rawDao.bySourceVid(Sources.STATUS, activeVid(), 1).firstOrNull()?.let { parseObj(it.rawJson) }

    suspend fun loadStatus(): StatusInfo {
        val obj = loadStatusRaw() ?: return StatusInfo()
        return StatusCalculator.parse(obj)
    }

    suspend fun loadMonths(limit: Int = 60): List<MonthStats> {
        return rawDao.bySourceVid(Sources.MONTH_STATS, activeVid(), limit).mapNotNull { row ->
            val obj = parseObj(row.rawJson) ?: return@mapNotNull null
            val parsed = DataParsers.parseMonthStats(obj)
            if (parsed.month.isBlank()) parsed.copy(month = row.bizKey) else parsed
        }.sortedBy { it.month }.distinctBy { it.month }
    }

    suspend fun loadCharges(limit: Int = 400): List<ChargeRecord> {
        return rawDao.bySourceVid(Sources.CHARGE_RECORD, activeVid(), limit).mapNotNull { row ->
            val obj = parseObj(row.rawJson) ?: return@mapNotNull null
            DataParsers.parseChargeRecord(obj, row.occurredOn)
        }.sortedByDescending { it.startTime ?: 0L }
            .distinctBy { if (it.chargeId.isNotBlank()) it.chargeId else "${it.startTime}_${it.energy}" }
    }

    suspend fun loadTripSummaries(limit: Int = 60): List<TripSummary> {
        val out = mutableListOf<TripSummary>()
        for (row in rawDao.bySourceVid(Sources.TRIP_LIST, activeVid(), limit)) {
            val obj = parseObj(row.rawJson) ?: continue
            val dayStr = obj.str("dayStr") ?: row.bizKey
            for (e in obj.arr("carTripList")) {
                val t = e as? JsonObject ?: continue
                out.add(DataParsers.parseTripSummary(t, dayStr))
            }
        }
        return out.sortedByDescending { it.tripStartTime ?: 0L }
    }

    private fun parseDetailRow(row: RawRecordEntity): TripDetail? {
        val obj = parseObj(row.rawJson) ?: return null
        val parsed = DataParsers.parseTripDetail(obj)
        return if (parsed.tripId.isBlank()) parsed.copy(tripId = row.bizKey) else parsed
    }

    suspend fun loadDetails(limit: Int = 2000): List<TripDetail> =
        sortTripDetails(rawDao.bySourceVid(Sources.TRIP_DETAIL, activeVid(), limit).mapNotNull { parseDetailRow(it) })

    /** 按下标分页读取行程详情（行程页首批先上屏，其余分批加载） */
    suspend fun loadTripDetailsPage(limit: Int, offset: Int): List<TripDetail> =
        sortTripDetails(rawDao.bySourceVidPage(Sources.TRIP_DETAIL, activeVid(), limit, offset).mapNotNull { parseDetailRow(it) })

    /** 同步/导入后只读取 updated_at 发生变化（新增或有更新）的行程详情 */
    suspend fun loadTripDetailsSince(sinceMs: Long, limit: Int = 2000): List<TripDetail> =
        sortTripDetails(rawDao.bySourceVidUpdatedSince(Sources.TRIP_DETAIL, activeVid(), sinceMs, limit).mapNotNull { parseDetailRow(it) })

    private fun parseTrackRow(row: RawRecordEntity): Pair<String, List<TrackPoint>>? {
        val obj = parseObj(row.rawJson) ?: return null
        val tripId = obj.str("tripId") ?: row.bizKey
        // 足迹页需要在完整轨迹上先算速度再抽稀（否则长行程段间隔超过 60s 会失效回退单色）
        return tripId to DataParsers.parseTrackPoints(obj)
    }

    /** 全部完整轨迹点（仅足迹页与轨迹预热需要，列表页不依赖） */
    suspend fun loadTracks(limit: Int = 2000): Map<String, List<TrackPoint>> {
        val map = LinkedHashMap<String, List<TrackPoint>>()
        for (row in rawDao.bySourceVid(Sources.TRIP_TRACK, activeVid(), limit)) {
            val (tripId, pts) = parseTrackRow(row) ?: continue
            map[tripId] = pts
        }
        return map
    }

    /** 同步/导入后只重解析 updated_at 发生变化的轨迹 */
    suspend fun loadTracksSince(sinceMs: Long, limit: Int = 2000): Map<String, List<TrackPoint>> {
        val map = LinkedHashMap<String, List<TrackPoint>>()
        for (row in rawDao.bySourceVidUpdatedSince(Sources.TRIP_TRACK, activeVid(), sinceMs, limit)) {
            val (tripId, pts) = parseTrackRow(row) ?: continue
            map[tripId] = pts
        }
        return map
    }

    suspend fun loadDashboard(): DashboardData {
        val vid = activeVid()
        val vehicles = loadVehicles()
        val vehicle = vehicles.firstOrNull() ?: loadVehicle()
        val status = loadStatus()
        val months = loadMonths(60)
        val charges = loadCharges(400)
        val trips = loadTripSummaries(60)
        val cursor = syncEngine.loadCursor()
        val counts = sourceCounts().map { it.source to it.n }

        val dataPageRow = rawDao.bySourceVid(Sources.DATA_PAGE, vid, 1).firstOrNull()
        val dp = dataPageRow?.let { parseObj(it.rawJson) }
        val stat = dp?.obj("stat")
        val energy = dp?.obj("energyStat")
        val noa = dp?.obj("noaStat")
        val summary = DataPageSummary(
            totalMileage = stat?.num("totalMileage"),
            carBindDays = stat?.num("carBindDays"),
            avgEnergyConsumption = energy?.num("avyEnergyConsumption") ?: energy?.num("avgEnergyConsumption"),
            bestEnergyConsumption = energy?.num("bestEnergyConsumption"),
            energyTitle = energy?.str("title") ?: "",
            energyRank = energy?.str("rank") ?: "",
            energyProvince = energy?.str("province") ?: "",
            adMileagePercent = noa?.str("adMileagePercent") ?: "",
            adMileage = noa?.num("adMileage")
        )
        val parkingRow = rawDao.bySourceVid(Sources.PARKING, vid, 1).firstOrNull()
        val parking = parkingRow?.let { parseObj(it.rawJson)?.str("parkingSpotNumber") } ?: ""
        // 停车位置使用 refreshResults 的实时位置（iid 13.1.8/13.1.9/13.1.10），不再依赖行程结束位置
        val parkingPosition = parkingPositionOf(status)
        val latestDetail = trips.firstOrNull()?.tripId?.takeIf { it.isNotBlank() }
            ?.let { rawDao.byKey(Sources.TRIP_DETAIL, vid, it) }
            ?.let { parseObj(it.rawJson) }
            ?.let { DataParsers.parseTripDetail(it) }
        val lastTripScore = latestDetail?.drivingPerformance
            ?.mapNotNull { it.score.toDoubleOrNull() }
            ?.takeIf { it.isNotEmpty() }
            ?.average()
        val totalMileage = status.totalMileage ?: summary.totalMileage
        val mileage = MileageCalculator.compute(months, totalMileage)
        return DashboardData(
            vehicle = vehicle,
            vehicles = vehicles,
            status = status,
            summary = summary,
            months = months,
            charges = charges,
            trips = trips,
            parking = parking,
            parkingPosition = parkingPosition,
            lastTripScore = lastTripScore,
            mileage = mileage,
            counts = counts,
            cursor = cursor
        )
    }

    /** 实时位置转停车位置：坐标为 GCJ-02，时间取 GPS iid 自身的时间戳；无有效定位时返回 null（不回退行程终点） */
    fun parkingPositionOf(status: StatusInfo): ParkingPosition? {
        val lat = status.vehicleLat ?: return null
        val lng = status.vehicleLng ?: return null
        return ParkingPosition(lat = lat, lng = lng, address = "", time = status.gpsTime)
    }

    /** 行程页首屏只加载详情；轨迹由足迹页按需加载（loadTracks） */
    suspend fun loadTripsData(): TripsData = TripsData(details = loadDetails(2000))

    suspend fun loadTripDetail(tripId: String): TripDetailData {
        val vid = activeVid()
        val detailRow = rawDao.byKey(Sources.TRIP_DETAIL, vid, tripId) ?: rawDao.byKeyAny(Sources.TRIP_DETAIL, tripId)
        val detailObj = detailRow?.let { parseObj(it.rawJson) }
        // 排查 NOA 里程恒为 0：记录当前行程详情实际返回的字段名与 NOA 相关原始值（脱敏后进入调试信息）
        if (detailObj != null) {
            val noaKeys = detailObj.keys.filter {
                it.contains("noa", ignoreCase = true) ||
                    it.contains("pilot", ignoreCase = true) ||
                    it.contains("adMileage", ignoreCase = true)
            }
            Diag.log(
                "TRIP",
                "detail noa=[${noaKeys.joinToString(",") { "$it=${detailObj.str(it)}" }}] " +
                    "keys=[${detailObj.keys.joinToString(",")}]"
            )
        }
        val detail = detailObj?.let { o ->
            val d = DataParsers.parseTripDetail(o)
            if (d.tripId.isBlank()) d.copy(tripId = tripId) else d
        }
        val trackRow = rawDao.byKey(Sources.TRIP_TRACK, vid, tripId) ?: rawDao.byKeyAny(Sources.TRIP_TRACK, tripId)
        val pts = trackRow?.let { parseObj(it.rawJson)?.let { o -> DataParsers.parseTrackPoints(o) } } ?: emptyList()
        return TripDetailData(detail = detail, fullTrack = pts)
    }

    suspend fun loadCharging(): ChargingData = ChargingData(records = loadCharges(400))

    suspend fun loadEfficiency(): EfficiencyData {
        val months = loadMonths(60)
        val details = loadDetails(2000)
        return EfficiencyData(months = months, extremes = ExtremesCalculator.compute(details))
    }

    suspend fun rawRecords(source: String, limit: Int, offset: Int): List<RawRecordEntity> {
        return if (source.isBlank()) rawDao.page(limit, offset) else rawDao.bySourcePage(source, limit, offset)
    }

    suspend fun countBySource(source: String): Int =
        if (source.isBlank()) rawDao.countAll() else rawDao.countBySource(source)

    suspend fun exportJson(settings: JsonObject? = null): String {
        val rows = rawDao.all()
        val root = buildJsonObject {
            put("exportedAt", Instant.now().toString())
            put("app", "米车助手 Android")
            put("records", buildJsonArray {
                for (r in rows) {
                    add(buildJsonObject {
                        put("source", r.source)
                        put("biz_key", r.bizKey)
                        put("vid", r.vid)
                        put("occurred_on", r.occurredOn)
                        put("raw_json", r.rawJson)
                        put("first_seen", Instant.ofEpochMilli(r.firstSeen).toString())
                        put("updated_at", Instant.ofEpochMilli(r.updatedAt).toString())
                    })
                }
            })
            if (settings != null) put("settings", settings)
        }
        return root.toString()
    }

    suspend fun importJson(text: String): ImportResult {
        val root = runCatching { client.parseElement(text) }.getOrNull()
            ?: return ImportResult(message = "文件不是有效的 JSON")
        if (root is JsonObject && BackupSanitizer.isSanitized(root)) {
            return ImportResult(message = "这是脱敏分析备份，不能导入恢复，请使用未脱敏的完整备份")
        }
        val records: List<JsonElement> = when (root) {
            is JsonObject -> root.arr("records")
            is JsonArray -> root.toList()
            else -> emptyList()
        }
        val hasSettings = root is JsonObject && root["settings"] is JsonObject
        if (records.isEmpty() && !hasSettings) return ImportResult(message = "未找到 records 记录数组")
        var imported = 0
        var failed = 0
        val now = System.currentTimeMillis()
        for (e in records) {
            val o = e as? JsonObject
            if (o == null) {
                failed++
                continue
            }
            val source = o.str("source")
            val bizKey = o.str("biz_key") ?: o.str("bizKey")
            val rawEl = o["raw_json"] ?: o["rawJson"]
            val rawStr = when (rawEl) {
                null -> null
                is JsonPrimitive -> rawEl.content
                else -> rawEl.toString()
            }
            if (source.isNullOrBlank() || bizKey.isNullOrBlank() || rawStr.isNullOrBlank()) {
                failed++
                continue
            }
            val occurred = o.str("occurred_on") ?: o.str("occurredOn")
            rawDao.upsert(
                RawRecordEntity(
                    source = source,
                    bizKey = bizKey,
                    vid = o.str("vid").orEmpty(),
                    occurredOn = occurred,
                    rawJson = rawStr,
                    firstSeen = now,
                    updatedAt = now
                )
            )
            imported++
        }
        // 从导入的车辆列表重建 vehicles 快照
        runCatching {
            for (row in rawDao.bySource(Sources.CARS, 100)) {
                val o = parseObj(row.rawJson) ?: continue
                val vid = client.decodeVid(o)
                if (vid.isBlank()) continue
                vehicleDao.upsert(
                    VehicleEntity(
                        vid = vid,
                        carModel = o.str("carModel") ?: "",
                        carPlate = o.str("carPlate") ?: "",
                        vin = o.str("vin") ?: "",
                        rawJson = row.rawJson,
                        updatedAt = now
                    )
                )
            }
        }
        return ImportResult(
            total = records.size,
            imported = imported,
            failed = failed,
            message = "导入 $imported 条" + if (failed > 0) "，跳过 $failed 条" else ""
        )
    }

    /** 开发者调试：添加一辆本地模拟车辆（含车况、总览、月度、行程与充电记录），用于查看多车界面 */
    suspend fun addSimVehicle(index: Int): Boolean {
        val car = DevSimCars.byIndex(index) ?: return false
        if (vehicleDao.byVid(car.vid) != null) return false
        val now = System.currentTimeMillis()
        vehicleDao.upsert(
            VehicleEntity(
                vid = car.vid,
                carModel = car.model,
                carPlate = car.plate,
                vin = "SIMVIN${car.index}",
                rawJson = DevSimCars.vehicleRawJson(car),
                updatedAt = now
            )
        )
        for (r in DevSimCars.records(car, now)) {
            rawDao.upsert(
                RawRecordEntity(
                    source = r.source,
                    bizKey = r.bizKey,
                    vid = car.vid,
                    occurredOn = r.occurredOn,
                    rawJson = r.rawJson,
                    firstSeen = now,
                    updatedAt = now
                )
            )
        }
        return true
    }

    /** 开发者调试：删除模拟车辆及其全部模拟记录；若当前正在查看模拟车，先切回真实车辆继承游标 */
    suspend fun deleteSimVehicle(index: Int): Boolean {
        val car = DevSimCars.byIndex(index) ?: return false
        val existed = vehicleDao.byVid(car.vid) != null || rawDao.countByVid(car.vid) > 0
        if (!existed) return false
        if (activeVid() == car.vid) {
            val real = vehicleDao.all().map { it.vid }.firstOrNull { !DevSimCars.isSimVid(it) }
            if (real != null) {
                syncEngine.switchCar(real) ?: throw IllegalStateException("正在同步中，请稍后再试")
            } else {
                syncEngine.resetCursor()
            }
        }
        rawDao.deleteByVid(car.vid)
        vehicleDao.deleteByVid(car.vid)
        val stateDao = db.syncStateDao()
        stateDao.deleteLike("${SyncEngine.CURSOR_KEY}_car_${car.vid}")
        if (stateDao.get(SyncEngine.SELECTED_VID_KEY) == car.vid) {
            stateDao.delete(SyncEngine.SELECTED_VID_KEY)
        }
        return true
    }

    suspend fun clearData() {
        rawDao.clear()
        vehicleDao.clear()
        db.syncStateDao().clear()
    }
}

/** 合并行程详情：新数据按 tripId 覆盖旧数据，再统一按出发时间倒序去重 */
internal fun mergeTripDetails(existing: List<TripDetail>, incoming: List<TripDetail>): List<TripDetail> {
    if (incoming.isEmpty()) return existing
    val map = LinkedHashMap<String, TripDetail>(existing.size + incoming.size)
    existing.forEach { map[it.tripId] = it }
    incoming.forEach { map[it.tripId] = it }
    return sortTripDetails(map.values.toList())
}

/** 合并轨迹：新增/更新的行程轨迹覆盖旧值，其余保持不变 */
internal fun mergeTracks(
    existing: Map<String, List<TrackPoint>>,
    incoming: Map<String, List<TrackPoint>>
): Map<String, List<TrackPoint>> {
    if (incoming.isEmpty()) return existing
    val map = LinkedHashMap<String, List<TrackPoint>>(existing.size + incoming.size)
    map.putAll(existing)
    map.putAll(incoming)
    return map
}

/** 行程详情按出发时间倒序（缺开始时间时回退结束时间，仍缺失排最后）；同刻按结束时间、tripId 稳定排序并去重 */
internal fun sortTripDetails(list: List<TripDetail>): List<TripDetail> =
    list.sortedWith(
        compareByDescending<TripDetail> { it.startTime ?: it.endTime ?: Long.MIN_VALUE }
            .thenByDescending { it.endTime ?: Long.MIN_VALUE }
            .thenByDescending { it.tripId }
    ).distinctBy { it.tripId }
