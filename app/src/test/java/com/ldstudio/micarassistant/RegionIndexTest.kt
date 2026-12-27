package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.domain.RegionFootprint
import com.ldstudio.micarassistant.domain.RegionIndexCodec
import com.ldstudio.micarassistant.domain.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File

class RegionIndexTest {

    @Test
    fun realAssetContainsAllLevelsAndLocatesCitiesAndDistricts() {
        val file = listOf(
            File("src/main/assets/regions.bin"),
            File("app/src/main/assets/regions.bin")
        ).firstOrNull { it.exists() }
        assertNotNull("regions.bin 应存在于 assets 目录", file)
        val index = file!!.inputStream().use { RegionIndexCodec.read(it) }

        assertEquals(34, index.provinces.size)
        assertEquals(370, index.citiesByProvince.values.sumOf { it.size })
        assertEquals(2875, index.districtsByCity.values.sumOf { it.size })

        val beijing = index.locate(116.40, 39.90)
        assertEquals("北京市", beijing?.province?.name)
        assertEquals("北京市", beijing?.city?.name)
        assertEquals("东城区", beijing?.district?.name)

        val shanghai = index.locate(121.47, 31.23)
        assertEquals("上海市", shanghai?.province?.name)
        assertEquals("上海市", shanghai?.city?.name)
        assertEquals("黄浦区", shanghai?.district?.name)

        val kunshan = index.locate(120.98, 31.38)
        assertEquals("江苏省", kunshan?.province?.name)
        assertEquals("苏州市", kunshan?.city?.name)
        assertEquals("昆山市", kunshan?.district?.name)

        // 县级市由市轮廓合成区县节点
        val dongguan = index.locate(113.75, 23.02)
        assertEquals("广东省", dongguan?.province?.name)
        assertEquals("东莞市", dongguan?.city?.name)
        assertEquals("东莞市", dongguan?.district?.name)

        // 台湾省无下级文件，由省轮廓合成市与区县节点
        val taipei = index.locate(121.5, 25.03)
        assertEquals("台湾省", taipei?.province?.name)
        assertEquals("台湾省", taipei?.city?.name)
        assertEquals("台湾省", taipei?.district?.name)

        // 省界外返回 null
        assertNull(index.locate(125.0, 30.0))
        assertNull(index.locate(Double.NaN, 30.0))
    }

    @Test
    fun footprintDeduplicatesPointsAndBuildsSummary() {
        val file = listOf(
            File("src/main/assets/regions.bin"),
            File("app/src/main/assets/regions.bin")
        ).firstOrNull { it.exists() }!!
        val index = file.inputStream().use { RegionIndexCodec.read(it) }

        val points = listOf(
            TrackPoint(116.40, 39.90),
            TrackPoint(116.40, 39.90),
            TrackPoint(116.41, 39.91),
            TrackPoint(121.47, 31.23),
            TrackPoint(121.48, 31.24)
        )
        val fp = index.footprintPoints(points)
        assertEquals(1, fp.countryCount)
        assertEquals(2, fp.provinceCount)
        assertEquals(2, fp.cityCount)
        assertEquals(2, fp.districtCount)
        assertEquals("1国家/2省/2城/2区(县)", fp.summary())
        assertEquals(6, fp.allRegions.size)
        assertTrue(fp.provinces.any { it.name == "北京市" })
        assertTrue(fp.provinces.any { it.name == "上海市" })
    }

    @Test
    fun emptyFootprintHasZeroSummary() {
        assertEquals("0国家/0省/0城/0区(县)", RegionFootprint.EMPTY.summary())
        assertTrue(RegionFootprint.EMPTY.fitPoints().isEmpty())
    }

