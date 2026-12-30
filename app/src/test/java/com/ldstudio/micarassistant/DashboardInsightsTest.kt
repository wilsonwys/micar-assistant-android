package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.ChargeRecord
import com.ldstudio.micarassistant.domain.DashboardData
import com.ldstudio.micarassistant.domain.DashboardInsights
import com.ldstudio.micarassistant.domain.DataPageSummary
import com.ldstudio.micarassistant.domain.DayMileage
import com.ldstudio.micarassistant.domain.MonthStats
import com.ldstudio.micarassistant.domain.TripSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DashboardInsightsTest {
    private val today = "2026-12-30" // 周三

    private fun ms(dayTime: String): Long = TimeUtil.parseTime(dayTime)!!

    private fun trip(
        id: String,
        start: String,
        km: Double,
        minutes: Double = 10.0,
        maxSpeed: Double? = null
    ) = TripSummary(
        tripId = id,
        tripStartTime = ms(start),
        mileageMeters = km * 1000,
        durationMs = minutes * 60000,
        maxSpeed = maxSpeed
    )

    private fun charge(day: String, energy: Double, type: String, durationSec: Double = 0.0) = ChargeRecord(
        chargeId = "$day-$energy",
        startTime = ms("$day 12:00:00"),
        energy = energy,
        type = type,
        durationSec = durationSec,
        date = day
    )

    private fun baseData() = DashboardData(
        trips = listOf(
            trip("t1", "2026-12-30 08:00:00", 5.0, 10.0, 60.0),
            trip("t2", "2026-12-30 18:00:00", 3.0, 20.0, 80.0),
            trip("t3", "2026-12-29 09:00:00", 12.5, 30.0, 90.0),
            trip("t4", "2026-12-28 09:00:00", 4.0, 15.0),
            trip("t5", "2026-12-27 09:00:00", 20.0, 60.0),
            trip("t6", "2026-12-24 09:00:00", 3.0, 12.0),
            trip("t7", "2026-12-01 09:00:00", 7.0, 25.0),
            trip("t8", "2026-11-30 09:00:00", 30.0, 45.0)
        ),
        months = listOf(
            MonthStats(
                month = "202612",
                monthMileage = 100.0,
                availDays = 20.0,
                avgEnergyConsumption = 13.5,
                bestEnergyConsumption = 10.2,
                totalEnergyConsumption = 180.0,
                maxTripMileage = 55.0,
                dayMileages = listOf(
                    DayMileage("20261230", 8.0),
                    DayMileage("20261229", 12.5),
                    DayMileage("20261228", 4.0),
                    DayMileage("20261227", 20.0),
                    DayMileage("20261226", 6.0),
                    DayMileage("20261225", 0.0),
                    DayMileage("20261224", 3.0)
                )
            )
        ),
        charges = listOf(
            charge("2026-12-30", 30.0, "DC", 3600.0),
            charge("2026-12-10", 20.0, "AC", 7200.0),
            charge("2026-11-20", 10.0, "DC", 1800.0)
        ),
        summary = DataPageSummary(
            totalMileage = 1000.0,
            adMileage = 250.0,
            adMileagePercent = "25.0%"
        )
    )

    @Test
    fun tripInsightsAggregateByNaturalDay() {
        val i = DashboardInsights.of(baseData(), today)
        assertEquals(8.0, i.todayKm, 1e-6)
        assertEquals(2, i.todayTrips)
        assertEquals(30 * 60000.0, i.todayDurationMs, 1e-6)
        assertEquals(12.5, i.yesterdayKm, 1e-6)
        // 本周从周一 12-28 起算：12-28 4 + 12-29 12.5 + 12-30 8
        assertEquals(24.5, i.weekKm, 1e-6)
        assertEquals(4, i.weekTrips)
        // 近 7 天 12-24..12-30：行程 47.5，另 12-26 无行程摘要，由每日里程补 6
        assertEquals(53.5, i.km7, 1e-6)
        // 本月里程取官方月度统计与行程汇总较大值
        assertEquals(100.0, i.monthKm, 1e-6)
        assertEquals(7, i.monthTrips)
        // 平均单次（近 30 天）
        assertEquals(54.5 / 7, i.avgTripKm!!, 1e-6)
        assertEquals(172 * 60000.0 / 7, i.avgTripDurationMs!!, 1e-6)
        // 最长单次与最高车速（含上月行程）
        assertEquals(30.0, i.longestTripKm!!, 1e-6)
        assertEquals("2026-11-30", i.longestTripDay)
        assertEquals(90.0, i.maxSpeed!!, 1e-6)
        assertEquals("2026-12-29", i.maxSpeedDay)
        assertEquals(250.0, i.adMileage!!, 1e-6)
        assertEquals(25.0, i.adPercent!!, 1e-6)
    }

    @Test
    fun missingTripsFallBackToDailyMileageAndOfficialMonth() {
        val data = DashboardData(
            trips = emptyList(),
            months = listOf(
                MonthStats(
                    month = "202612",
                    monthMileage = 42.0,
                    availDays = 3.0,
                    dayMileages = listOf(
                        DayMileage("20261230", 9.5),
                        DayMileage("20261229", 2.5)
                    )
                )
            )
        )
        val i = DashboardInsights.of(data, today)
        assertEquals(9.5, i.todayKm, 1e-6)
        assertEquals(0, i.todayTrips)
        assertEquals(2.5, i.yesterdayKm, 1e-6)
        assertEquals(42.0, i.monthKm, 1e-6)
        assertEquals(0, i.monthTrips)
        assertNull(i.avgTripKm)
        assertNull(i.longestTripKm)
        assertNull(i.maxSpeed)
        assertEquals(3.0, i.monthAvailDays!!, 1e-6)
    }

    @Test
    fun monthKmUsesTripsWhenOfficialStatIsStale() {
        val data = DashboardData(
            trips = listOf(trip("a", "2026-12-30 08:00:00", 15.0), trip("b", "2026-12-29 08:00:00", 10.0)),
            months = listOf(MonthStats(month = "202612", monthMileage = 12.0))
        )
        val i = DashboardInsights.of(data, today)
        assertEquals(25.0, i.monthKm, 1e-6)
    }

    @Test
    fun chargeInsightsAggregateByDayMonthAndType() {
        val i = DashboardInsights.of(baseData(), today)
        assertEquals(1, i.todayChargeCount)
        assertEquals(30.0, i.todayChargeEnergy, 1e-6)
        assertEquals(2, i.monthChargeCount)
        assertEquals(50.0, i.monthChargeEnergy, 1e-6)
        assertEquals(20.0, i.avgChargeEnergy!!, 1e-6)
        assertEquals(60.0, i.totalChargeEnergy, 1e-6)
        assertEquals(2, i.dcCount)
        assertEquals(1, i.acCount)
        assertEquals(3600.0, i.latestChargeDurationSec!!, 1e-6)
    }

    @Test
    fun chargeFallsBackToStartTimeWhenDateMissing() {
        val rec = ChargeRecord(chargeId = "x", startTime = ms("2026-12-30 08:00:00"), energy = 11.0, type = "AC")
        val data = DashboardData(charges = listOf(rec))
        val i = DashboardInsights.of(data, today)
        assertEquals(1, i.todayChargeCount)
        assertEquals(11.0, i.todayChargeEnergy, 1e-6)
    }

    @Test
    fun adPercentFallsBackToMileageRatio() {
        val data = DashboardData(
            status = com.ldstudio.micarassistant.domain.StatusInfo(totalMileage = 200.0),
            summary = DataPageSummary(adMileage = 50.0, adMileagePercent = "")
        )
        val i = DashboardInsights.of(data, today)
        assertEquals(25.0, i.adPercent!!, 1e-6)
    }

    @Test
    fun nullOrInvalidInputReturnsEmptyInsights() {
        val empty = DashboardInsights.of(null, today)
        assertEquals(0.0, empty.todayKm, 1e-6)
        assertEquals(0, empty.todayTrips)
        assertNull(empty.avgTripKm)

        val invalid = DashboardInsights.of(baseData(), "not-a-date")
        assertEquals(0.0, invalid.todayKm, 1e-6)
        assertEquals(0, invalid.monthChargeCount)
    }

    @Test
    fun lastTripEndTimeUsesLatestTripEnd() {
        val data = DashboardData(
            trips = listOf(
                TripSummary(
                    tripId = "a",
                    tripStartTime = ms("2026-12-29 08:00:00"),
                    tripEndTime = ms("2026-12-29 08:30:00"),
                    mileageMeters = 5000.0
                ),
                TripSummary(
                    tripId = "b",
                    tripStartTime = ms("2026-12-30 17:00:00"),
                    tripEndTime = ms("2026-12-30 17:45:00"),
                    mileageMeters = 8000.0
                )
            )
        )
        val i = DashboardInsights.of(data, today)
        assertEquals(ms("2026-12-30 17:45:00"), i.lastTripEndTime)
        assertNull(DashboardInsights.of(DashboardData(), today).lastTripEndTime)
    }
}
