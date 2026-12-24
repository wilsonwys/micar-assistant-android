package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.TimeUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class TimeUtilTest {
    @Test
    fun localStringIsParsedAsBeijingTime() {
        val ms = TimeUtil.parseTime("2026-12-24 21:00:00")
        assertEquals(Instant.parse("2026-12-24T13:00:00Z").toEpochMilli(), ms)
        assertEquals("2026-12-24 21:00:00", TimeUtil.formatDateTime(ms))
    }

    @Test
    fun millisAndIsoAreAbsolute() {
        val ms = Instant.parse("2026-12-24T13:00:00Z").toEpochMilli()
        assertEquals(ms, TimeUtil.parseTime(ms.toString()))
        assertEquals(ms, TimeUtil.parseTime("2026-12-24T13:00:00Z"))
        assertEquals("2026-12-24 21:00:00", TimeUtil.formatDateTime(ms))
        assertEquals("21:00", TimeUtil.hourMinute(ms.toString()))
    }

    @Test
    fun dayKeyUsesBeijingDate() {
        assertEquals("2026-12-25", TimeUtil.dayKey(Instant.parse("2026-12-24T17:00:00Z").toEpochMilli()))
        assertEquals("2026-12-24", TimeUtil.dayKey("2026-12-24 23:59:59"))
        assertNull(TimeUtil.parseTime(""))
    }
}
