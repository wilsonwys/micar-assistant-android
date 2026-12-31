package com.ldstudio.micarassistant.domain

import com.ldstudio.micarassistant.core.TimeUtil

/**
 * 近 30 天能耗汇总：由本地行程详情里的 `tripEnergyConsumption`（kWh）与里程聚合，
 * 不新增接口；用于总览「近30天能耗」整行卡片。
 */
data class RecentEnergy30(
    val windowDays: Int = 30,
    /** 有效行程数（时间在窗口内且里程、能耗均大于 0） */
    val tripCount: Int = 0,
    val totalKm: Double = 0.0,
    val totalKwh: Double = 0.0,
    /** 平均电耗（kWh/100km），按里程加权 */
    val avgKwhPer100: Double? = null,
    /** 最佳电耗（kWh/100km），取窗口内单次行程的最低值 */
    val bestKwhPer100: Double? = null,
    /** 近 30 天平均电耗相对累计平均的变化（%）：正数表示低于累计平均（更省），负数表示高于累计 */
    val diffVsOverallPct: Double? = null
)

object RecentEnergyCalculator {
    private const val DAY_MS = 86_400_000L
    private const val MIN_BEST_KM = 5.0
    private const val FALLBACK_BEST_KM = 1.0

    /**
     * @param details 本地缓存的行程详情
     * @param nowMs 当前时间（毫秒）
     * @param windowDays 统计窗口天数，默认 30 天
     * @param overallAvg 累计平均电耗（kWh/100km），用于计算差值百分比
     */
    fun compute(
        details: List<TripDetail>,
        nowMs: Long,
        windowDays: Int = 30,
        overallAvg: Double? = null
    ): RecentEnergy30 {
        val since = nowMs - windowDays * DAY_MS
        val rows = details.mapNotNull { d ->
            val start = d.startTime ?: TimeUtil.parseTime(d.startTimeRaw) ?: return@mapNotNull null
            if (start < since || start > nowMs) return@mapNotNull null
            val km = d.km
            val kwh = d.energyConsumption ?: return@mapNotNull null
            if (km <= 0.0 || kwh <= 0.0) return@mapNotNull null
            Row(km, kwh, kwh / km * 100.0)
        }
        if (rows.isEmpty()) return RecentEnergy30(windowDays = windowDays)

        val totalKm = rows.sumOf { it.km }
        val totalKwh = rows.sumOf { it.kwh }
        val avg = if (totalKm > 0.0) totalKwh / totalKm * 100.0 else null
        // 最佳电耗优先看 5km 以上行程，避免挪车等超短行程拉低数值；不足时依次放宽到 1km / 全部行程
        val bestPool = rows.filter { it.km >= MIN_BEST_KM }
            .ifEmpty { rows.filter { it.km >= FALLBACK_BEST_KM } }
            .ifEmpty { rows }
        val best = bestPool.minOfOrNull { it.per100 }
        val diff = if (avg != null && overallAvg != null && overallAvg > 0.0) {
            (overallAvg - avg) / overallAvg * 100.0
        } else null
        return RecentEnergy30(
            windowDays = windowDays,
            tripCount = rows.size,
            totalKm = totalKm,
            totalKwh = totalKwh,
            avgKwhPer100 = avg,
            bestKwhPer100 = best,
            diffVsOverallPct = diff
        )
    }

    private data class Row(val km: Double, val kwh: Double, val per100: Double)
}
