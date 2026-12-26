package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.data.sync.mergeTripDays
import org.junit.Assert.assertEquals
import org.junit.Test

class TripDayPlannerTest {
    @Test
    fun mergesActiveRecentAndProbeDaysWithoutDuplicates() {
        val merged = mergeTripDays(
            active = listOf("20261213", "20261218", "20261130"),
            recent = listOf("20261226", "20261225"),
            probe = listOf("20261218", "20261217", "20261216"),
            cutoff = "20251227"
        )
        assertEquals(
            listOf("20261226", "20261225", "20261218", "20261217", "20261216", "20261213", "20261130"),
            merged
        )
    }

    @Test
    fun dropsInvalidFutureAndExpiredDays() {
        val merged = mergeTripDays(
            active = listOf("20251226", "20251227", "bad", "2026121", "20261210"),
            recent = emptyList(),
            probe = emptyList(),
            cutoff = "20251227"
        )
        assertEquals(listOf("20261210", "20251227"), merged)
    }
}
