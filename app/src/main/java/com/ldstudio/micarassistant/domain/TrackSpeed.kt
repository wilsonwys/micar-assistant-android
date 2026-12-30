package com.ldstudio.micarassistant.domain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 轨迹速度计算与分段归一化着色：
 * - 由 track 相邻点的位置与 times 时间戳计算每段速度（km/h），做异常过滤与滑动平均；
 * - 小米接口与高德 SDK / Web 服务均无法提供历史轨迹点的道路等级与真实速度，因此统一按本次行程
 *   最高速度归一化着色；最高速度取 95 分位并封顶 120 km/h（超过 120 时按 120 计算）；
 * - 归一化比例 0（拥堵）→ 1（通畅）映射六档色带：深红 → 红 → 橙 → 黄 → 浅绿 → 亮绿，
 *   停靠点间线性插值渐变；
 * - 轨迹缺少时间戳或有效段过少时返回 null，调用方回退到单色轨迹。
 */
object TrackSpeed {
    /** 无速度数据时的默认轨迹颜色（原橙色） */
    const val DEFAULT_LINE_COLOR: Int = 0xFFFF6700.toInt()

    /** 归一化基准最高速度封顶值（km/h） */
    const val NORMALIZED_MAX_KMH: Float = 120f

    private const val MAX_SEGMENT_GAP_SEC = 60.0
    private const val MAX_SPEED_KMH = 220.0
    private const val EARTH_RADIUS_M = 6371000.0

    private val DARK_RED = 0xFFB71C1C.toInt()
    private val RED = 0xFFE53935.toInt()
    private val ORANGE = 0xFFFB8C00.toInt()
    private val YELLOW = 0xFFFDD835.toInt()
    private val LIGHT_GREEN = 0xFF8BC34A.toInt()
    private val BRIGHT_GREEN = 0xFF7ED957.toInt()

    /** 归一化色带停靠点：速度/基准最高速度（0=拥堵 → 1=通畅）→ 颜色 */
    private val NORMALIZED_STOPS: Array<Pair<Float, Int>> = arrayOf(
        0.00f to DARK_RED,
        0.22f to RED,
        0.45f to ORANGE,
        0.68f to YELLOW,
        0.86f to LIGHT_GREEN,
        1.00f to BRIGHT_GREEN
    )

    /** 图例色带（通畅 → 拥堵）：亮绿、浅绿、黄、橙、红、深红 */
    val legendColors: List<Int> get() = listOf(BRIGHT_GREEN, LIGHT_GREEN, YELLOW, ORANGE, RED, DARK_RED)

    data class SpeedTrack(
        val points: List<TrackPoint>,
        /** 每段速度（km/h），size = points.size - 1 */
        val segmentSpeedsKmh: FloatArray,
        /** 归一化基准最高速度：95 分位与 120 km/h 取较小值 */
        val maxKmh: Float,
        /** 未经封顶的 95 分位最高速度（km/h） */
        val peakKmh: Float = maxKmh
    ) {
        /** 归一化基准是否因超过 120 km/h 而被封顶 */
        val cappedAtMax: Boolean get() = peakKmh > NORMALIZED_MAX_KMH

        /** 每个点的颜色：取相邻两段颜色的均值，首尾点取相邻段，实现跨速度平滑渐变 */
        fun pointColors(): List<Int> {
            val n = points.size
            val out = ArrayList<Int>(n)
            for (i in 0 until n) {
                out.add(
                    when {
                        n <= 1 -> DEFAULT_LINE_COLOR
                        i == 0 -> segmentColor(0)
                        i == n - 1 -> segmentColor(n - 2)
                        else -> blend(segmentColor(i - 1), segmentColor(i), 0.5f)
                    }
                )
            }
            return out
        }

        fun segmentColor(index: Int): Int {
            val speed = segmentSpeedsKmh.getOrNull(index) ?: return DEFAULT_LINE_COLOR
            return colorFor(speed, maxKmh)
        }
    }

    /**
     * 计算逐段速度（km/h，已平滑）。由相邻点距离与时间戳计算，
     * 时间差 <= 0 或 > 60s 视为无效段，用邻近有效速度填充；有效段不足一半时返回 null。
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

    /** 构建着色轨迹：点数超过 maxSegments + 1 时均匀抽稀，最高速度取 95 分位并封顶 120 km/h */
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
        val peakKmh = sorted[idx].coerceAtLeast(1f)
        val maxKmh = minOf(peakKmh, NORMALIZED_MAX_KMH)
        return SpeedTrack(pts, speeds, maxKmh, peakKmh)
    }

    fun maxSpeedKmh(points: List<TrackPoint>): Float? = build(points)?.maxKmh

    /**
     * 速度 → 颜色（ARGB）：相对本次行程基准最高速度（封顶 120 km/h）归一化，
     * 0 为拥堵深红、1 为通畅亮绿，中间按六档色带线性插值。
     */
    fun colorFor(speedKmh: Float, maxKmh: Float = NORMALIZED_MAX_KMH): Int {
        val ceiling = maxKmh.coerceIn(1f, NORMALIZED_MAX_KMH)
        val ratio = (speedKmh.coerceIn(0f, MAX_SPEED_KMH.toFloat()) / ceiling).coerceIn(0f, 1f)
        return colorFromStops(ratio)
    }

    private fun colorFromStops(ratio: Float): Int {
        var lo = NORMALIZED_STOPS.first()
        var hi = NORMALIZED_STOPS.last()
        for (i in 0 until NORMALIZED_STOPS.size - 1) {
            if (ratio >= NORMALIZED_STOPS[i].first && ratio <= NORMALIZED_STOPS[i + 1].first) {
                lo = NORMALIZED_STOPS[i]
                hi = NORMALIZED_STOPS[i + 1]
                break
            }
        }
        val span = hi.first - lo.first
        val f = if (span <= 0f) 0f else ((ratio - lo.first) / span).coerceIn(0f, 1f)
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
