package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.ui.components.CHART_MAX_ZOOM
import com.ldstudio.micarassistant.ui.components.ChartViewport
import com.ldstudio.micarassistant.ui.components.panByPixels
import com.ldstudio.micarassistant.ui.components.pinchTo
import org.junit.Assert.assertEquals
import org.junit.Test

class MileageChartViewportTest {
    @Test
    fun pinchZoomAroundCenterKeepsAnchorIndex() {
        val base = ChartViewport(1f, 0f, 100)
        val next = base.pinchTo(2f, 0.5f, 0.5f)
        assertEquals(2f, next.zoom, 0.001f)
        assertEquals(49.5f, base.start + 0.5f * (base.visible - 1f), 0.01f)
        assertEquals(49.5f, next.start + 0.5f * (next.visible - 1f), 0.01f)
        assertEquals(50f, next.visible, 0.001f)
    }

    @Test
    fun pinchAtLeftEdgeAnchorsStart() {
        val next = ChartViewport(1f, 0f, 100).pinchTo(4f, 0f, 0f)
        assertEquals(0f, next.start, 0.001f)
        assertEquals(4f, next.zoom, 0.001f)
    }

    @Test
    fun pinchMovingFocusPansInSameGesture() {
        val base = ChartViewport(1f, 0f, 100)
        val next = base.pinchTo(2f, 0.5f, 0.75f)
        val anchor = base.start + 0.5f * (base.visible - 1f)
        val movedAnchor = next.start + 0.75f * (next.visible - 1f)
        assertEquals(anchor, movedAnchor, 0.01f)
        assertEquals(true, next.start < base.pinchTo(2f, 0.5f, 0.5f).start)
    }

    @Test
    fun pinchZoomOutToOneResetsPanAndClampsMaxZoom() {
        val zoomed = ChartViewport(3f, 0.4f, 100)
        val reset = zoomed.pinchTo(0.2f, 0.5f, 0.5f)
        assertEquals(1f, reset.zoom, 0.001f)
        assertEquals(0f, reset.pan, 0.001f)
        val clamped = ChartViewport(1f, 0f, 100).pinchTo(99f, 0.5f, 0.5f)
        assertEquals(CHART_MAX_ZOOM, clamped.zoom, 0.001f)
    }

    @Test
    fun panByPixelsMovesViewportAndClampsAtEdges() {
        val base = ChartViewport(2f, 0.5f, 100) // visible 50, maxStart 50, start 25
        val right = base.panByPixels(dxPx = 40f, chartWidthPx = 400f)
        assertEquals(20f, right.start, 0.01f) // 向右拖动 -> 时间轴回到更早
        val left = base.panByPixels(dxPx = -40f, chartWidthPx = 400f)
        assertEquals(30f, left.start, 0.01f)
        val over = base.panByPixels(dxPx = 10000f, chartWidthPx = 400f)
        assertEquals(0f, over.start, 0.001f)
        val overLeft = base.panByPixels(dxPx = -10000f, chartWidthPx = 400f)
        assertEquals(overLeft.maxStart, overLeft.start, 0.001f)
    }

    @Test
    fun panAtOneXIsNoop() {
        val base = ChartViewport(1f, 0f, 100)
        val next = base.panByPixels(dxPx = 120f, chartWidthPx = 400f)
        assertEquals(1f, next.zoom, 0.001f)
        assertEquals(0f, next.pan, 0.001f)
    }
}
