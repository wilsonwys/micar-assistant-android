package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.data.repo.mergeTracks
import com.ldstudio.micarassistant.data.repo.mergeTripDetails
import com.ldstudio.micarassistant.domain.DataParsers
import com.ldstudio.micarassistant.domain.GeoUtils
import com.ldstudio.micarassistant.domain.TrackPoint
import com.ldstudio.micarassistant.domain.TrackSpeed
import com.ldstudio.micarassistant.domain.TripDetail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripLoadOptimizationTest {
    /** 生成以约 100 km/h 匀速北行的分段轨迹；stepSec 为相邻点时间间隔 */
    private fun constantSpeedTrackJson(count: Int, stepSec: Int = 18, invalidEvery: Int = 0): String {
        val speedMps = 100_000.0 / 3600.0
        val dLat = speedMps * stepSec / 111194.9
        val base = TimeUtil.parseTime("2026-01-05 08:00:00")!!
        val pts = (0 until count).joinToString(",") { i ->
            if (invalidEvery > 0 && i % invalidEvery == 3) {
                """{"longitude":"null","latitude":"31.0","times":"2026-01-05 08:00:00"}"""
            } else {
                val t = TimeUtil.formatDateTime(base + i * stepSec * 1000L)
                val lat = 31.0 + dLat * i
                """{"longitude":"117.0","latitude":"$lat","times":"$t"}"""
            }
        }
        return """{"tripId":"t1","locationTrack":[$pts]}"""
    }

    @Test
    fun footprintColorsFromFullTrackThenDecimates() {
        val obj = Json.parseToJsonElement(constantSpeedTrackJson(37)).jsonObject
        val full = DataParsers.parseTrackPoints(obj)
        val slim = DataParsers.slimTrack(full)
        // 先抽稀到 4 点步长后相邻点间隔 72 秒，超过 60 秒有效阈值 → 速度着色失效（足迹页原先的 bug）
        assertNull(TrackSpeed.build(slim))

        val line = GeoUtils.buildTrackLines(
            details = listOf(TripDetail(tripId = "t1")),
            tracks = mapOf("t1" to full)
        ).single()
        val speed = line.speedTrack
        assertNotNull(speed)
        // 绘制点仍然抽稀到约 1/4，避免足迹页线条过重
        assertTrue(line.points.size <= 12)
        assertEquals(100f, speed!!.maxKmh, 3f)
        assertTrue(speed.segmentSpeedsKmh.all { it > 90f })
        // 100 km/h 相对基准最高速度应落在通畅色带（亮绿），非红/橙
        assertEquals(TrackSpeed.colorFor(100f, speed.maxKmh), speed.segmentColor(0))
    }

    @Test
    fun footprintFallsBackToSlimGeometryWithoutTimes() {
        val json = """{"locationTrack":[
            {"longitude":"117.0","latitude":"31.0"},
            {"longitude":"117.0","latitude":"31.1"},
            {"longitude":"117.0","latitude":"31.2"}
        ]}"""
        val obj = Json.parseToJsonElement(json).jsonObject
        val pts = DataParsers.parseTrackPoints(obj)
        val line = GeoUtils.buildTrackLines(
            details = listOf(TripDetail(tripId = "t1")),
            tracks = mapOf("t1" to pts)
        ).single()
        assertNull(line.speedTrack)
        assertEquals(3, line.points.size)
    }

    @Test
    fun mergeTripDetailsReplacesByIdAndKeepsOrder() {
        val old = listOf(
            TripDetail(tripId = "a", startTime = 3_000L, startLocation = "旧"),
            TripDetail(tripId = "b", startTime = 2_000L)
        )
        val incoming = listOf(
            TripDetail(tripId = "a", startTime = 3_000L, startLocation = "新"),
            TripDetail(tripId = "c", startTime = 4_000L)
        )
        val merged = mergeTripDetails(old, incoming)
        assertEquals(listOf("c", "a", "b"), merged.map { it.tripId })
        assertEquals("新", merged.first { it.tripId == "a" }.startLocation)
    }

    @Test
    fun mergeTracksOverridesOnlyChangedTrips() {
        val p1 = listOf(TrackPoint(117.0, 31.0, 1_000L))
        val p2 = listOf(TrackPoint(118.0, 32.0, 2_000L))
        val old = mapOf("a" to p1, "b" to p1)
        val merged = mergeTracks(old, mapOf("a" to p2, "c" to p2))
        assertEquals(p2, merged["a"])
        assertEquals(p1, merged["b"])
        assertEquals(p2, merged["c"])
    }

    @Test
    fun fastTimeFormatsMatchGenericPath() {
        val space = TimeUtil.parseTime("2026-01-05 08:00:15")
        assertEquals(space, TimeUtil.parseTime("2026-01-05T08:00:15"))
        assertEquals(TimeUtil.parseTime("2026-1-5 8:00:15"), space)
        assertEquals(TimeUtil.parseTime("2026-01-05"), TimeUtil.parseTime("2026-01-05 00:00:00"))
        val epoch = java.time.Instant.parse("2026-01-05T00:00:15Z").toEpochMilli().toString()
        assertEquals(space, TimeUtil.parseTime(epoch))
    }
}
