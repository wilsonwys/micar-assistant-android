package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.domain.ReplayPath
import com.ldstudio.micarassistant.domain.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayPathTest {
    @Test
    fun resamplesLongTrackAndKeepsEndpoints() {
        val raw = (0..999).map { i -> TrackPoint(120.0 + i * 0.001, 30.0 + i * 0.0005) }
        val path = ReplayPath.build(raw, maxPoints = 100)
        assertNotNull(path)
        path!!
        assertTrue(path.size <= 100)
        assertEquals(raw.first().lng, path.pointAt(0f).lng, 1e-9)
        assertEquals(raw.last().lng, path.pointAt(1f).lng, 1e-9)
        assertEquals(raw.last().lat, path.pointAt(1f).lat, 1e-9)
    }

    @Test
    fun interpolatesByDistance() {
        val pts = listOf(TrackPoint(120.0, 30.0), TrackPoint(120.0, 32.0))
        val path = ReplayPath.build(pts, maxPoints = 10)!!
        assertEquals(2, path.size)
        val mid = path.pointAt(0.5f)
        assertEquals(120.0, mid.lng, 1e-6)
        assertEquals(31.0, mid.lat, 1e-3)
        val quarter = path.pointAt(0.25f)
        assertEquals(30.5, quarter.lat, 1e-3)
    }

    @Test
    fun handlesSinglePointAndEmptyInput() {
        assertNull(ReplayPath.build(emptyList()))
        val path = ReplayPath.build(listOf(TrackPoint(120.0, 30.0)))!!
        assertEquals(1, path.size)
        assertEquals(30.0, path.pointAt(0.7f).lat, 1e-9)
    }
}
