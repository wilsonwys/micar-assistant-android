package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.SyncPhases
import com.ldstudio.micarassistant.data.sync.SyncCursor
import com.ldstudio.micarassistant.data.sync.SyncProgress
import com.ldstudio.micarassistant.data.sync.estimateRemainingMs
import com.ldstudio.micarassistant.data.sync.formatDurationMs
import com.ldstudio.micarassistant.data.sync.normalizeCursor
import com.ldstudio.micarassistant.data.sync.syncProgressOf
import com.ldstudio.micarassistant.data.sync.CURSOR_REPAIR_VERSION
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncProgressTest {
    @Test
    fun phaseNumbersAndSubProgress() {
        val cars = SyncCursor()
        val p1 = syncProgressOf(cars)
        assertEquals(1, p1.phaseNumber)
        assertEquals(9, p1.phaseCount)
        assertEquals(0f, p1.overall, 0.0001f)

        val months = SyncCursor(
            phase = SyncPhases.MONTH_STATS,
            months = listOf("202601", "202602", "202603", "202604"),
            monthIdx = 1
        )
        val p2 = syncProgressOf(months)
        assertEquals(3, p2.phaseNumber)
        assertEquals(1, p2.stepDone)
        assertEquals(4, p2.stepTotal)
        assertEquals((2f + 0.25f) / 9f, p2.overall, 0.0001f)

        val charges = SyncCursor(
            phase = SyncPhases.CHARGES,
            chargeMonths = listOf("202611", "202612"),
            chargeIdx = 2
        )
        val p3 = syncProgressOf(charges)
        assertEquals(6, p3.phaseNumber)
        assertEquals((5f + 1f) / 9f, p3.overall, 0.0001f)

        val tripDays = SyncCursor(
            phase = SyncPhases.TRIP_DAYS,
            activeDays = listOf("20261218", "20261217", "20261216", "20261215"),
            dayIdx = 2
        )
        val p4 = syncProgressOf(tripDays)
        assertEquals(8, p4.phaseNumber)
        assertEquals(2, p4.stepDone)
        assertEquals(4, p4.stepTotal)
        assertEquals((7f + 0.5f) / 9f, p4.overall, 0.0001f)

        val details = SyncCursor(
            phase = SyncPhases.DETAILS,
            pendingTrips = listOf("t1", "t2", "t3", "t4"),
            detailTotal = 10
        )
        val p5 = syncProgressOf(details)
        assertEquals(9, p5.phaseNumber)
        assertEquals(6, p5.stepDone)
        assertEquals(10, p5.stepTotal)
        assertEquals((8f + 0.6f) / 9f, p5.overall, 0.0001f)

        val done = SyncCursor(phase = SyncPhases.DONE)
        val p6 = syncProgressOf(done)
        assertEquals(1f, p6.overall, 0.0001f)
        assertEquals(9, p6.phaseNumber)
    }

    @Test
    fun estimatesRemainingAndFormatsDuration() {
        assertNull(estimateRemainingMs(SyncProgress(1, 9, 0, 0, 0.05f), 10_000L))
        assertNull(estimateRemainingMs(SyncProgress(1, 9, 0, 0, 0.5f), 2_000L))
        val eta = estimateRemainingMs(SyncProgress(5, 9, 0, 0, 0.5f), 30_000L)
        assertNotNull(eta)
        assertEquals(30_000L, eta)
        assertNull(estimateRemainingMs(SyncProgress(9, 9, 1, 1, 1f), 30_000L))

        assertEquals("0 秒", formatDurationMs(0L))
        assertEquals("45 秒", formatDurationMs(45_900L))
        assertEquals("1 分 05 秒", formatDurationMs(65_000L))
        assertEquals("12 分 00 秒", formatDurationMs(12 * 60 * 1000L))
    }

    @Test
    fun legacyCursorClearsDetailTotal() {
        val legacy = SyncCursor(
            phase = SyncPhases.DETAILS,
            pendingTrips = listOf("t1", "t2"),
            detailTotal = 20,
            repairVersion = CURSOR_REPAIR_VERSION - 1
        )
        val repaired = normalizeCursor(legacy)
        assertEquals(0, repaired.detailTotal)
        assertEquals(SyncPhases.CARS, repaired.phase)
        assertTrue(repaired.pendingTrips.isEmpty())
    }
}
