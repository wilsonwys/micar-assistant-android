package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.domain.CoordTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoordTransformTest {
    @Test
    fun hefeiTripDetailConvertsToTrackCoordinate() {
        // 小米 trip/detail 终点（WGS-84）与 trip/track 末点（GCJ-02）实际样本
        val (lat, lng) = CoordTransform.wgs84ToGcj02(31.709023, 117.279128)
        assertEquals(31.707046, lat, 2e-5)
        assertEquals(117.284628, lng, 2e-5)
        // 偏移量约 500m，不能忽略
        assertTrue(kotlin.math.abs(lng - 117.279128) > 0.004)
    }

    @Test
    fun beijingKnownSampleMatchesGcj02() {
        val (lat, lng) = CoordTransform.wgs84ToGcj02(39.9087, 116.3975)
        assertEquals(39.9101, lat, 5e-4)
        assertEquals(116.4037, lng, 5e-4)
    }

    @Test
    fun outsideChinaAndInvalidCoordinatesPassThrough() {
        val (lat, lng) = CoordTransform.wgs84ToGcj02(48.8566, 2.3522)
        assertEquals(48.8566, lat, 0.0)
        assertEquals(2.3522, lng, 0.0)
        assertTrue(CoordTransform.outOfChina(48.8566, 2.3522))
        assertFalse(CoordTransform.outOfChina(31.7, 117.2))

        val (nLat, nLng) = CoordTransform.wgs84ToGcj02(Double.NaN, 117.2)
        assertTrue(nLat.isNaN())
        assertEquals(117.2, nLng, 0.0)
    }
}
