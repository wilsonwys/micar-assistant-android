package com.ldstudio.micarassistant.domain

data class VehicleInfo(
    val vid: String,
    val carName: String = "",
    val carModel: String = "",
    val carPlate: String = "",
    val vin: String = "",
    val rawJson: String = "",
    /** 账号当前车（车辆列表 currentCar） */
    val currentCar: Boolean = false,
    /** 账号默认车（车辆列表 defaultCarMark） */
    val defaultCar: Boolean = false
) {
    /** 展示用名称：优先账号里用户自定义的车名，其次车型 */
    val displayName: String get() = carName.ifBlank { carModel.ifBlank { "我的车辆" } }
}

data class StatusInfo(
    val batteryLevel: Double? = null,
    /** 可行驶续航：优先动态续航（4.4.3），缺失时回退 CLTC（4.4.18） */
    val remainingRange: Double? = null,
    val totalMileage: Double? = null,
    val speed: Double? = null,
    val gear: Int? = null,
    val inTemp: Double? = null,
    val targetTemp: Double? = null,
    val acOn: Int? = null,
    val defrost: Int? = null,
    val maxCool: Int? = null,
    val maxHeat: Int? = null,
    val lock: Int? = null,
    val frunk: Int? = null,
    val trunk: Int? = null,
    val chargePort: Int? = null,
    val sentry: Int? = null,
    /** 动态续航（4.4.3，按近期能耗估算） */
    val dynamicRange: Double? = null,
    /** CLTC 续航（4.4.18） */
    val cltcRange: Double? = null,
    /** WLTC 续航（沿用历史 4.4.3 取值，保持与旧版一致） */
    val wltcRange: Double? = null,
    val rearDefrost: Int? = null,
    val scheduledCharge: Int? = null,
    val scheduledStart: String? = null,
    val scheduledEnd: String? = null,
    val windowFl: Double? = null,
    val windowFr: Double? = null,
    val windowRl: Double? = null,
    val windowRr: Double? = null,
    val tireFl: Int? = null,
    val tireFr: Int? = null,
    val tireRl: Int? = null,
    val tireRr: Int? = null,
    val tireUnit: Int? = null,
    val remoteStart: Int? = null,
    val lastRemoteStart: Long? = null,
    val timestamp: Long? = null,
    /** 车辆实时位置（GCJ-02，已按 13.1.8 坐标系类型转换），来自 iid 13.1.9/13.1.10 */
    val vehicleLat: Double? = null,
    val vehicleLng: Double? = null,
    val gpsType: Int? = null,
    /** 定位自身的时间戳（13.1.9/13.1.10 的 timestamp，可能早于车况快照时间） */
    val gpsTime: Long? = null,
    val hasData: Boolean = false
) {
    val gearText: String
        get() = when (gear) {
            0 -> "P档"
            1 -> "R档"
            2 -> "N档"
            3 -> "D档"
            null -> "—"
            else -> "状态 $gear"
        }
}

data class DayMileage(val date: String, val mileage: Double)

data class MonthStats(
    val month: String,
    val monthMileage: Double? = null,
    val availDays: Double? = null,
    val avgEnergyConsumption: Double? = null,
    val bestEnergyConsumption: Double? = null,
    val totalEnergyConsumption: Double? = null,
    val maxTripMileage: Double? = null,
    val dayMileages: List<DayMileage> = emptyList(),
    /** 单次最长驾驶时长（秒） */
    val maxTripDurationSec: Double? = null,
    /** 辅助驾驶里程（米） */
    val adMileageMeters: Double? = null,
    /** 高速 NOA / 城市 NOA / 基础辅助驾驶里程（米） */
    val hnoaMileageMeters: Double? = null,
    val cnoaMileageMeters: Double? = null,
    val basicPilotMileageMeters: Double? = null,
    /** 自动泊车 / 代客泊车次数 */
    val apaCnt: Int? = null,
    val avpCnt: Int? = null,
    /** 能耗构成占比（%） */
    val drivingEnergyPercent: Double? = null,
    val tempCtrlEnergyPercent: Double? = null,
    val deviceEnergyPercent: Double? = null,
    val otherEnergyPercent: Double? = null
)

data class ChargeRecord(
    val chargeId: String = "",
    val startTime: Long? = null,
    val energy: Double = 0.0,
    val type: String = "",
    val durationSec: Double = 0.0,
    val batteryEnergy: Double = 0.0,
    val date: String = ""
) {
    val isDc: Boolean get() = type == "DC"
    val month: String get() = date.take(7)
    val endTime: Long? get() = startTime?.let { it + (durationSec * 1000).toLong() }
    val efficiencyPercent: Double? get() = if (energy > 0) batteryEnergy / energy * 100 else null
}

data class TripSummary(
    val tripId: String,
    val dayStr: String = "",
    val tripStartTime: Long? = null,
    val tripEndTime: Long? = null,
    val mileageMeters: Double = 0.0,
    val durationMs: Double = 0.0,
    val startLocation: String = "",
    val endLocation: String = "",
    val avgSpeed: Double? = null,
    val maxSpeed: Double? = null
) {
    val km: Double get() = mileageMeters / 1000.0
    val minutes: Double get() = durationMs / 60000.0
}

