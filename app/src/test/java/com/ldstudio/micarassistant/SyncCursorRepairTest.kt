package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.Constants
import com.ldstudio.micarassistant.core.SyncPhases
import com.ldstudio.micarassistant.data.repo.sortTripDetails
import com.ldstudio.micarassistant.data.sync.CURSOR_REPAIR_VERSION
import com.ldstudio.micarassistant.data.sync.SyncCursor
import com.ldstudio.micarassistant.data.sync.clearActiveFromEmptyDays
import com.ldstudio.micarassistant.data.sync.cursorNeedsWork
import com.ldstudio.micarassistant.data.sync.normalizeCursor
import com.ldstudio.micarassistant.domain.TripDetail
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncCursorRepairTest {
    @Test
    fun legacyCursorIsResetToFullInspection() {
        val json = Json { ignoreUnknownKeys = true }
        val legacy = json.decodeFromString<SyncCursor>(
            """{"phase":"details","vid":"v1","monthIdx":3,"dayIdx":8,"chargeIdx":2,
               "pendingTrips":["t1","t2"],"emptyDays":["20261210","20261130"],
               "skippedTrips":{"t3":1700000000000},"tripAttempts":{"t1":2},"records":120}"""
        )
        assertEquals(0, legacy.repairVersion)
        assertTrue(cursorNeedsWork(legacy))

        val repaired = normalizeCursor(legacy)
        assertEquals(CURSOR_REPAIR_VERSION, repaired.repairVersion)
        assertEquals(SyncPhases.CARS, repaired.phase)
        assertEquals(0, repaired.monthIdx)
        assertEquals(0, repaired.dayIdx)
        assertEquals(0, repaired.chargeIdx)
        assertTrue(repaired.pendingTrips.isEmpty())
        assertTrue(repaired.emptyDays.isEmpty())
        assertTrue(repaired.skippedTrips.isEmpty())
        assertTrue(repaired.tripRetryAt.isEmpty())
        assertTrue(repaired.tripAttempts.isEmpty())
        assertEquals(120, repaired.records)
        assertEquals("v1", repaired.vid)
        assertFalse(cursorNeedsWork(repaired))
    }

    @Test
    fun currentCursorIsNotReset() {
        val current = SyncCursor(
            phase = SyncPhases.TRIP_DAYS,
            dayIdx = 2,
            pendingTrips = listOf("t1"),
            emptyDays = listOf("20261210"),
            repairVersion = CURSOR_REPAIR_VERSION
        )
        assertTrue(cursorNeedsWork(current))
        val normalized = normalizeCursor(current)
        assertSame(current, normalized)
        assertEquals(listOf("20261210"), normalized.emptyDays)
        assertEquals(listOf("t1"), normalized.pendingTrips)
    }

    @Test
    fun finishedCursorNeedsNoWork() {
        val done = SyncCursor(phase = SyncPhases.CARS, repairVersion = CURSOR_REPAIR_VERSION)
        assertFalse(cursorNeedsWork(done))
    }

    @Test
    fun activeDaysAreClearedFromEmptyDayCache() {
        val result = clearActiveFromEmptyDays(
            emptyDays = listOf("20261130", "20261210", "20261218", "20261220"),
            activeDays = listOf("20261210", "20261218")
        )
        assertEquals(listOf("20261130", "20261220"), result)
        assertEquals(listOf("20261210"), clearActiveFromEmptyDays(listOf("20261210"), emptyList()))
        assertEquals(emptyList<String>(), clearActiveFromEmptyDays(emptyList(), listOf("20261210")))
    }

    @Test
    fun tripDetailsSortedByStartTimeWithFallbackAndDedup() {
        fun detail(id: String, start: Long?, end: Long? = null) =
            TripDetail(tripId = id, startTime = start, endTime = end)

        val sorted = sortTripDetails(
            listOf(
                detail("missing", null, null),
                detail("old", 1_000L, 1_500L),
                detail("mid", 2_000L, 2_500L),
                detail("endOnly", null, 3_000L),
                detail("mid", 2_000L, 2_900L),
                detail("new", 4_000L, 4_500L),
                detail("sameStart", 4_000L, 5_000L)
            )
        )
        assertEquals(
            listOf("sameStart", "new", "endOnly", "mid", "old", "missing"),
            sorted.map { it.tripId }
        )
    }
}
