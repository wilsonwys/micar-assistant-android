package com.ldstudio.micarassistant.domain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 轨迹速度计算与分段着色：
 * - 由 track 相邻点的位置与 times 时间戳计算每段速度（km/h），做异常过滤与滑动平均；
 * - 色带按绝对速度映射（不按单次行程最高速度归一化）：慢=深红（拥堵）→ 红 → 橙 → 黄 → 浅绿 → 深绿（通畅），相邻点间线性插值渐变；
 * - trip/track 只返回 times/longitude/latitude，没有道路类型字段，因此用统一绝对阈值兼顾城市与高速：
 *   城市 50~60 km/h 为浅绿/绿，高速 80+ 为深绿，拥堵（<20 km/h）在任何道路上都显示红/深红；
 * - 轨迹缺少时间戳或有效段过少时返回 null，调用方回退到单色轨迹。
 */
object TrackSpeed {
    /** 无速度数据时的默认轨迹颜色（原橙色） */
    const val DEFAULT_LINE_COLOR: Int = 0xFFFF6700.toInt()

    private const val MAX_SEGMENT_GAP_SEC = 60.0
    private const val MAX_SPEED_KMH = 220.0
    private const val EARTH_RADIUS_M = 6371000.0

    private val DARK_RED = 0xFFB71C1C.toInt()
    private val RED = 0xFFE53935.toInt()
    private val ORANGE = 0xFFFB8C00.toInt()
    private val YELLOW = 0xFFFDD835.toInt()
    private val LIGHT_GREEN = 0xFF8BC34A.toInt()
    private val DARK_GREEN = 0xFF1B5E20.toInt()

    /** 色带停靠点：速度（km/h）→ 颜色；0~8 深红（拥堵），70+ 深绿（通畅） */
    private val STOPS: Array<Pair<Float, Int>> = arrayOf(
        0f to DARK_RED,
        8f to DARK_RED,
        15f to RED,
        25f to ORANGE,
        35f to YELLOW,
        50f to LIGHT_GREEN,
        70f to DARK_GREEN,
        120f to DARK_GREEN
    )

    /** 图例色带（通畅 → 拥堵）：深绿、浅绿、黄、橙、红、深红 */
    val legendColors: List<Int> get() = listOf(DARK_GREEN, LIGHT_GREEN, YELLOW, ORANGE, RED, DARK_RED)

    data class SpeedTrack(
        val points: List<TrackPoint>,
        /** 每段速度（km/h），size = points.size - 1 */
        val segmentSpeedsKmh: FloatArray,
        /** 本段轨迹用于颜色归一化的最高速度（95 分位，km/h） */
        val maxKmh: Float
    ) {
        /** 每个点的颜色：取相邻两段速度的平均，首尾点取相邻段，实现逐点渐变 */
        fun pointColors(): List<Int> {
            val n = points.size
            val out = ArrayList<Int>(n)
            for (i in 0 until n) {
                val speed = when {
                    i == 0 -> segmentSpeedsKmh.firstOrNull() ?: 0f
                    i == n - 1 -> segmentSpeedsKmh.lastOrNull() ?: 0f
                    else -> (segmentSpeedsKmh[i - 1] + segmentSpeedsKmh[i]) / 2f
                }
                out.add(colorFor(speed))
            }
            return out
        }

        fun segmentColor(index: Int): Int {
            val speed = segmentSpeedsKmh.getOrNull(index) ?: return DEFAULT_LINE_COLOR
            return colorFor(speed)
        }
    }

