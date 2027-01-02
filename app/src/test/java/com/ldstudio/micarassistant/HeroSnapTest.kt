package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.domain.HeroSnap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeroSnapTest {
    private val heroPx = 270f * 3f
    private val collapsePx = (270f * 3f).toInt()

    @Test
    fun expandedBelowThresholdSnapsBackToExpanded() {
        assertEquals(0, HeroSnap.target(10, heroPx, collapsePx, expanded = true))
        assertEquals(0, HeroSnap.target((heroPx * 0.19f).toInt(), heroPx, collapsePx, expanded = true))
    }

    @Test
    fun expandedAtTwentyPercentCollapses() {
        assertEquals(collapsePx, HeroSnap.target((heroPx * 0.20f).toInt(), heroPx, collapsePx, expanded = true))
        assertEquals(collapsePx, HeroSnap.target((heroPx * 0.45f).toInt(), heroPx, collapsePx, expanded = true))
    }

    @Test
    fun collapsedPullingDownBelowFiftyPercentExpands() {
        assertEquals(0, HeroSnap.target((heroPx * 0.49f).toInt(), heroPx, collapsePx, expanded = false))
        assertEquals(0, HeroSnap.target((heroPx * 0.50f).toInt(), heroPx, collapsePx, expanded = false))
    }

    @Test
    fun collapsedAboveFiftyPercentStaysCollapsed() {
        assertEquals(collapsePx, HeroSnap.target((heroPx * 0.51f).toInt(), heroPx, collapsePx, expanded = false))
    }

    @Test
    fun endpointsAndBeyondCollapseNotHandled() {
        assertNull(HeroSnap.target(0, heroPx, collapsePx, expanded = true))
        assertNull(HeroSnap.target(collapsePx, heroPx, collapsePx, expanded = false))
        assertNull(HeroSnap.target(collapsePx + 120, heroPx, collapsePx, expanded = false))
        assertNull(HeroSnap.target(40, heroPx, 0, expanded = true))
    }
}
