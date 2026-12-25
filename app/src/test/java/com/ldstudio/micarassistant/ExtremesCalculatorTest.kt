package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.domain.ExtremesCalculator
import com.ldstudio.micarassistant.domain.PerfItem
import com.ldstudio.micarassistant.domain.TripDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtremesCalculatorTest {
    private fun trip(
        id: String,
        km: Double,
        energy: Double,
        safety: String? = null
    ) = TripDetail(
        tripId = id,
        startTimeRaw = "2026-12-25 08:00:00",
        endTimeRaw = "2026-12-25 08:30:00",
        mileageMeters = km * 1000.0,
        durationMs = 30 * 60000.0,
        avgSpeed = km * 2.0,
        maxSpeed = 60.0,
        energyConsumption = energy,
        drivingPerformance = if (safety == null) emptyList() else listOf(PerfItem("安全", safety))
    )

    @Test
    fun expandsEnergyAndScoreExtremes() {
        val result = ExtremesCalculator.compute(
            listOf(
                trip("a", 10.0, 3.0, "100"),
                trip("b", 20.0, 4.0, "92"),
                trip("c", 5.0, 1.5, null)
            )
        )
        fun value(key: String): Double = result.items.first { it.key == key }.numericValue!!
        fun tripId(key: String): String = result.items.first { it.key == key }.tripId
        assertEquals(4.0, value("maxEnergy"), 0.01)
        assertEquals("b", tripId("maxEnergy"))
        assertEquals(1.5, value("minEnergy"), 0.01)
        assertEquals("c", tripId("minEnergy"))
        // 百公里电耗：a=30, b=20, c=30
        assertEquals(30.0, value("worstEfficiency"), 0.01)
        assertEquals(20.0, value("bestEfficiency"), 0.01)
        assertEquals("b", tripId("bestEfficiency"))
        assertEquals(100.0, value("bestSafety"), 0.01)
        assertEquals("a", tripId("bestSafety"))
        assertTrue(result.items.any { it.key == "longest" })
    }
}
