package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.Constants
import com.ldstudio.micarassistant.domain.CoordTransform
import com.ldstudio.micarassistant.domain.StatusCalculator
import com.ldstudio.micarassistant.domain.StatusInfo
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusCalculatorTest {
    private fun iid(code: String, value: Any, ts: Long = 1766581200000L) = buildJsonObject {
        put("iid", code)
        put("value", value.toString())
        put("timestamp", ts)
    }

    @Test
    fun parsesAllGroupsAndTireUnits() {
        val raw = buildJsonObject {
            put("iids", buildJsonArray {
                add(iid("4.4.1", 80))
                add(iid("4.4.3", 420))
                add(iid("13.2.1", 12345.6))
                add(iid("13.3.1", 0))
                add(iid("13.6.1", 3))
                add(iid("7.2.1", 22))
                add(iid("7.2.3", 24))
                add(iid("7.1.1", 1))
                add(iid("2.1.3", 2))
                add(iid("2.8.3", 0))
                add(iid("5.1.1", 0))
                add(iid("5.2.1", 20))
                add(iid("9.1.1", "240 kPa"))
                add(iid("9.2.1", "2.3 bar"))
                add(iid("9.3.1", "35 psi"))
                add(iid("9.4.1", "250"))
                add(iid("9.5.1", 0))
                add(iid("13.11.4", 0))
            })
        }
        val s = StatusCalculator.parse(raw)
        assertTrue(s.hasData)
        assertEquals(80.0, s.batteryLevel!!, 0.01)
        assertEquals("D档", s.gearText)
        assertEquals("已锁车", StatusCalculator.lockText(s.lock))
        assertEquals("已关闭", StatusCalculator.windowText(s.windowFl))
        assertEquals("已打开 20%", StatusCalculator.windowText(s.windowFr))
        assertEquals(240, s.tireFl)
        assertEquals(230, s.tireFr)
        assertEquals(241, s.tireRl)
        assertEquals(250, s.tireRr)
        assertFalse(StatusCalculator.tireWarn(230))
        assertTrue(StatusCalculator.tireWarn(229))
    }

    @Test
    fun parsesScreenshotStatusIidsAndFormatsValues() {
        val raw = buildJsonObject {
            put("iids", buildJsonArray {
                add(iid("2.1.3", 2))
                add(iid("13.6.1", 0))
                add(iid("2.7.1", 2))
                add(iid("2.8.1", 2))
                add(iid("8.1.1", 2))
                add(iid("10.1.1", 2))
                add(iid("4.4.18", 498))
                add(iid("4.4.3", 365))
                add(iid("7.1.1", 0))
                add(iid("7.2.3", 24))
                add(iid("7.2.1", 32))
                add(iid("4.4.1", 65))
                add(iid("7.1.4", 0))
                add(iid("12.1.2", 0))
                add(iid("17.1.5", 1))
                add(iid("17.1.6", "22:00"))
                add(iid("17.1.7", "08:00"))
                add(iid("13.11.4", 0))
                add(iid("13.11.5", 1780521078))
            })
        }
        val s = StatusCalculator.parse(raw)
        assertTrue(s.hasData)
        assertEquals(65.0, s.batteryLevel!!, 0.01)
        assertEquals(498.0, s.cltcRange!!, 0.01)
        assertEquals(365.0, s.dynamicRange!!, 0.01)
        assertEquals(365.0, s.wltcRange!!, 0.01)
        // 动态续航优先，CLTC 仅作兜底
        assertEquals(365.0, s.remainingRange!!, 0.01)
        assertEquals("已锁车", StatusCalculator.lockText(s.lock))
        assertEquals("P档", s.gearText)
        assertEquals("已关闭", StatusCalculator.openCloseText(s.frunk))
        assertEquals("已关闭", StatusCalculator.trunkText(s.trunk))
        assertEquals("已关闭", StatusCalculator.openCloseText(s.chargePort))
        assertEquals("已关闭", StatusCalculator.onOff(s.acOn))
        assertEquals(24.0, s.targetTemp!!, 0.01)
        assertEquals(32.0, s.inTemp!!, 0.01)
        assertEquals("已关闭", StatusCalculator.onOff(s.defrost))
        assertEquals("已关闭", StatusCalculator.onOff(s.rearDefrost))
        assertEquals("行车记录", StatusCalculator.sentryText(s.sentry))
        assertEquals("已开启", StatusCalculator.onOff(s.scheduledCharge))
        assertEquals("22:00", s.scheduledStart)
        assertEquals("08:00", s.scheduledEnd)
        assertEquals("已关闭", StatusCalculator.onOff(s.remoteStart))
        // 10 位秒级时间戳统一转毫秒
        assertEquals(1_780_521_078_000L, s.lastRemoteStart)
    }

    @Test
    fun dynamicRangeFallsBackToCltcWhenMissing() {
        val raw = buildJsonObject {
            put("iids", buildJsonArray {
                add(iid("4.4.18", 484))
            })
        }
        val s = StatusCalculator.parse(raw)
        assertEquals(484.0, s.cltcRange!!, 0.01)
        assertNull(s.dynamicRange)
        assertNull(s.wltcRange)
        assertEquals(484.0, s.remainingRange!!, 0.01)
    }

    @Test
    fun refreshIidsCoverScreenshotStatusCodes() {
        val required = setOf(
            "2.1.3", "13.6.1", "2.7.1", "2.8.1", "8.1.1", "10.1.1",
            "4.4.18", "4.4.3", "7.1.1", "7.2.3", "7.2.1", "4.4.1",
            "7.1.4", "12.1.2", "17.1.5", "17.1.6", "17.1.7", "13.11.4", "13.11.5"
        )
        assertTrue(Constants.REFRESH_IIDS.containsAll(required))
        assertEquals(Constants.REFRESH_IIDS.size, Constants.REFRESH_IIDS.toSet().size)
    }

    @Test
    fun realtimeIidsCoverEntireStatusSet() {
        assertEquals(Constants.REFRESH_IIDS, Constants.REALTIME_IIDS)
        // 空调/座舱、哨兵、远程启动与定时充电等字段也纳入同一次实时请求
        assertTrue(
            Constants.REALTIME_IIDS.containsAll(
                setOf(
                    "7.2.1", "7.2.3", "7.1.1", "7.1.4", "12.1.2", "7.7.13", "7.7.12",
                    "10.1.1", "13.11.4", "13.11.5", "17.1.5", "17.1.6", "17.1.7"
                )
            )
        )
    }

    @Test
    fun statusTextsMatchSchemaValMaps() {
        // 车锁：1=已解锁，2=已锁车
        assertEquals("已解锁", StatusCalculator.lockText(1))
        assertEquals("已锁车", StatusCalculator.lockText(2))
        // 档位：0=P档，1=R档，2=N档，3=D档
        assertEquals("P档", StatusInfo(gear = 0).gearText)
        assertEquals("R档", StatusInfo(gear = 1).gearText)
        assertEquals("N档", StatusInfo(gear = 2).gearText)
        assertEquals("D档", StatusInfo(gear = 3).gearText)
        // 前备箱 / 后备箱 / 充电口：1=已打开，2=已关闭
        assertEquals("已打开", StatusCalculator.openCloseText(1))
        assertEquals("已关闭", StatusCalculator.openCloseText(2))
        assertEquals("已打开", StatusCalculator.trunkText(1))
        assertEquals("已关闭", StatusCalculator.trunkText(2))
        // 哨兵模式：0=已关闭，1=已开启，2=行车记录
        assertEquals("已关闭", StatusCalculator.sentryText(0))
        assertEquals("已开启", StatusCalculator.sentryText(1))
        assertEquals("行车记录", StatusCalculator.sentryText(2))
        // 空调：0=已关闭，1=已开启
        assertEquals("已关闭", StatusCalculator.onOff(0))
        assertEquals("已开启", StatusCalculator.onOff(1))
    }

    @Test
    fun windowTextUsesOpenPercentageAndUnifiedClosed() {
        assertEquals("已关闭", StatusCalculator.windowText(0.0))
        assertEquals("已关闭", StatusCalculator.windowText(-1.0))
        assertEquals("已打开 30%", StatusCalculator.windowText(30.0))
        assertEquals("已打开 25%", StatusCalculator.windowText(25.0))
        assertEquals("已打开 33.5%", StatusCalculator.windowText(33.5))
        assertEquals("已打开 100%", StatusCalculator.windowText(120.0))
        assertEquals("—", StatusCalculator.windowText(null))
    }

    @Test
    fun clockTextAcceptsCommonFormats() {
        assertEquals("22:00", StatusCalculator.clockText(JsonPrimitive("22:00")))
        assertEquals("08:05", StatusCalculator.clockText(JsonPrimitive("8:05")))
        assertEquals("22:00", StatusCalculator.clockText(JsonPrimitive(2200)))
        assertEquals("08:00", StatusCalculator.clockText(JsonPrimitive("800")))
        assertEquals(null, StatusCalculator.clockText(JsonNull))
        assertEquals(null, StatusCalculator.clockText(null))
    }

    @Test
    fun emptyRawGivesNoData() {
        val s = StatusCalculator.parse(null)
        assertFalse(s.hasData)
        assertEquals("—", s.gearText)
    }

    @Test
    fun parsesRealtimeGpsInGcj02AndUsesGpsTimestamp() {
        val gpsTs = 1766579999000L
        val raw = buildJsonObject {
            put("iids", buildJsonArray {
                add(iid("4.4.1", 80, 1766581200000L))
                add(iid("13.1.8", 2, gpsTs))
                add(iid("13.1.9", "117.284628", gpsTs))
                add(iid("13.1.10", "31.707046", gpsTs))
            })
        }
        val s = StatusCalculator.parse(raw)
        assertEquals(2, s.gpsType)
        assertEquals(31.707046, s.vehicleLat!!, 1e-6)
        assertEquals(117.284628, s.vehicleLng!!, 1e-6)
        assertEquals(gpsTs, s.gpsTime)
        assertEquals(1766581200000L, s.timestamp)
    }

    @Test
    fun convertsWgs84RealtimeGpsToGcj02() {
        val raw = buildJsonObject {
            put("iids", buildJsonArray {
                add(iid("13.1.8", 0))
                add(iid("13.1.9", "117.279128"))
                add(iid("13.1.10", "31.709023"))
            })
        }
        val s = StatusCalculator.parse(raw)
        val expected = CoordTransform.wgs84ToGcj02(31.709023, 117.279128)
        assertEquals(expected.first, s.vehicleLat!!, 1e-6)
        assertEquals(expected.second, s.vehicleLng!!, 1e-6)
    }

    @Test
    fun filtersInvalidRealtimeGps() {
        fun parse(lng: String, lat: String, type: Int = 2) = StatusCalculator.parse(buildJsonObject {
            put("iids", buildJsonArray {
                add(iid("13.1.8", type))
                add(iid("13.1.9", lng))
                add(iid("13.1.10", lat))
            })
        })
        assertNull(parse("0", "0").vehicleLat)
        assertNull(parse("null", "31.7").vehicleLat)
        assertNull(parse("117.2", "91.0").vehicleLat)
        assertNull(parse("181.0", "31.7").vehicleLat)
        assertNull(parse("", "31.7").vehicleLat)
    }
}
