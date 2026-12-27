package com.ldstudio.micarassistant.domain

import java.io.DataInputStream
import java.io.InputStream
import kotlin.math.roundToLong

/**
 * 离线行政区划边界（省 / 市 / 区县）。
 * 顶点以 E5 整数（经纬度 × 100000）存储，减少内存占用；数据来源于公开行政区划边界并做了抽稀。
 */
class RegionShape(
    val adcode: Int,
    val parent: Int,
    /** 1=省/直辖市/自治区/特别行政区，2=市/自治州/地区/盟，3=区/县/县级市 */
    val level: Int,
    val name: String,
    val minLng: Float,
    val minLat: Float,
    val maxLng: Float,
    val maxLat: Float,
    val centerLng: Float,
    val centerLat: Float,
    /** 每个元素为一个多边形环，按 [lngE5, latE5, ...] 交错存放 */
    val polygons: List<IntArray>
) {
    val key: String get() = "$level:$adcode"

    fun contains(lng: Double, lat: Double): Boolean {
        if (lng < minLng || lng > maxLng || lat < minLat || lat > maxLat) return false
        for (poly in polygons) {
            if (ringContains(poly, lng, lat)) return true
        }
        return false
    }

    fun centerPoint(): TrackPoint = TrackPoint(centerLng.toDouble(), centerLat.toDouble())

    /** 用于地图适配视野的边界四角点 */
    fun fitPoints(): List<TrackPoint> = listOf(
        TrackPoint(minLng.toDouble(), minLat.toDouble()),
        TrackPoint(maxLng.toDouble(), minLat.toDouble()),
        TrackPoint(maxLng.toDouble(), maxLat.toDouble()),
        TrackPoint(minLng.toDouble(), maxLat.toDouble())
    )

    fun centerDistanceSq(lng: Double, lat: Double): Double {
        val dx = lng - centerLng
        val dy = lat - centerLat
        return dx * dx + dy * dy
    }

    private fun ringContains(pts: IntArray, lng: Double, lat: Double): Boolean {
        var inside = false
        var j = pts.size - 2
        var i = 0
        while (i < pts.size) {
            val xi = pts[i] * 1e-5
            val yi = pts[i + 1] * 1e-5
            val xj = pts[j] * 1e-5
            val yj = pts[j + 1] * 1e-5
            if (((yi > lat) != (yj > lat)) &&
                (lng < (xj - xi) * (lat - yi) / (yj - yi) + xi)
            ) {
                inside = !inside
            }
            j = i
            i += 2
        }
        return inside
    }
}

data class RegionHit(
    val province: RegionShape,
    val city: RegionShape? = null,
    val district: RegionShape? = null
)

data class RegionFootprint(
    val provinces: List<RegionShape> = emptyList(),
    val cities: List<RegionShape> = emptyList(),
    val districts: List<RegionShape> = emptyList()
) {
    val allRegions: List<RegionShape> = provinces + cities + districts
    val countryCount: Int get() = if (provinces.isNotEmpty()) 1 else 0
    val provinceCount: Int get() = provinces.size
    val cityCount: Int get() = cities.size
    val districtCount: Int get() = districts.size

    /** 例：1国家/3省/8城/17区(县) */
    fun summary(): String =
        "${countryCount}国家/${provinceCount}省/${cityCount}城/${districtCount}区(县)"

    /** 地图适配视野用的边界点（各已点亮区域包围盒四角） */
    fun fitPoints(): List<TrackPoint> = allRegions.flatMap { it.fitPoints() }

    companion object {
        val EMPTY = RegionFootprint()
    }
}

