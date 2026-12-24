package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.DayMileage
import com.ldstudio.micarassistant.domain.ExtremesCalculator
import com.ldstudio.micarassistant.domain.MileageCalculator
import com.ldstudio.micarassistant.domain.MonthStats
import com.ldstudio.micarassistant.domain.TripDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MileageAndExtremesTest {
    @Test
    fun mileageCurveAndTail() {
        val months = listOf(
            MonthStats(
                month = "202001",
                dayMileages = listOf(DayMileage("20200101", 10.0), DayMileage("20200102", 5.5))
            )
        )
        val data = MileageCalculator.compute(months, 20.0)
        assertEquals(2, data.points.size)
        assertEquals(10.0, data.points[0].second, 0.001)
        assertEquals(15.5, data.points[1].second, 0.001)
        assertEquals("2020-01-02", data.statsThrough)
        assertNotNull(data.tail)
        assertEquals(20.0, data.tail!!.second, 0.001)
        assertEquals(TimeUtil.todayCst(), data.tail!!.first)
    }

    @Test
    fun mileageNoTailWhenCurrentEqualsLast() {
        val months = listOf(MonthStats(month = "202001", dayMileages = listOf(DayMileage("20200101", 10.0))))
        val data = MileageCalculator.compute(months, 10.0)
        assertNull(data.tail)
    }

    @Test
    fun extremesMatchWebRules() {
        val details = listOf(
            TripDetail(
                tripId = "a", startTimeRaw = "2026-12-01 08:00:00", endTimeRaw = "2026-12-01 08:30:00",
                startLocation = "家", endLocation = "公司", mileageMeters = 20000.0, durationMs = 30 * 60000.0,
                avgSpeed = 40.0, maxSpeed = 120.0
            ),
            TripDetail(
                tripId = "b", startTimeRaw = "2026-12-02 09:15:00", endTimeRaw = "2026-12-02 09:25:00",
                startLocation = "公司", endLocation = "商场", mileageMeters = 5000.0, durationMs = 10 * 60000.0,
                avgSpeed = 30.0, maxSpeed = 180.0
            ),
            TripDetail(
                tripId = "c", startTimeRaw = "2026-12-03 23:00:00", endTimeRaw = "2026-12-03 23:10:00",
                startLocation = "商场", endLocation = "家", mileageMeters = 12000.0, durationMs = 60 * 60000.0,
                avgSpeed = 12.0, maxSpeed = 80.0
            )
        )
        val ex = ExtremesCalculator.compute(details)
        assertEquals(3, ex.total)
        fun value(key: String) = ex.items.first { it.key == key }
        assertEquals("a", value("longest").tripId)
        assertEquals(20.0, value("longest").numericValue!!, 0.01)
        assertEquals("b", value("shortest").tripId)
        assertEquals("c", value("longestTime").tripId)
        assertEquals("08:00", value("earliestStart").textValue)
        assertEquals("23:00", value("latestStart").textValue)
        // 最高速度只统计 >=10km 的行程，b(5km) 的 180 被过滤
        assertEquals("a", value("topSpeed").tripId)
        assertEquals(120.0, value("topSpeed").numericValue!!, 0.01)
    }
}
