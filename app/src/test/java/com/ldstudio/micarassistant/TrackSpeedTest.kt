package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.DataParsers
import com.ldstudio.micarassistant.domain.ReplayPath
import com.ldstudio.micarassistant.domain.TrackPoint
import com.ldstudio.micarassistant.domain.TrackSpeed
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackSpeedTest {
    private val baseTime = 1_700_000_000_000L

    /** 沿纬度方向以恒定速度移动的轨迹（1 度纬度约 111194.9m） */
    private fun constantTrack(speedKmh: Double, count: Int, stepSec: Long = 10L): List<TrackPoint> {
        val mps = speedKmh / 3.6
        val dLat = mps * stepSec / 111194.9
        return (0 until count).map { i ->
            TrackPoint(117.0, 31.0 + dLat * i, baseTime + i * stepSec * 1000L)
        }
    }

    @Test
    fun computesSpeedFromPositionAndTime() {
        val speeds = TrackSpeed.segmentSpeeds(constantTrack(60.0, 10))
        assertNotNull(speeds)
        speeds!!.forEach { assertEquals(60.0, it.toDouble(), 4.0) }
    }

    @Test
    fun missingTimesFallBackToNull() {
        val pts = (0 until 10).map { TrackPoint(117.0, 31.0 + it * 0.001) }
        assertNull(TrackSpeed.segmentSpeeds(pts))
        assertNull(TrackSpeed.build(pts))
        assertNull(TrackSpeed.maxSpeedKmh(pts))
        val replay = ReplayPath.build(pts)
        assertNotNull(replay)
        assertNull(replay!!.speedAt(0.5f))
    }

    @Test
    fun slowIsDarkRedAndFastIsLightGreen() {
        val slow = TrackSpeed.colorFor(0f, 100f)
        val fast = TrackSpeed.colorFor(100f, 100f)
        assertEquals(0xFFB71C1C.toInt(), slow)
        assertEquals(0xFF8BC34A.toInt(), fast)
        val slowR = (slow shr 16) and 0xFF
        val slowG = (slow shr 8) and 0xFF
        assertTrue("慢速应为红色系", slowR > slowG)
        val fastR = (fast shr 16) and 0xFF
        val fastG = (fast shr 8) and 0xFF
        assertTrue("快速应为绿色系", fastG > fastR)
        // 相邻速度颜色平滑过渡（渐变而非跳变）
        val a = TrackSpeed.colorFor(40f, 100f)
        val b = TrackSpeed.colorFor(40.1f, 100f)
        val diff = Math.abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)) +
            Math.abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)) +
            Math.abs((a and 0xFF) - (b and 0xFF))
        assertTrue("相邻速度颜色差应很小，实际 $diff", diff <= 2)
    }

    @Test
    fun invalidTimeGapsAreFilledNotAmplified() {
        val pts = constantTrack(40.0, 12).toMutableList()
        // 制造一段重复时间（dt=0）与一段超长间隔（dt=120s），不应产生无穷大或异常速度
        pts[4] = pts[4].copy(timeMs = pts[3].timeMs)
        pts[8] = pts[8].copy(timeMs = pts[7].timeMs!! + 120_000L)
        val speeds = TrackSpeed.segmentSpeeds(pts)
        assertNotNull(speeds)
        speeds!!.forEach { v ->
            assertTrue("速度应在合理范围，实际 $v", v >= 0f && v <= 220f)
            assertEquals(40.0, v.toDouble(), 15.0)
        }
    }

    @Test
    fun buildLimitsSegmentsAndKeepsTimes() {
        val pts = constantTrack(80.0, 1000, stepSec = 1L)
        val track = TrackSpeed.build(pts)
        assertNotNull(track)
        track!!
        assertTrue("分段点数应受控，实际 ${track.points.size}", track.points.size <= 161)
        assertEquals(track.points.size - 1, track.segmentSpeedsKmh.size)
        assertEquals(track.points.size, track.pointColors().size)
        assertEquals(80.0, track.maxKmh.toDouble(), 6.0)
        // 首尾点保留
        assertEquals(pts.first(), track.points.first())
        assertEquals(pts.last(), track.points.last())
    }

    @Test
    fun replaySpeedAtReturnsSegmentSpeed() {
        val pts = constantTrack(30.0, 50, stepSec = 2L)
        val replay = ReplayPath.build(pts)
        assertNotNull(replay)
        for (p in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
            val v = replay!!.speedAt(p)
            assertNotNull(v)
            assertEquals(30.0, v!!.toDouble(), 4.0)
        }
    }

    @Test
    fun parseTrackPointsReadsTimesAsBeijingTime() {
        val json = Json.parseToJsonElement(
            """{"locationTrack":[
                {"times":"2026-01-05 08:00:00","longitude":117.0,"latitude":31.0},
                {"times":"2026-01-05 08:00:15","longitude":117.001,"latitude":31.0005}
            ]}"""
        ).jsonObject
        val pts = DataParsers.parseTrackPoints(json)
        assertEquals(2, pts.size)
        assertEquals(TimeUtil.parseTime("2026-01-05 08:00:00"), pts[0].timeMs)
        assertEquals(TimeUtil.parseTime("2026-01-05 08:00:15"), pts[1].timeMs)
        val speeds = TrackSpeed.segmentSpeeds(pts)
        assertNotNull(speeds)
        assertTrue("由坐标与时间可算出正速度", speeds!![0] > 0f)
    }
}
