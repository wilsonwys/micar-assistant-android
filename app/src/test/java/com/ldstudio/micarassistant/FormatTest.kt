package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.ui.fmtShortDateTime
import com.ldstudio.micarassistant.ui.fmtShortDateTimeWithSeconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FormatTest {
    private val year = LocalDate.now(TimeUtil.zone).year

    @Test
    fun currentYearTimeOmitsYearAndSeconds() {
        val ms = TimeUtil.parseTime("$year-03-05 09:08:42")!!
        assertEquals("03-05 09:08", fmtShortDateTime(ms))
        assertEquals("03-05 09:08", fmtShortDateTime("$year-03-05 09:08:42"))
    }

    @Test
    fun previousYearTimeKeepsYear() {
        val ms = TimeUtil.parseTime("${year - 1}-03-05 09:08:42")!!
        assertEquals("${year - 1}-03-05 09:08", fmtShortDateTime(ms))
        assertTrue("跨年应保留年份避免误读", fmtShortDateTime(ms).startsWith("${year - 1}-"))
    }

    @Test
    fun secondsPrecisionKeepsSecondsForRealtimeRefresh() {
        val ms = TimeUtil.parseTime("$year-03-05 09:08:42")!!
        assertEquals("03-05 09:08:42", fmtShortDateTimeWithSeconds(ms))
        val prev = TimeUtil.parseTime("${year - 1}-03-05 09:08:42")!!
        assertEquals("${year - 1}-03-05 09:08:42", fmtShortDateTimeWithSeconds(prev))
        assertEquals("—", fmtShortDateTimeWithSeconds(null))
    }

    @Test
    fun invalidTimeFallsBackToDash() {
        assertEquals("—", fmtShortDateTime(null as Long?))
        assertEquals("—", fmtShortDateTime(null as String?))
        assertEquals("—", fmtShortDateTime("not-a-time"))
    }
}
