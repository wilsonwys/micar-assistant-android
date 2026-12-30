package com.ldstudio.micarassistant.domain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 轨迹回放路径：把全量轨迹均匀抽稀到可控点数，并按累计里程计算任意进度对应的位置。
 * 这样回放时长稳定在 4~20 秒，不会因为轨迹点成千上万而看起来不动。
 */
class ReplayPath private constructor(
    val points: List<TrackPoint>,
    private val cumulative: DoubleArray,
    /** 每段速度（km/h），size = points.size - 1；轨迹缺少时间戳时为 null */
    private val speeds: FloatArray?
) {
    val size: Int get() = points.size

    /** 回放进度所在段的速度（km/h）；无速度数据返回 null */
    fun speedAt(progress: Float): Float? {
        val s = speeds ?: return null
        if (points.size < 2 || s.isEmpty()) return null
        val p = progress.coerceIn(0f, 1f).toDouble()
        val total = cumulative.last()
        val seg: Int = if (total <= 0.0) {
            (p * (points.size - 1)).toInt().coerceIn(0, points.size - 2)
        } else {
            val target = total * p
            var lo = 0
            var hi = cumulative.lastIndex
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (cumulative[mid] < target) lo = mid + 1 else hi = mid
            }
            (if (lo == 0) 0 else lo - 1).coerceIn(0, s.lastIndex)
        }
        return s.getOrNull(seg)
    }

    fun pointAt(progress: Float): TrackPoint {
        if (points.isEmpty()) return TrackPoint(0.0, 0.0)
        if (points.size == 1) return points[0]
        val p = progress.coerceIn(0f, 1f).toDouble()
        val total = cumulative.last()
        if (total <= 0.0) {
            val idx = (p * (points.size - 1)).roundToInt().coerceIn(0, points.lastIndex)
            return points[idx]
        }
        val target = total * p
        var lo = 0
        var hi = cumulative.lastIndex
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (cumulative[mid] < target) lo = mid + 1 else hi = mid
        }
        if (lo == 0) return points[0]
        val a = points[lo - 1]
        val b = points[lo]
        val seg = cumulative[lo] - cumulative[lo - 1]
        val t = if (seg <= 0.0) 0.0 else ((target - cumulative[lo - 1]) / seg).coerceIn(0.0, 1.0)
        return TrackPoint(
            lng = a.lng + (b.lng - a.lng) * t,
            lat = a.lat + (b.lat - a.lat) * t
        )
    }

    companion object {
        private const val EARTH_RADIUS_M = 6371000.0

        fun build(raw: List<TrackPoint>, maxPoints: Int = 240): ReplayPath? {
            val valid = raw.filter { it.lng.isFinite() && it.lat.isFinite() }
            if (valid.isEmpty()) return null
            val limit = maxPoints.coerceAtLeast(2)
            val pts: List<TrackPoint> = if (valid.size <= limit) {
                valid
            } else {
                val out = ArrayList<TrackPoint>(limit)
                val step = (valid.size - 1).toDouble() / (limit - 1).toDouble()
                for (i in 0 until limit) {
                    out.add(valid[(i * step).roundToInt().coerceIn(0, valid.lastIndex)])
                }
                out
            }
            val cum = DoubleArray(pts.size)
            for (i in 1 until pts.size) {
                cum[i] = cum[i - 1] + distanceMeters(pts[i - 1], pts[i])
            }
            val speeds = TrackSpeed.segmentSpeeds(pts)
            return ReplayPath(pts, cum, speeds)
        }

        private fun distanceMeters(a: TrackPoint, b: TrackPoint): Double {
            val lat1 = Math.toRadians(a.lat)
            val lat2 = Math.toRadians(b.lat)
            val dLat = lat2 - lat1
            val dLng = Math.toRadians(b.lng - a.lng)
            val h = sin(dLat / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLng / 2).pow(2)
            return 2 * EARTH_RADIUS_M * asin(min(1.0, sqrt(h)))
        }
    }
}
