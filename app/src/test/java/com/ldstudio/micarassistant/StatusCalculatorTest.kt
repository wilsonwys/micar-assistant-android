package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.domain.StatusCalculator
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertEquals("D", s.gearText)
        assertEquals("已锁定", StatusCalculator.lockText(s.lock))
        assertEquals("关闭", StatusCalculator.windowText(s.windowFl))
        assertEquals("开启 20%", StatusCalculator.windowText(s.windowFr))
        assertEquals(240, s.tireFl)
        assertEquals(230, s.tireFr)
        assertEquals(241, s.tireRl)
        assertEquals(250, s.tireRr)
        assertFalse(StatusCalculator.tireWarn(230))
        assertTrue(StatusCalculator.tireWarn(229))
    }

    @Test
    fun emptyRawGivesNoData() {
        val s = StatusCalculator.parse(null)
        assertFalse(s.hasData)
        assertEquals("—", s.gearText)
    }
}
