package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.RecentEnergyCalculator
import com.ldstudio.micarassistant.domain.TripDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecentEnergyTest {
    private val now = TimeUtil.parseTime("2026-12-31 12:00:00")!!

    private fun trip(dayTime: String, km: Double, kwh: Double?) = TripDetail(
        tripId = "$dayTime-$km",
        startTime = TimeUtil.parseTime(dayTime),
        mileageMeters = km * 1000,
        energyConsumption = kwh
    )

    @Test
    fun aggregatesAverageAndBestWithin30Days() {
        val details = listOf(
            trip("2026-12-20 08:00:00", 10.0, 2.0), // 20 kWh/100km
            trip("2026-12-25 09:00:00", 20.0, 3.0), // 15 kWh/100km（最佳）
            trip("2026-12-26 10:00:00", 2.0, 0.2), // 10 kWh/100km，但不足 5km 不参与最佳
            trip("2026-11-01 08:00:00", 100.0, 1.0), // 窗口外，忽略
            trip("2026-12-27 08:00:00", 0.0, 1.0), // 里程无效，忽略
            trip("2026-12-28 08:00:00", 10.0, null), // 无能耗，忽略
            trip("2026-12-29 08:00:00", 10.0, 0.0) // 能耗为 0，忽略
        )
        val result = RecentEnergyCalculator.compute(details, now, overallAvg = 17.0)
        assertEquals(3, result.tripCount)
        assertEquals(32.0, result.totalKm, 1e-6)
        assertEquals(5.2, result.totalKwh, 1e-6)
        assertEquals(16.25, result.avgKwhPer100!!, 1e-6)
        assertEquals(15.0, result.bestKwhPer100!!, 1e-6)
        assertEquals((17.0 - 16.25) / 17.0 * 100.0, result.diffVsOverallPct!!, 1e-6)
    }

    @Test
    fun bestEnergyFallsBackWhenNoTripReaches5Km() {
        val details = listOf(
            trip("2026-12-20 08:00:00", 2.0, 0.18), // 9 kWh/100km
            trip("2026-12-21 08:00:00", 3.0, 0.33) // 11 kWh/100km
        )
        val result = RecentEnergyCalculator.compute(details, now)
        assertEquals(9.0, result.bestKwhPer100!!, 1e-6)
        assertNull(result.diffVsOverallPct)
    }

    @Test
    fun emptyWindowReturnsEmptySummary() {
        val result = RecentEnergyCalculator.compute(
            listOf(trip("2026-10-01 08:00:00", 10.0, 2.0)),
            now,
            overallAvg = 18.0
        )
        assertEquals(0, result.tripCount)
        assertNull(result.avgKwhPer100)
        assertNull(result.bestKwhPer100)
        assertNull(result.diffVsOverallPct)
        assertEquals(30, result.windowDays)
    }

    @Test
    fun higherRecentAverageProducesNegativeDiff() {
        val details = listOf(trip("2026-12-20 08:00:00", 10.0, 2.5)) // 25 kWh/100km
        val result = RecentEnergyCalculator.compute(details, now, overallAvg = 20.0)
        assertEquals(-25.0, result.diffVsOverallPct!!, 1e-6)
    }
}
