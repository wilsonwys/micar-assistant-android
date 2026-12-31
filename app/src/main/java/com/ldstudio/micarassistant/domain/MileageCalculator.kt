package com.ldstudio.micarassistant.domain

import com.ldstudio.micarassistant.core.Constants
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.core.arr
import com.ldstudio.micarassistant.core.long
import com.ldstudio.micarassistant.core.num
import com.ldstudio.micarassistant.core.obj
import com.ldstudio.micarassistant.core.str
import kotlinx.serialization.json.JsonObject

object MileageCalculator {
    fun compute(months: List<MonthStats>, statusTotalMileage: Double?): MileageData {
        val dayMileage = LinkedHashMap<String, Double>()
        for (m in months) {
            for (d in m.dayMileages) {
                val s = d.date
                if (!Regex("^\\d{8}$").matches(s)) continue
                val key = "${s.take(4)}-${s.substring(4, 6)}-${s.substring(6, 8)}"
                dayMileage[key] = d.mileage
            }
        }
        val days = dayMileage.keys.sorted()
        val points = mutableListOf<Pair<String, Double>>()
        var cum = 0.0
        for (day in days) {
            cum += dayMileage[day] ?: 0.0
            points.add(day to Math.round(cum * 10) / 10.0)
        }
        val lastStatDay = days.lastOrNull()
        val today = TimeUtil.todayCst()
        val current = if (statusTotalMileage != null && points.isNotEmpty()) statusTotalMileage else null
        val tail = if (current != null && lastStatDay != null && today > lastStatDay &&
            points.isNotEmpty() && current > points.last().second
        ) {
            today to current
        } else null
        return MileageData(points = points, statsThrough = lastStatDay, current = current, today = today, tail = tail)
    }
}

object DataParsers {
    fun parseMonthStats(obj: JsonObject): MonthStats {
        val cs = obj.obj("commonStats")
        val es = obj.obj("energyStats")
        val ds = obj.obj("dayStats")
        val ns = obj.obj("noaStats")
        val month = obj.str("month") ?: ""
        val days = ds?.arr("dayMileages")?.mapNotNull { e ->
            val d = e as? JsonObject ?: return@mapNotNull null
            val date = d.str("date") ?: return@mapNotNull null
            DayMileage(date, d.num("mileage") ?: 0.0)
        } ?: emptyList()
        return MonthStats(
            month = month,
            monthMileage = cs?.num("monthMileage"),
            availDays = cs?.num("availDays"),
            avgEnergyConsumption = es?.num("avgEnergyConsumption"),
            bestEnergyConsumption = es?.num("bestEnergyConsumption"),
            totalEnergyConsumption = es?.num("totalEnergyConsumption"),
            maxTripMileage = ds?.num("maxTripMileage"),
            dayMileages = days,
            maxTripDurationSec = ds?.num("maxTripDuration"),
            adMileageMeters = ns?.num("adMileage"),
            hnoaMileageMeters = ns?.num("hnoaMileage"),
            cnoaMileageMeters = ns?.num("cnoaMileage"),
            basicPilotMileageMeters = ns?.num("basicPilotMileage"),
            apaCnt = ns?.num("apaCnt")?.toInt(),
            avpCnt = ns?.num("avpCnt")?.toInt(),
            drivingEnergyPercent = es?.num("drivingEnergyPercent"),
            tempCtrlEnergyPercent = es?.num("tempCtrlEnergyPercent"),
            deviceEnergyPercent = es?.num("deviceEnergyPercent"),
            otherEnergyPercent = es?.num("otherEnergyPercent")
        )
    }

    fun parseChargeRecord(obj: JsonObject, occurredOn: String?): ChargeRecord {
        val start = TimeUtil.parseTime(obj.str("startTime"))
        return ChargeRecord(
            chargeId = obj.str("chargeId") ?: "",
            startTime = start,
            energy = obj.num("energy") ?: 0.0,
            type = obj.str("type") ?: "",
            durationSec = obj.num("duration") ?: 0.0,
            batteryEnergy = obj.num("batteryEnergy") ?: 0.0,
            date = occurredOn ?: TimeUtil.dayKey(start)
        )
    }

    fun parseTripSummary(trip: JsonObject, dayStr: String): TripSummary {
        val start = TimeUtil.parseTime(trip.str("tripStartTime"))
        val end = TimeUtil.parseTime(trip.str("tripEndTime"))
        return TripSummary(
            tripId = trip.str("tripId") ?: "",
            dayStr = dayStr,
            tripStartTime = start,
            tripEndTime = end,
            mileageMeters = trip.num("drivingMileage") ?: 0.0,
            durationMs = trip.num("drivingDuration") ?: 0.0,
            startLocation = trip.str("startLocation") ?: "",
            endLocation = trip.str("endLocation") ?: "",
            avgSpeed = trip.num("avgSpeed"),
            maxSpeed = trip.num("maxSpeed")
        )
    }

