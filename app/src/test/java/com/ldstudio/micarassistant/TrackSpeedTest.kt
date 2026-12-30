package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.DataParsers
import com.ldstudio.micarassistant.domain.ReplayPath
import com.ldstudio.micarassistant.domain.TrackPoint
import com.ldstudio.micarassistant.domain.TrackSpeed
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackSpeedTest {
    private val baseTime = 1_700_000_000_000L
    private val darkRed = 0xFFB71C1C.toInt()
    private val brightGreen = 0xFF7ED957.toInt()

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
    fun normalizedColorBandRunsFromDarkRedToDarkGreen() {
        // 归一化比例 0 → 深红（拥堵），1 → 亮绿（通畅）
        assertEquals(darkRed, TrackSpeed.colorFor(0f, 100f))
        assertEquals(brightGreen, TrackSpeed.colorFor(100f, 100f))
        val slowR = (TrackSpeed.colorFor(0f, 100f) shr 16) and 0xFF
        val slowG = (TrackSpeed.colorFor(0f, 100f) shr 8) and 0xFF
        assertTrue("最慢路段应为红色系", slowR > slowG)
        val fastR = (TrackSpeed.colorFor(100f, 100f) shr 16) and 0xFF
        val fastG = (TrackSpeed.colorFor(100f, 100f) shr 8) and 0xFF
        assertTrue("最快路段应为绿色系", fastG > fastR)
        // 图例为 6 种不同颜色（通畅 → 拥堵）
        assertEquals(6, TrackSpeed.legendColors.size)
        assertEquals(6, TrackSpeed.legendColors.toSet().size)
        assertEquals(brightGreen, TrackSpeed.legendColors.first())
        assertEquals(darkRed, TrackSpeed.legendColors.last())
        // 相邻速度颜色平滑过渡（渐变而非跳变）
        val a = TrackSpeed.colorFor(40f, 100f)
        val b = TrackSpeed.colorFor(40.1f, 100f)
        val diff = Math.abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)) +
            Math.abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)) +
            Math.abs((a and 0xFF) - (b and 0xFF))
        assertTrue("相邻速度颜色差应很小，实际 $diff", diff <= 2)
    }

    @Test
    fun slowTripIsNormalizedToItsOwnPeak() {
        // 慢速行程（最高 30 km/h）按本次最高速度归一化：最快段仍为通畅亮绿，静止为拥堵深红
        val slowTrip = TrackSpeed.build(constantTrack(30.0, 12))!!
        assertEquals(30.0, slowTrip.maxKmh.toDouble(), 3.0)
        assertFalse(slowTrip.cappedAtMax)
        assertEquals(brightGreen, slowTrip.pointColors().first())
        assertEquals(darkRed, TrackSpeed.colorFor(0f, slowTrip.maxKmh))
        // 同一相对比例在慢行程与 120 km/h 基准下颜色一致（各自按最高速度归一化）
        assertEquals(TrackSpeed.colorFor(15f, 30f), TrackSpeed.colorFor(60f, 120f))
        assertEquals(TrackSpeed.colorFor(30f, 30f), TrackSpeed.colorFor(120f, 120f))
    }

    @Test
    fun peakAbove120IsCapped() {
        // 最高速度超过 120 km/h 时，归一化基准取 120
        val fastTrip = TrackSpeed.build(constantTrack(150.0, 12))!!
        assertEquals(TrackSpeed.NORMALIZED_MAX_KMH, fastTrip.maxKmh)
        assertTrue(fastTrip.peakKmh > TrackSpeed.NORMALIZED_MAX_KMH)
        assertTrue(fastTrip.cappedAtMax)
        assertEquals(brightGreen, TrackSpeed.colorFor(120f, fastTrip.maxKmh))
        assertEquals(brightGreen, TrackSpeed.colorFor(150f, fastTrip.maxKmh))
        assertEquals(TrackSpeed.colorFor(60f, 120f), TrackSpeed.colorFor(60f, fastTrip.maxKmh))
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
    fun sparseTrackKeepsSpeedingAfterDownsample() {
        // 600 个点、每 20 秒一个，抽稀到 161 点后相邻间隔约 40~60 秒以上；
        // 先全量算速度可避免抽稀后大量段超过 60 秒被误判无效而整体回退单色
        val pts = constantTrack(100.0, 600, stepSec = 20L)
        val track = TrackSpeed.build(pts)
        assertNotNull(track)
        track!!
        assertTrue("抽稀后仍应保留有效速度", track.segmentSpeedsKmh.any { it > 80f })
        assertEquals(100.0, track.maxKmh.toDouble(), 8.0)
        assertEquals(brightGreen, track.pointColors().first())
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
