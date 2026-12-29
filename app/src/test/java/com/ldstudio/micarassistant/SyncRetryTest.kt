package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.Constants
import com.ldstudio.micarassistant.core.SyncPhases
import com.ldstudio.micarassistant.data.sync.CURSOR_REPAIR_VERSION
import com.ldstudio.micarassistant.data.sync.SyncCursor
import com.ldstudio.micarassistant.data.sync.cursorNeedsWork
import com.ldstudio.micarassistant.data.sync.duePendingTripIds
import com.ldstudio.micarassistant.data.sync.nextTripRetryAt
import com.ldstudio.micarassistant.data.sync.nextTripRetryDelayMs
import com.ldstudio.micarassistant.data.sync.normalizeCursor
import com.ldstudio.micarassistant.data.sync.shouldFetchTripList
import com.ldstudio.micarassistant.data.sync.shouldSyncOnLaunch
import com.ldstudio.micarassistant.data.sync.tripRetryDelayMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncRetryTest {
    @Test
    fun tripRetryBackoffFollowsScheduleAndCapsAtFourHours() {
        assertEquals(60_000L, tripRetryDelayMs(0))
        assertEquals(60_000L, tripRetryDelayMs(1))
        assertEquals(180_000L, tripRetryDelayMs(2))
        assertEquals(600_000L, tripRetryDelayMs(3))
        assertEquals(1_800_000L, tripRetryDelayMs(4))
        assertEquals(3_600_000L, tripRetryDelayMs(5))
        assertEquals(7_200_000L, tripRetryDelayMs(6))
        assertEquals(14_400_000L, tripRetryDelayMs(7))
        assertEquals(14_400_000L, tripRetryDelayMs(8))
        assertEquals(14_400_000L, tripRetryDelayMs(99))
        assertEquals(14_400_000L, Constants.TRIP_RETRY_BACKOFF_MS.last())
    }

    @Test
    fun dueAndNextRetryTimeUsePendingQueue() {
        val now = 1_000_000L
        val cursor = SyncCursor(
            pendingTrips = listOf("due_no_time", "due_old", "future"),
            tripRetryAt = mapOf("due_old" to now - 1, "future" to now + 60_000)
        )
        assertEquals(listOf("due_no_time", "due_old"), duePendingTripIds(cursor, now))
        assertEquals(0L, nextTripRetryAt(cursor))

        val futureOnly = cursor.copy(
            pendingTrips = listOf("future", "later"),
            tripRetryAt = mapOf("future" to now + 60_000, "later" to now + 180_000)
        )
        assertEquals(emptyList<String>(), duePendingTripIds(futureOnly, now))
        assertEquals(now + 60_000, nextTripRetryAt(futureOnly))
        assertEquals(60_000L, nextTripRetryDelayMs(futureOnly, now))
        assertNull(nextTripRetryDelayMs(futureOnly.copy(phase = SyncPhases.DETAILS), now))
        assertNull(nextTripRetryDelayMs(SyncCursor(), now))
        assertEquals(0L, nextTripRetryDelayMs(futureOnly.copy(tripRetryAt = emptyMap()), now))
    }

    @Test
    fun recentTripListAlwaysRefetchedAndOldDaysSkipExistingOrEmpty() {
        val recheckFrom = "20261226"
        assertTrue(shouldFetchTripList("20261227", recheckFrom, exists = true, emptyDays = emptySet(), expired = false))
        assertTrue(shouldFetchTripList("20261226", recheckFrom, exists = true, emptyDays = setOf("20261226"), expired = false))
        assertFalse(shouldFetchTripList("20261225", recheckFrom, exists = true, emptyDays = emptySet(), expired = false))
        assertTrue(shouldFetchTripList("20261225", recheckFrom, exists = false, emptyDays = emptySet(), expired = false))
        assertFalse(shouldFetchTripList("20261225", recheckFrom, exists = false, emptyDays = setOf("20261225"), expired = false))
        assertFalse(shouldFetchTripList("20261225", recheckFrom, exists = false, emptyDays = emptySet(), expired = true))
    }

    @Test
    fun launchSyncOnlyWhenAutoSyncEnabledAndIntervalElapsed() {
        val now = 10_000_000_000L
        val minute = 60_000L
        assertFalse(shouldSyncOnLaunch(autoSyncEnabled = false, intervalMinutes = 60, lastRun = null, now = now))
        assertTrue(shouldSyncOnLaunch(autoSyncEnabled = true, intervalMinutes = 60, lastRun = null, now = now))
        assertFalse(
            shouldSyncOnLaunch(autoSyncEnabled = true, intervalMinutes = 60, lastRun = now - 30 * minute, now = now)
        )
        assertTrue(
            shouldSyncOnLaunch(autoSyncEnabled = true, intervalMinutes = 60, lastRun = now - 61 * minute, now = now)
        )
        // 间隔下限 15 分钟：即使配置 5 分钟也不会过于频繁触发
        assertFalse(
            shouldSyncOnLaunch(autoSyncEnabled = true, intervalMinutes = 5, lastRun = now - 10 * minute, now = now)
        )
        // 间隔上限 24 小时
        assertTrue(
            shouldSyncOnLaunch(
                autoSyncEnabled = true,
                intervalMinutes = 60 * 48,
                lastRun = now - 24 * 60 * minute,
                now = now
            )
        )
    }

    @Test
    fun legacySkippedTripsMigrateIntoPendingQueueWithoutCooldown() {
        val now = 1_800_000_000_000L
        val legacy = SyncCursor(
            phase = SyncPhases.CARS,
            pendingTrips = listOf("keep", "dup"),
            tripAttempts = mapOf("dup" to 1),
            tripRetryAt = mapOf("dup" to now + 60_000, "legacy" to now + 3_600_000),
            skippedTrips = mapOf(
                "dup" to now - 1000,
                "legacy" to now - 1000,
                "old_only" to now - 1000
            ),
            repairVersion = CURSOR_REPAIR_VERSION
        )
        val migrated = normalizeCursor(legacy)
        assertEquals(listOf("keep", "dup", "legacy", "old_only"), migrated.pendingTrips)
        assertTrue(migrated.skippedTrips.isEmpty())
        assertEquals(3, migrated.tripAttempts["dup"])
        assertEquals(3, migrated.tripAttempts["legacy"])
        assertEquals(3, migrated.tripAttempts["old_only"])
        assertFalse(migrated.tripRetryAt.containsKey("dup"))
        assertFalse(migrated.tripRetryAt.containsKey("legacy"))
        assertTrue(duePendingTripIds(migrated, now).containsAll(listOf("dup", "legacy", "old_only")))

        // 没有旧字段时保持原对象，避免无谓落盘
        val clean = SyncCursor(repairVersion = CURSOR_REPAIR_VERSION)
        assertSame(clean, normalizeCursor(clean))
    }

    @Test
    fun completedCursorWithResidualIndicesDoesNotNeedWork() {
        val now = 10_000_000L
        val completed = SyncCursor(
            phase = SyncPhases.CARS,
            months = listOf("202612"),
            monthIdx = 1,
            chargeMonths = listOf("202612"),
            chargeIdx = 1,
            doneChargeMonths = listOf("202612"),
            activeDays = listOf("20261227", "20261226"),
            dayIdx = 2,
            pendingTrips = listOf("later"),
            tripRetryAt = mapOf("later" to now + 60_000),
            repairVersion = CURSOR_REPAIR_VERSION
        )
        assertFalse(cursorNeedsWork(completed, now))
        assertTrue(cursorNeedsWork(completed, now + 60_000))
        assertTrue(cursorNeedsWork(completed.copy(tripRetryAt = emptyMap()), now))
        assertTrue(cursorNeedsWork(completed.copy(phase = SyncPhases.DETAILS), now))
        assertFalse(cursorNeedsWork(SyncCursor(phase = SyncPhases.CARS, repairVersion = CURSOR_REPAIR_VERSION), now))
    }
}
