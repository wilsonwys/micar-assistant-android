package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.data.sync.buildTripDays
import com.ldstudio.micarassistant.data.sync.mergeTripDays
import com.ldstudio.micarassistant.data.sync.tripRecheckFrom
import com.ldstudio.micarassistant.data.sync.trimEmptyDays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TripDayPlannerTest {
    private val now = TimeUtil.parseTime("2026-12-30 08:00:00")!!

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

    @Test
    fun probeCoversEveryDaySinceLastCompletedSync() {
        // 上次完整同步在 60 天前（超过最近 2 天与固定 45 天探测窗口）
        val lastDone = TimeUtil.parseTime("2026-10-31 09:00:00")!!
        val days = buildTripDays(active = emptyList(), lastDone = lastDone, now = now)
        assertEquals(61, days.size)
        assertEquals("20261230", days.first())
        assertEquals("20261031", days.last())
        assertTrue(days.contains("20261115"))
        assertTrue(days.contains("20261201"))
        // 倒序且连续
        val sorted = days.sortedDescending()
        assertEquals(sorted, days)
    }

    @Test
    fun probeStillCoversRecentWindowWhenLastSyncWasRecent() {
        val lastDone = TimeUtil.parseTime("2026-12-25 09:00:00")!!
        val days = buildTripDays(active = emptyList(), lastDone = lastDone, now = now)
        // 固定探测窗口 46 天（今天到 45 天前），最近同步日已包含在内
        assertEquals(46, days.size)
        assertTrue(days.contains("20261225"))
        assertTrue(days.contains("20261115"))
    }

    @Test
    fun probeCapsAtRetentionWindow() {
        val lastDone = TimeUtil.parseTime("2024-01-01 09:00:00")!!
        val days = buildTripDays(active = emptyList(), lastDone = lastDone, now = now)
        // 最多保留 365 天：今天到 365 天前
        assertEquals(366, days.size)
        assertEquals("20251230", days.last())
    }

    @Test
    fun recheckStartsFromLastCompletedSyncDay() {
        val lastDone = TimeUtil.parseTime("2026-12-20 09:00:00")!!
        assertEquals("20261220", tripRecheckFrom(lastDone, now))
        // 没有完整同步记录时退回最近 2 天（今天与昨天）
        assertEquals("20261229", tripRecheckFrom(null, now))
    }

    @Test
    fun emptyCacheExpiresAndGetsReprobed() {
        val trimmed = trimEmptyDays(
            listOf("20261230", "20261216", "20261215", "20261201"),
            now = now
        )
        assertEquals(listOf("20261230", "20261216"), trimmed)
        assertFalse(trimmed.contains("20261215"))
        assertTrue(trimmed.contains("20261216"))
    }
}