data class PerfItem(val item: String, val score: String)

data class TripDetail(
    val tripId: String,
    val startTimeRaw: String = "",
    val endTimeRaw: String = "",
    val startTime: Long? = null,
    val endTime: Long? = null,
    val startLocation: String = "",
    val endLocation: String = "",
    val mileageMeters: Double = 0.0,
    val durationMs: Double = 0.0,
    val avgSpeed: Double? = null,
    val maxSpeed: Double? = null,
    val energyConsumption: Double? = null,
    val noaMileageMeters: Double = 0.0,
    val drivingPerformance: List<PerfItem> = emptyList(),
    val energyPerformance: List<PerfItem> = emptyList(),
    val startLng: Double? = null,
    val startLat: Double? = null,
    val endLng: Double? = null,
    val endLat: Double? = null
) {
    val km: Double get() = mileageMeters / 1000.0
    val minutes: Double get() = durationMs / 60000.0
    val dayKey: String get() = TimeUtilBridge.dayKey(startTimeRaw).ifBlank { TimeUtilBridge.dayKey(startTime) }
    val noaKm: Double get() = noaMileageMeters / 1000.0
}

data class TrackPoint(val lng: Double, val lat: Double, /** track 接口的 times（北京时间）解析出的毫秒时间戳，用于计算速度；缺失为 null */ val timeMs: Long? = null)

data class TrackData(val tripId: String, val points: List<TrackPoint>)

data class TrackLine(
    val tripId: String,
    val points: List<TrackPoint>,
    val start: TrackPoint,
    val end: TrackPoint,
    val startLabel: String = "",
    val endLabel: String = "",
    val selected: Boolean = false,
    val weight: Float = 2f,
    val opacity: Float = 0.75f,
    /** 足迹页预先在完整轨迹上算好的速度着色（抽稀后）；为空时地图自行按 points 计算 */
    val speedTrack: TrackSpeed.SpeedTrack? = null
)

data class MileageData(
    val points: List<Pair<String, Double>> = emptyList(),
    val statsThrough: String? = null,
    val current: Double? = null,
    val today: String = "",
    val tail: Pair<String, Double>? = null
)

data class ExtremeItem(
    val key: String,
    val label: String,
    val numericValue: Double? = null,
    val textValue: String? = null,
    val digits: Int = 1,
    val unit: String = "",
    val tripId: String = "",
    val date: String = "",
    val start: String = "",
    val end: String = "",
    val from: String = "",
    val to: String = ""
)

data class ExtremeResult(
    val total: Int = 0,
    val speedMinKm: Double = 10.0,
    val items: List<ExtremeItem> = emptyList()
)

/** 当前停车位置：由最近一次行程的终点坐标与地址推导，时间取行程结束时间 */
data class ParkingPosition(
    val lat: Double,
    val lng: Double,
    val address: String = "",
    val time: Long? = null
)

data class DashboardData(
    val vehicle: VehicleInfo? = null,
    /** 账号下全部已绑定车辆（用于总览顶部切换车辆） */
    val vehicles: List<VehicleInfo> = emptyList(),
    val status: StatusInfo = StatusInfo(),
    val summary: DataPageSummary = DataPageSummary(),
    val months: List<MonthStats> = emptyList(),
    val charges: List<ChargeRecord> = emptyList(),
    val trips: List<TripSummary> = emptyList(),
    val parking: String = "",
    val parkingPosition: ParkingPosition? = null,
    /** 最近一条行程详情里的驾驶评分平均分（0-100） */
    val lastTripScore: Double? = null,
    val mileage: MileageData = MileageData(),
    val counts: List<Pair<String, Int>> = emptyList(),
    val cursor: com.ldstudio.micarassistant.data.sync.SyncCursor = com.ldstudio.micarassistant.data.sync.SyncCursor()
)

data class DataPageSummary(
    val totalMileage: Double? = null,
    val carBindDays: Double? = null,
    val avgEnergyConsumption: Double? = null,
    val bestEnergyConsumption: Double? = null,
    val energyTitle: String = "",
    val energyRank: String = "",
    /** 排名所在省份（data_page.energyStat.province），用于「超越xx车友」 */
    val energyProvince: String = "",
    val adMileagePercent: String = "",
    val adMileage: Double? = null
)

data class TripsData(
    val details: List<TripDetail> = emptyList(),
    val tracks: Map<String, List<TrackPoint>> = emptyMap()
)

data class TripDetailData(
    val detail: TripDetail? = null,
    val fullTrack: List<TrackPoint> = emptyList()
)

data class ChargingData(
    val records: List<ChargeRecord> = emptyList()
)

data class EfficiencyData(
    val months: List<MonthStats> = emptyList(),
    val extremes: ExtremeResult = ExtremeResult()
)

data class ImportResult(
    val total: Int = 0,
    val imported: Int = 0,
    val failed: Int = 0,
    val message: String = ""
)

// 避免 domain 包直接依赖 core 的命名冲突，简单桥接
object TimeUtilBridge {
    fun dayKey(value: String?): String = com.ldstudio.micarassistant.core.TimeUtil.dayKey(value)
    fun dayKey(value: Long?): String = com.ldstudio.micarassistant.core.TimeUtil.dayKey(value)
}
