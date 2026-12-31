package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.data.repo.mergeTracks
import com.ldstudio.micarassistant.data.repo.mergeTripDetails
import com.ldstudio.micarassistant.domain.DataParsers
import com.ldstudio.micarassistant.domain.TrackPoint
import com.ldstudio.micarassistant.domain.TripDetail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TripLoadOptimizationTest {
    private fun trackJson(count: Int, invalidEvery: Int = 0): String {
        val pts = (0 until count).joinToString(",") { i ->
            when {
                invalidEvery > 0 && i % invalidEvery == 3 ->
                    """{"longitude":"null","latitude":"31.0$i","times":"2026-01-05 08:00:00"}"""
                else ->
                    """{"longitude":"117.0$i","latitude":"31.0$i","times":"2026-01-05 08:${(i / 60) % 60}:${(i % 60).toString().padStart(2, '0')}"}"""
            }
        }
        return """{"tripId":"t1","locationTrack":[$pts]}"""
    }

    @Test
    fun parseSlimTrackMatchesFullParseThenSlim() {
        val obj = Json.parseToJsonElement(trackJson(37, invalidEvery = 7)).jsonObject
        val expected = DataParsers.slimTrack(DataParsers.parseTrackPoints(obj))
        val actual = DataParsers.parseSlimTrack(obj)
        assertEquals(expected, actual)
        assertTrue(actual.size < 37)
        assertEquals(expected.first(), actual.first())
        assertEquals(expected.last(), actual.last())
    }

    @Test
    fun parseSlimTrackKeepsAllShortTracksAndDropsInvalid() {
        val shortObj = Json.parseToJsonElement(trackJson(8, invalidEvery = 4)).jsonObject
        val expected = DataParsers.slimTrack(DataParsers.parseTrackPoints(shortObj))
        val actual = DataParsers.parseSlimTrack(shortObj)
        assertEquals(expected, actual)
        assertEquals(6, actual.size)
        val empty = Json.parseToJsonElement("""{"locationTrack":[{"longitude":"null","latitude":"31.0"}]}""").jsonObject
        assertTrue(DataParsers.parseSlimTrack(empty).isEmpty())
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