    /**
     * 计算逐段速度（km/h，已平滑）。相邻点时间差 <= 0 或 > 60s 视为无效段，
     * 用邻近有效速度填充；有效段不足一半时返回 null。
     */
    fun segmentSpeeds(points: List<TrackPoint>): FloatArray? {
        if (points.size < 2) return null
        val n = points.size - 1
        val raw = DoubleArray(n) { Double.NaN }
        var valid = 0
        for (i in 0 until n) {
            val a = points[i]
            val b = points[i + 1]
            val ta = a.timeMs ?: continue
            val tb = b.timeMs ?: continue
            val dt = (tb - ta) / 1000.0
            if (dt <= 0.0 || dt > MAX_SEGMENT_GAP_SEC) continue
            val d = distanceMeters(a, b)
            raw[i] = (d / dt * 3.6).coerceIn(0.0, MAX_SPEED_KMH)
            valid++
        }
        if (valid == 0 || valid * 2 < n) return null
        val filled = DoubleArray(n)
        var last = raw.firstOrNull { !it.isNaN() } ?: 0.0
        for (i in 0 until n) {
            if (!raw[i].isNaN()) last = raw[i]
            filled[i] = last
        }
        var next = filled.last()
        for (i in n - 1 downTo 0) {
            if (!raw[i].isNaN()) next = raw[i] else filled[i] = next
        }
        // 滑动平均（±2 段）抑制 GPS 抖动导致的尖峰
        val out = FloatArray(n)
        for (i in 0 until n) {
            var sum = 0.0
            var cnt = 0
            for (j in (i - 2)..(i + 2)) {
                if (j in 0 until n) {
                    sum += filled[j]
                    cnt++
                }
            }
            out[i] = (sum / cnt).toFloat().coerceIn(0f, MAX_SPEED_KMH.toFloat())
        }
        return out
    }

    /** 构建着色轨迹：点数超过 maxSegments + 1 时均匀抽稀，最高速度取 95 分位避免尖峰 */
    fun build(points: List<TrackPoint>, maxSegments: Int = 160): SpeedTrack? {
        if (points.size < 2) return null
        val limit = maxSegments.coerceAtLeast(2) + 1
        val pts: List<TrackPoint> = if (points.size <= limit) {
            points
        } else {
            val out = ArrayList<TrackPoint>(limit)
            val step = (points.size - 1).toDouble() / (limit - 1).toDouble()
            for (i in 0 until limit) {
                out.add(points[(i * step).roundToInt().coerceIn(0, points.lastIndex)])
            }
            out
        }
        val speeds = segmentSpeeds(pts) ?: return null
        val sorted = speeds.sorted()
        val idx = ((sorted.size - 1) * 0.95).roundToInt().coerceIn(0, sorted.lastIndex)
        val maxKmh = sorted[idx].coerceAtLeast(1f)
        return SpeedTrack(pts, speeds, maxKmh)
    }

    fun maxSpeedKmh(points: List<TrackPoint>): Float? = build(points)?.maxKmh

    /** 速度 → 颜色（ARGB）：按绝对速度查色带，0~8 km/h 深红、70+ km/h 深绿，中间线性插值 */
    fun colorFor(speedKmh: Float): Int {
        val speed = speedKmh.coerceIn(0f, MAX_SPEED_KMH.toFloat())
        var lo = STOPS.first()
        var hi = STOPS.last()
        for (i in 0 until STOPS.size - 1) {
            if (speed >= STOPS[i].first && speed <= STOPS[i + 1].first) {
                lo = STOPS[i]
                hi = STOPS[i + 1]
                break
            }
        }
        val span = hi.first - lo.first
        val f = if (span <= 0f) 0f else ((speed - lo.first) / span).coerceIn(0f, 1f)
        return blend(lo.second, hi.second, f)
    }

    private fun blend(a: Int, b: Int, f: Float): Int {
        val ar = (a shr 16) and 0xFF
        val ag = (a shr 8) and 0xFF
        val ab = a and 0xFF
        val br = (b shr 16) and 0xFF
        val bg = (b shr 8) and 0xFF
        val bb = b and 0xFF
        val r = (ar + (br - ar) * f).roundToInt().coerceIn(0, 255)
        val g = (ag + (bg - ag) * f).roundToInt().coerceIn(0, 255)
        val bl = (ab + (bb - ab) * f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
    }

    fun distanceMeters(a: TrackPoint, b: TrackPoint): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLat = lat2 - lat1
        val dLng = Math.toRadians(b.lng - a.lng)
        val h = sin(dLat / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLng / 2).pow(2)
        return 2 * EARTH_RADIUS_M * asin(min(1.0, sqrt(h)))
    }
}
