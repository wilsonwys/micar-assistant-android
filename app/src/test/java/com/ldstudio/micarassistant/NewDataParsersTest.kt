package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.domain.DataParsers
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NewDataParsersTest {
    @Test
    fun parsesMonthStatsNoaEnergyAndDurationFields() {
        val raw = buildJsonObject {
            put("month", "202601")
            put("commonStats", buildJsonObject {
                put("monthMileage", "1346.9")
                put("availDays", 27)
            })
            put("energyStats", buildJsonObject {
                put("totalEnergyConsumption", "246.0")
                put("avgEnergyConsumption", "17.7")
                put("bestEnergyConsumption", "12.7")
                put("drivingEnergyPercent", "89")
                put("tempCtrlEnergyPercent", "4")
                put("deviceEnergyPercent", "3")
                put("otherEnergyPercent", "4")
            })
            put("dayStats", buildJsonObject {
                put("maxTripMileage", "48.2")
                put("maxTripDuration", 3600)
            })
            put("noaStats", buildJsonObject {
                put("adMileage", "1136")
                put("hnoaMileage", "1035")
                put("cnoaMileage", "100")
                put("basicPilotMileage", "1")
                put("apaCnt", 32)
                put("avpCnt", 46)
            })
        }
        val m = DataParsers.parseMonthStats(raw)
        assertEquals("202601", m.month)
        assertEquals(1346.9, m.monthMileage!!, 0.01)
        assertEquals(3600.0, m.maxTripDurationSec!!, 0.01)
        assertEquals(1136.0, m.adMileageMeters!!, 0.01)
        assertEquals(1035.0, m.hnoaMileageMeters!!, 0.01)
        assertEquals(100.0, m.cnoaMileageMeters!!, 0.01)
        assertEquals(1.0, m.basicPilotMileageMeters!!, 0.01)
        assertEquals(32, m.apaCnt)
        assertEquals(46, m.avpCnt)
        assertEquals(89.0, m.drivingEnergyPercent!!, 0.01)
        assertEquals(4.0, m.tempCtrlEnergyPercent!!, 0.01)
        assertEquals(3.0, m.deviceEnergyPercent!!, 0.01)
        assertEquals(4.0, m.otherEnergyPercent!!, 0.01)
    }

    @Test
    fun missingNoaStatsGivesNullFields() {
        val raw = buildJsonObject { put("month", "202601") }
        val m = DataParsers.parseMonthStats(raw)
        assertNull(m.apaCnt)
        assertNull(m.drivingEnergyPercent)
        assertNull(m.maxTripDurationSec)
    }
}