    fun parseTripDetail(obj: JsonObject): TripDetail {
        val startRaw = obj.str("tripStartTime") ?: ""
        val endRaw = obj.str("tripEndTime") ?: ""
        val perf = obj.arr("drivingPerformance").mapNotNull { e ->
            val p = e as? JsonObject ?: return@mapNotNull null
            PerfItem(p.str("item") ?: "", p.str("score") ?: "")
        }
        val eperf = obj.arr("energyPerformance").mapNotNull { e ->
            val p = e as? JsonObject ?: return@mapNotNull null
            PerfItem(p.str("item") ?: "", p.str("score") ?: "")
        }
        return TripDetail(
            tripId = obj.str("tripId") ?: "",
            startTimeRaw = startRaw,
            endTimeRaw = endRaw,
            startTime = TimeUtil.parseTime(startRaw),
            endTime = TimeUtil.parseTime(endRaw),
            startLocation = obj.str("tripStartLocation") ?: "",
            endLocation = obj.str("tripEndLocation") ?: "",
            mileageMeters = obj.num("drivingMileage") ?: 0.0,
            durationMs = obj.num("drivingDuration") ?: 0.0,
            avgSpeed = obj.num("avgSpeed"),
            maxSpeed = obj.num("maxSpeed"),
            energyConsumption = obj.num("tripEnergyConsumption"),
            // 不同版本/车型的 trip/detail 可能用不同字段名，优先取非零的 NOA 里程（单位均为米）
            noaMileageMeters = listOf(
                "noaMileage", "noaMileageMeters", "noaDistance", "noaDistanceMeters", "pilotMileage"
            ).mapNotNull { obj.num(it) }.firstOrNull { it > 0.0 } ?: 0.0,
            drivingPerformance = perf,
            energyPerformance = eperf,
            startLng = okCoord(obj.str("tripStartLongitude")),
            startLat = okCoord(obj.str("tripStartLatitude")),
            endLng = okCoord(obj.str("tripEndLongitude")),
            endLat = okCoord(obj.str("tripEndLatitude"))
        )
    }

    fun okCoord(v: String?): Double? {
        if (v.isNullOrBlank()) return null
        if (v.equals("null", ignoreCase = true)) return null
        val n = v.toDoubleOrNull() ?: return null
        return if (n.isFinite()) n else null
    }

    fun parseTrackPoints(raw: JsonObject): List<TrackPoint> {
        return raw.arr("locationTrack").mapNotNull { e ->
            val p = e as? JsonObject ?: return@mapNotNull null
            val lng = okCoord(p.str("longitude"))
            val lat = okCoord(p.str("latitude"))
            val time = TimeUtil.parseTime(p.str("times") ?: p.str("time"))
            if (lng != null && lat != null) TrackPoint(lng, lat, time) else null
        }
    }

    fun slimTrack(points: List<TrackPoint>, step: Int = Constants.FOOTPRINT_TRACK_STEP): List<TrackPoint> {
        if (points.size <= 8) return points
        val out = mutableListOf<TrackPoint>()
        var i = 0
        while (i < points.size) {
            out.add(points[i])
            i += step
        }
        val last = points.last()
        if (out.lastOrNull() != last) out.add(last)
        return out
    }
}

object GeoUtils {
    fun buildTrackLines(
        details: List<TripDetail>,
        tracks: Map<String, List<TrackPoint>>,
        selectedId: String? = null,
        days: Set<String>? = null
    ): List<TrackLine> {
        val detailMap = details.associateBy { it.tripId }
        val out = mutableListOf<TrackLine>()
        for ((id, ptsRaw) in tracks) {
            val d = detailMap[id]
            val day = d?.dayKey ?: ""
            if (days != null && !days.contains(day)) continue
            if (ptsRaw.isEmpty()) continue
            val selected = !selectedId.isNullOrBlank() && selectedId == id
            // 足迹页轨迹量很大：先在完整轨迹上计算逐段速度与基准最高速度，再按 4 点步长抽稀聚合速度，
            // 与行程详情页（TrackSpeed.build）一致，避免先抽稀导致相邻点间隔超过 60 秒被判无效而整条变色。
            val maxSegments = ((ptsRaw.size - 1) / Constants.FOOTPRINT_TRACK_STEP).coerceAtLeast(2)
            val speedTrack = TrackSpeed.build(ptsRaw, maxSegments)
            val points = speedTrack?.points ?: DataParsers.slimTrack(ptsRaw)
            if (points.isEmpty()) continue
            out.add(
                TrackLine(
                    tripId = id,
                    points = points,
                    start = points.first(),
                    end = points.last(),
                    startLabel = d?.startLocation ?: "",
                    endLabel = d?.endLocation ?: "",
                    selected = selected,
                    weight = if (selected) 3f else 2f,
                    opacity = if (selected) 1f else 0.75f,
                    speedTrack = speedTrack
                )
            )
        }
        return out
    }
}
