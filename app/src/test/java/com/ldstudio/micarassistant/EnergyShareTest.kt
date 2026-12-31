package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.domain.EnergyShare
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EnergyShareTest {
    @Test
    fun parsesRankPercentFromOfficialEnergyStat() {
        assertEquals(33, EnergyShare.percent("33"))
        assertEquals(33, EnergyShare.percent("33%"))
        assertEquals(33, EnergyShare.percent(" 33.0 "))
        assertEquals(0, EnergyShare.percent("0"))
        assertEquals(100, EnergyShare.percent("120"))
        assertEquals(0, EnergyShare.percent("-5"))
        assertNull(EnergyShare.percent(""))
        assertNull(EnergyShare.percent(null))
        assertNull(EnergyShare.percent("abc"))
    }

    @Test
    fun buildsSubtitleWithProvinceFallback() {
        assertEquals("超越安徽车友", EnergyShare.subtitle("安徽"))
        assertEquals("超越安徽车友", EnergyShare.subtitle(" 安徽 "))
        assertEquals("超越同城车友", EnergyShare.subtitle(""))
        assertEquals("超越同城车友", EnergyShare.subtitle(null))
    }
}