class RegionIndex(
    val provinces: List<RegionShape>,
    val citiesByProvince: Map<Int, List<RegionShape>>,
    val districtsByCity: Map<Int, List<RegionShape>>
) {
    /** 将坐标定位到省 / 市 / 区县；落在省界外返回 null。边界抽稀导致的缝隙按最近中心兜底。 */
    fun locate(lng: Double, lat: Double): RegionHit? {
        if (!lng.isFinite() || !lat.isFinite()) return null
        val province = provinces.firstOrNull { it.contains(lng, lat) } ?: return null
        val cities = citiesByProvince[province.adcode].orEmpty()
        val city = cities.firstOrNull { it.contains(lng, lat) }
            ?: cities.minByOrNull { it.centerDistanceSq(lng, lat) }
            ?: return RegionHit(province, null, null)
        val districts = districtsByCity[city.adcode].orEmpty()
        val district = districts.firstOrNull { it.contains(lng, lat) }
            ?: districts.minByOrNull { it.centerDistanceSq(lng, lat) }
        return RegionHit(province, city, district)
    }

    fun footprint(tracks: List<TrackLine>): RegionFootprint {
        val points = ArrayList<TrackPoint>()
        for (line in tracks) points.addAll(line.points)
        return footprintPoints(points)
    }

    fun footprintPoints(points: List<TrackPoint>): RegionFootprint {
        val visited = LinkedHashMap<String, RegionShape>()
        val cache = HashMap<Long, RegionHit?>()
        for (p in points) {
            if (!p.lng.isFinite() || !p.lat.isFinite()) continue
            // 约 0.002°（200m）网格缓存，减少同路段密集轨迹点的重复判定
            val qLat = (p.lat * 500.0).roundToLong()
            val qLng = (p.lng * 500.0).roundToLong()
            val cacheKey = (qLat shl 32) xor (qLng and 0xffffffffL)
            val hit = if (cache.containsKey(cacheKey)) {
                cache[cacheKey]
            } else {
                locate(p.lng, p.lat).also { cache[cacheKey] = it }
            } ?: continue
            visited.putIfAbsent(hit.province.key, hit.province)
            hit.city?.let { visited.putIfAbsent(it.key, it) }
            hit.district?.let { visited.putIfAbsent(it.key, it) }
        }
        if (visited.isEmpty()) return RegionFootprint.EMPTY
        val all = visited.values.toList()
        return RegionFootprint(
            provinces = all.filter { it.level == 1 },
            cities = all.filter { it.level == 2 },
            districts = all.filter { it.level == 3 }
        )
    }
}

object RegionIndexCodec {
    private const val MAGIC = "MCREG1"
    private const val MAX_REGIONS = 20_000
    private const val MAX_POLYGONS = 2_000
    private const val MAX_POINTS = 200_000

    fun read(input: InputStream): RegionIndex {
        val din = DataInputStream(input)
        val magic = ByteArray(MAGIC.length)
        din.readFully(magic)
        require(String(magic, Charsets.US_ASCII) == MAGIC) { "行政区划数据格式不正确" }
        val count = din.readInt()
        require(count in 1..MAX_REGIONS) { "行政区划数量异常: $count" }
        val all = ArrayList<RegionShape>(count)
        repeat(count) {
            val adcode = din.readInt()
            val parent = din.readInt()
            val level = din.readUnsignedByte()
            val nameLen = din.readUnsignedShort()
            require(nameLen in 0..200) { "行政区划名称长度异常: $nameLen" }
            val nameBytes = ByteArray(nameLen)
            din.readFully(nameBytes)
            val name = String(nameBytes, Charsets.UTF_8)
            val minLng = din.readFloat()
            val minLat = din.readFloat()
            val maxLng = din.readFloat()
            val maxLat = din.readFloat()
            val centerLng = din.readFloat()
            val centerLat = din.readFloat()
            val polyCount = din.readInt()
            require(polyCount in 0..MAX_POLYGONS) { "多边形数量异常: $polyCount" }
            val polys = ArrayList<IntArray>(polyCount)
            repeat(polyCount) {
                val pointCount = din.readInt()
                require(pointCount in 3..MAX_POINTS) { "多边形顶点数量异常: $pointCount" }
                val coords = IntArray(pointCount * 2)
                for (i in coords.indices) coords[i] = din.readInt()
                polys.add(coords)
            }
            all.add(
                RegionShape(
                    adcode = adcode,
                    parent = parent,
                    level = level,
                    name = name,
                    minLng = minLng,
                    minLat = minLat,
                    maxLng = maxLng,
                    maxLat = maxLat,
                    centerLng = centerLng,
                    centerLat = centerLat,
                    polygons = polys
                )
            )
        }
        val provinces = all.filter { it.level == 1 }
        val citiesByProvince = all.filter { it.level == 2 }.groupBy { it.parent }
        val districtsByCity = all.filter { it.level == 3 }.groupBy { it.parent }
        return RegionIndex(provinces, citiesByProvince, districtsByCity)
    }
}
