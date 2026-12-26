package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.domain.PrivacyMask
import org.junit.Assert.assertEquals
import org.junit.Test

class PrivacyMaskTest {
    @Test
    fun plateKeepsProvinceAndCityLetter() {
        assertEquals("皖A******", PrivacyMask.plate("皖A12345"))
        assertEquals("沪A******", PrivacyMask.plate("沪AD12345"))
        assertEquals("皖A******", PrivacyMask.plate(" 皖A·D12345 "))
        assertEquals("京A******", PrivacyMask.plate("京A1234"))
        assertEquals("******", PrivacyMask.plate("皖"))
        assertEquals("", PrivacyMask.plate(""))
        assertEquals("—", PrivacyMask.plate("—"))
    }

    @Test
    fun addressKeepsProvinceCityDistrict() {
        assertEquals(
            "安徽省合肥市蜀山区****",
            PrivacyMask.address("安徽省合肥市蜀山区长江西路1234号")
        )
        assertEquals(
            "合肥市蜀山区****",
            PrivacyMask.address("合肥市蜀山区黄山路")
        )
        assertEquals(
            "内蒙古自治区呼和浩特市赛罕区****",
            PrivacyMask.address("内蒙古自治区呼和浩特市赛罕区大学东街")
        )
        assertEquals(
            "广西壮族自治区南宁市青秀区****",
            PrivacyMask.address("广西壮族自治区南宁市青秀区民族大道")
        )
        assertEquals(
            "四川省阿坝藏族羌族自治州汶川县****",
            PrivacyMask.address("四川省阿坝藏族羌族自治州汶川县威州镇")
        )
    }

    @Test
    fun addressHandlesMunicipalitiesAndSpecialRegions() {
        assertEquals("北京市朝阳区****", PrivacyMask.address("北京市朝阳区建国路88号"))
        assertEquals("上海市浦东新区****", PrivacyMask.address("上海市浦东新区世纪大道100号"))
        assertEquals("重庆市渝北区****", PrivacyMask.address("重庆市渝北区金开大道"))
        assertEquals("香港特别行政区中西区****", PrivacyMask.address("香港特别行政区中西区皇后大道"))
    }

    @Test
    fun addressDoesNotLeakPoiCommunityOrParkingNames() {
        assertEquals("****", PrivacyMask.address("万科城市之光地下停车场"))
        assertEquals("****", PrivacyMask.address("万科城市之光小区"))
        assertEquals("****", PrivacyMask.address("永辉超市(合肥店)"))
        assertEquals("****", PrivacyMask.address("公司"))
        assertEquals("****", PrivacyMask.address("合肥南站"))
        assertEquals("****", PrivacyMask.address("家"))
        assertEquals("合肥市****", PrivacyMask.address("合肥市万科城市之光小区"))
        assertEquals("合肥市****", PrivacyMask.address("合肥市第一人民医院"))
        assertEquals("安徽省合肥市****", PrivacyMask.address("安徽省合肥市万科城市之光小区"))
        assertEquals("****", PrivacyMask.address("亳州中药材市场"))
        assertEquals("", PrivacyMask.address(""))
        assertEquals("—", PrivacyMask.address("—"))
    }

    @Test
    fun addressKeepsDevelopmentZoneAndCityOnly() {
        assertEquals(
            "安徽省合肥市经济技术开发区****",
            PrivacyMask.address("安徽省合肥市经济技术开发区繁华大道")
        )
        assertEquals("合肥市****", PrivacyMask.address("合肥市天鹅湖路"))
        assertEquals("安徽省****", PrivacyMask.address("安徽省"))
    }

    @Test
    fun spotHidesWholeValue() {
        assertEquals("****", PrivacyMask.spot("B2-123"))
        assertEquals("****", PrivacyMask.spot("地库A区12号"))
        assertEquals("", PrivacyMask.spot(""))
        assertEquals("—", PrivacyMask.spot("—"))
    }

    @Test
    fun markerLabelMasksOnlyStartAndEndPrefixes() {
        assertEquals(
            "起点：安徽省合肥市蜀山区****",
            PrivacyMask.markerLabel("起点：安徽省合肥市蜀山区长江西路")
        )
        assertEquals("终点：****", PrivacyMask.markerLabel("终点：公司"))
        assertEquals("起点：****", PrivacyMask.markerLabel("起点：合肥南站"))
        assertEquals("起点", PrivacyMask.markerLabel("起点"))
        assertEquals("回放位置", PrivacyMask.markerLabel("回放位置"))
    }
}
