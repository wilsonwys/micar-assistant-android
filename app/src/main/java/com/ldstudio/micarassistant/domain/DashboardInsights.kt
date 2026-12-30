package com.ldstudio.micarassistant.domain

import com.ldstudio.micarassistant.core.TimeUtil
import java.time.LocalDate

/**
 * 由本地已有数据派生的速览指标：不新增接口，只对行程摘要、月度统计与充电记录做聚合。
 * 日期口径统一为北京时间自然日（yyyy-MM-dd），today 可注入便于单测。
 */
data class DashboardInsights(
    // 行车
    val todayKm: Double = 0.0,
    val todayTrips: Int = 0,
    val todayDurationMs: Double = 0.0,
    val yesterdayKm: Double = 0.0,
    val weekKm: Double = 0.0,
    val weekTrips: Int = 0,
    val km7: Double = 0.0,
    val monthKm: Double = 0.0,
    val monthTrips: Int = 0,
    val avgTripKm: Double? = null,
    val avgTripDurationMs: Double? = null,
    val longestTripKm: Double? = null,
    val longestTripDay: String = "",
    val maxSpeed: Double? = null,
    val maxSpeedDay: String = "",
    /** 最近一次行程的结束时间（停车时间） */
    val lastTripEndTime: Long? = null,
    val adMileage: Double? = null,
    val adPercent: Double? = null,
    // 充电
    val todayChargeCount: Int = 0,
    val todayChargeEnergy: Double = 0.0,
    val monthChargeCount: Int = 0,
    val monthChargeEnergy: Double = 0.0,
    val avgChargeEnergy: Double? = null,
    val totalChargeEnergy: Double = 0.0,
    val dcCount: Int = 0,
    val acCount: Int = 0,
    val latestChargeDurationSec: Double? = null,
    // 当前自然月的月度统计
    val monthAvailDays: Double? = null,
    val monthEnergy: Double? = null,
    val monthAvgEnergy: Double? = null,
    val monthMaxTrip: Double? = null
) {
    companion object {
        private val COMPACT_DAY = Regex("^\\d{8}$")

        fun of(d: DashboardData?, today: String = TimeUtil.todayCst()): DashboardInsights {
            if (d == null) return DashboardInsights()
            val todayDate = runCatching { LocalDate.parse(today) }.getOrNull() ?: return DashboardInsights()
            val todayKey = todayDate.toString()
            val yesterdayKey = todayDate.minusDays(1).toString()
            val weekStart = todayDate.minusDays((todayDate.dayOfWeek.value - 1).toLong())
            val weekDays = generateSequence(weekStart) { it.plusDays(1) }
                .takeWhile { !it.isAfter(todayDate) }
                .map { it.toString() }
                .toSet()
            val last7Days = (0L..6L).map { todayDate.minusDays(it).toString() }.toSet()
            val monthKey = todayKey.take(7)
            val monthCompact = monthKey.replace("-", "")

            // 行程按自然日聚合；无行程摘要的日期用月度统计里的每日里程补齐
            val tripsByDay = d.trips
                .filter { (it.tripStartTime ?: it.tripEndTime) != null }
                .groupBy { TimeUtil.dayKey(it.tripStartTime ?: it.tripEndTime) }
                .filterKeys { it.isNotBlank() }
            val statKmByDay = HashMap<String, Double>()
            for (m in d.months) {
                for (dm in m.dayMileages) {
                    val key = when {
                        COMPACT_DAY.matches(dm.date) ->
                            "${dm.date.take(4)}-${dm.date.substring(4, 6)}-${dm.date.substring(6, 8)}"
                        else -> TimeUtil.dayKey(dm.date)
                    }
                    if (key.isNotBlank()) statKmByDay[key] = dm.mileage
                }
            }
            fun resolvedKm(day: String): Double {
                val dayTrips = tripsByDay[day]
                if (dayTrips != null) return dayTrips.sumOf { it.km }
                return statKmByDay[day] ?: 0.0
            }
            fun tripsIn(days: Set<String>): List<TripSummary> =
                tripsByDay.filterKeys { it in days }.values.flatten()

            val todayTrips = tripsByDay[todayKey].orEmpty()
            val weekTrips = tripsIn(weekDays)
            val monthTrips = tripsByDay.filterKeys { it.startsWith(monthKey) }.values.flatten()

            val officialMonthKm = d.months.firstOrNull { it.month == monthCompact }?.monthMileage
            val statMonthKm = d.months.filter { it.month == monthCompact }
                .flatMap { it.dayMileages }
                .sumOf { it.mileage }
            val tripsMonthKm = monthTrips.sumOf { it.km }
            val monthKm = maxOf(officialMonthKm ?: statMonthKm, tripsMonthKm)

            // 平均单次：优先近 30 天，缺失时退回全部已同步行程
            val last30Start = todayDate.minusDays(29).toString()
            val recent30 = d.trips.filter {
                val day = TimeUtil.dayKey(it.tripStartTime ?: it.tripEndTime)
                day >= last30Start && day <= todayKey
            }
            val avgBase = if (recent30.isNotEmpty()) recent30 else d.trips
            val avgKmBase = avgBase.filter { it.km > 0 }
            val avgDurBase = avgBase.filter { it.durationMs > 0 }
            val longest = d.trips.filter { it.km > 0 }.maxByOrNull { it.km }
            val fastest = d.trips
                .filter { (it.maxSpeed ?: 0.0) > 0 }
                .maxByOrNull { it.maxSpeed ?: 0.0 }
            val lastTripEndTime = d.trips
                .mapNotNull { it.tripEndTime }
                .filter { it > 0 }
                .maxOrNull()

            val totalMileage = d.status.totalMileage ?: d.summary.totalMileage
            val adMileage = d.summary.adMileage?.takeIf { it > 0 }
            val adPercent = d.summary.adMileagePercent.trim().trimEnd('%').toDoubleOrNull()
                ?: if (adMileage != null && totalMileage != null && totalMileage > 0) {
                    adMileage / totalMileage * 100.0
                } else null

            // 充电记录
            fun chargeDay(c: ChargeRecord): String {
                val day = TimeUtil.dayKey(c.date)
                return day.ifBlank { TimeUtil.dayKey(c.startTime) }
            }
            val charges = d.charges
            val todayCharges = charges.filter { chargeDay(it) == todayKey }
            val monthCharges = charges.filter { chargeDay(it).startsWith(monthKey) }
            val dcCount = charges.count { it.isDc }

            val curMonth = d.months.firstOrNull { it.month == monthCompact }

            return DashboardInsights(
                todayKm = resolvedKm(todayKey),
                todayTrips = todayTrips.size,
                todayDurationMs = todayTrips.sumOf { it.durationMs },
                yesterdayKm = resolvedKm(yesterdayKey),
                weekKm = weekDays.sumOf { resolvedKm(it) },
                weekTrips = weekTrips.size,
                km7 = last7Days.sumOf { resolvedKm(it) },
                monthKm = monthKm,
                monthTrips = monthTrips.size,
                avgTripKm = if (avgKmBase.isNotEmpty()) avgKmBase.sumOf { it.km } / avgKmBase.size else null,
                avgTripDurationMs = if (avgDurBase.isNotEmpty()) avgDurBase.sumOf { it.durationMs } / avgDurBase.size else null,
                longestTripKm = longest?.km,
                longestTripDay = longest?.let { TimeUtil.dayKey(it.tripStartTime ?: it.tripEndTime) }.orEmpty(),
                maxSpeed = fastest?.maxSpeed,
                maxSpeedDay = fastest?.let { TimeUtil.dayKey(it.tripStartTime ?: it.tripEndTime) }.orEmpty(),
                lastTripEndTime = lastTripEndTime,
                adMileage = adMileage,
                adPercent = adPercent,
                todayChargeCount = todayCharges.size,
                todayChargeEnergy = todayCharges.sumOf { it.energy },
                monthChargeCount = monthCharges.size,
                monthChargeEnergy = monthCharges.sumOf { it.energy },
                avgChargeEnergy = if (charges.isNotEmpty()) charges.sumOf { it.energy } / charges.size else null,
                totalChargeEnergy = charges.sumOf { it.energy },
                dcCount = dcCount,
                acCount = charges.size - dcCount,
                latestChargeDurationSec = charges.firstOrNull()?.durationSec?.takeIf { it > 0 },
                monthAvailDays = curMonth?.availDays,
                monthEnergy = curMonth?.totalEnergyConsumption,
                monthAvgEnergy = curMonth?.avgEnergyConsumption,
                monthMaxTrip = curMonth?.maxTripMileage
            )
        }
    }
}
