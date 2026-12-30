package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.domain.IidProbe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IidProbeTest {
    @Test
    fun parsesSingleAndRanges() {
        assertEquals(listOf("13.1.8", "13.1.9", "13.1.10"), IidProbe.parse("13.1.8-13.1.10"))
        assertEquals(listOf("13.1.1", "13.1.2", "13.1.3"), IidProbe.parse("13.1.1-3"))
        assertEquals(listOf("4.4.1", "4.4.2"), IidProbe.parse("4.4.1-4.4.2"))
        assertEquals(listOf("13.1.9"), IidProbe.parse("13.1.9"))
    }

    @Test
    fun splitsMultipleTokensAndDeduplicates() {
        assertEquals(
            listOf("4.4.1", "13.1.8", "13.1.9", "13.1.10"),
            IidProbe.parse("4.4.1, 13.1.8，13.1.9 13.1.10; 4.4.1")
        )
    }

    @Test
    fun ignoresInvalidAndReversedRanges() {
        assertTrue(IidProbe.parse("abc, , 13.1, 13.1.10-13.1.8, 4.x.1").isEmpty())
        assertEquals(listOf("13.1.8"), IidProbe.parse("bad,13.1.8,13.1.10-13.1.8"))
    }

    @Test
    fun limitsToMaxIids() {
        val list = IidProbe.parse("1.1.1-1.1.999")
        assertEquals(IidProbe.MAX_IIDS, list.size)
        assertEquals("1.1.1", list.first())
        assertEquals("1.1.80", list.last())
    }

    @Test
    fun presetsAreValidExpressions() {
        IidProbe.PRESETS.forEach { (name, expr) ->
            assertTrue("预设 $name 应能解析出 iid", IidProbe.parse(expr).isNotEmpty())
        }
    }
}