    @Test
    fun codecParsesSyntheticRegionsAndFallsBackToNearestChild() {
        val province = TestRegion(
            adcode = 100000,
            parent = 0,
            level = 1,
            name = "测试省",
            minLng = 100f, minLat = 30f, maxLng = 101f, maxLat = 31f,
            centerLng = 100.5f, centerLat = 30.5f,
            rings = listOf(square(100.0, 30.0, 101.0, 31.0))
        )
        val cityA = TestRegion(
            adcode = 110000,
            parent = 100000,
            level = 2,
            name = "测试市",
            minLng = 100f, minLat = 30f, maxLng = 100.5f, maxLat = 30.5f,
            centerLng = 100.25f, centerLat = 30.25f,
            rings = listOf(square(100.0, 30.0, 100.5, 30.5))
        )
        val cityB = TestRegion(
            adcode = 110100,
            parent = 100000,
            level = 2,
            name = "另一市",
            minLng = 100.5f, minLat = 30.5f, maxLng = 101f, maxLat = 31f,
            centerLng = 100.75f, centerLat = 30.75f,
            rings = listOf(square(100.5, 30.5, 101.0, 31.0))
        )
        val district = TestRegion(
            adcode = 110001,
            parent = 110000,
            level = 3,
            name = "测试区",
            minLng = 100f, minLat = 30f, maxLng = 100.25f, maxLat = 30.25f,
            centerLng = 100.125f, centerLat = 30.125f,
            rings = listOf(square(100.0, 30.0, 100.25, 30.25))
        )
        val bytes = buildBinary(listOf(province, cityA, cityB, district))
        val index = RegionIndexCodec.read(ByteArrayInputStream(bytes))

        val exact = index.locate(100.1, 30.1)
        assertEquals("测试省", exact?.province?.name)
        assertEquals("测试市", exact?.city?.name)
        assertEquals("测试区", exact?.district?.name)

        // 落在测试市内但不在测试区边界内：按最近中心兜底到测试区
        val fallbackDistrict = index.locate(100.4, 30.4)
        assertEquals("测试市", fallbackDistrict?.city?.name)
        assertEquals("测试区", fallbackDistrict?.district?.name)

        // 另一市下没有区县节点
        val cityOnly = index.locate(100.9, 30.9)
        assertEquals("另一市", cityOnly?.city?.name)
        assertNull(cityOnly?.district)

        assertNull(index.locate(99.0, 29.0))

        val fp = index.footprintPoints(
            listOf(
                TrackPoint(100.1, 30.1),
                TrackPoint(100.1, 30.1),
                TrackPoint(100.9, 30.9),
                TrackPoint(99.0, 29.0)
            )
        )
        assertEquals("1国家/1省/2城/1区(县)", fp.summary())
        assertEquals(4, fp.allRegions.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun codecRejectsWrongMagic() {
        val bytes = "BADMAG".toByteArray(Charsets.US_ASCII) + ByteArray(16)
        RegionIndexCodec.read(ByteArrayInputStream(bytes))
    }

    private data class TestRegion(
        val adcode: Int,
        val parent: Int,
        val level: Int,
        val name: String,
        val minLng: Float,
        val minLat: Float,
        val maxLng: Float,
        val maxLat: Float,
        val centerLng: Float,
        val centerLat: Float,
        val rings: List<IntArray>
    )

    private fun square(minLng: Double, minLat: Double, maxLng: Double, maxLat: Double): IntArray {
        fun e5(v: Double) = Math.round(v * 100000.0).toInt()
        return intArrayOf(
            e5(minLng), e5(minLat),
            e5(maxLng), e5(minLat),
            e5(maxLng), e5(maxLat),
            e5(minLng), e5(maxLat)
        )
    }

    private fun buildBinary(regions: List<TestRegion>): ByteArray {
        val bos = ByteArrayOutputStream()
        val out = DataOutputStream(bos)
        out.write("MCREG1".toByteArray(Charsets.US_ASCII))
        out.writeInt(regions.size)
        for (r in regions) {
            out.writeInt(r.adcode)
            out.writeInt(r.parent)
            out.writeByte(r.level)
            val name = r.name.toByteArray(Charsets.UTF_8)
            out.writeShort(name.size)
            out.write(name)
            out.writeFloat(r.minLng)
            out.writeFloat(r.minLat)
            out.writeFloat(r.maxLng)
            out.writeFloat(r.maxLat)
            out.writeFloat(r.centerLng)
            out.writeFloat(r.centerLat)
            out.writeInt(r.rings.size)
            for (ring in r.rings) {
                out.writeInt(ring.size / 2)
                for (v in ring) out.writeInt(v)
            }
        }
        out.flush()
        return bos.toByteArray()
    }
}
