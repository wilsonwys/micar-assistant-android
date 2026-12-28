package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.domain.ChargeCost
import com.ldstudio.micarassistant.domain.ChargeCostCalculator
import com.ldstudio.micarassistant.domain.ChargeRecord
import com.ldstudio.micarassistant.domain.TariffConfig
import com.ldstudio.micarassistant.domain.monthLabel
import com.ldstudio.micarassistant.domain.summarizeChargeByMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ChargeMonthlyTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    private fun ms(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    private fun record(
        id: String,
        date: String,
        energy: Double,
        isDc: Boolean = false,
        startMs: Long? = null
    ) = ChargeRecord(
        chargeId = id,
        startTime = startMs,
        energy = energy,
        type = if (isDc) "DC" else "AC",
        date = date
    )

    @Test
    fun groupsByMonthSortedAscendingWithLabels() {
        val list = listOf(
            record("c1", "2026-12-05", 10.0),
            record("c2", "2026-08-12", 20.5),
            record("c3", "2026-12-20", 5.5),
            record("c4", "2026-09-01", 30.0)
        )
        val stats = summarizeChargeByMonth(list) { ChargeCost(amount = 1.0) }
        assertEquals(listOf("2026-08", "2026-09", "2026-12"), stats.map { it.month })
        assertEquals(listOf("26/08", "26/09", "26/12"), stats.map { it.label })
        assertEquals(20.5, stats[0].energy, 1e-9)
        assertEquals(15.5, stats[2].energy, 1e-9)
        assertEquals(2.0, stats[2].fee!!, 1e-9)
        assertEquals(2, stats[2].costedCount)
    }

    @Test
    fun sumsActualAndEstimatedFeesRoundedToCents() {
        val list = listOf(
            record("c1", "2026-12-05", 10.0),
            record("c2", "2026-12-06", 20.0),
            record("c3", "2026-12-07", 30.0)
        )
        val costs = mapOf("c1" to ChargeCost(amount = 12.34, isActual = true), "c2" to ChargeCost(amount = 5.6), "c3" to ChargeCost(amount = 1.06))
        val stats = summarizeChargeByMonth(list) { costs.getValue(it.chargeId) }
        assertEquals(60.0, stats.single().energy, 1e-9)
        // 12.34 + 5.6 + 1.06 = 19.00
        assertEquals(19.0, stats.single().fee!!, 1e-9)
        assertEquals(3, stats.single().costedCount)
    }

    @Test
    fun monthWithoutAnyFeeKeepsNull() {
        val list = listOf(
            record("c1", "2026-11-02", 12.0),
            record("c2", "2026-12-02", 8.0)
        )
        val stats = summarizeChargeByMonth(list) { rec ->
            if (rec.chargeId == "c2") ChargeCost(amount = 5.6) else ChargeCost()
        }
        assertNull(stats[0].fee)
        assertEquals(0, stats[0].costedCount)
        assertEquals(5.6, stats[1].fee!!, 1e-9)
    }

    @Test
    fun ignoresRecordsWithoutValidMonth() {
        val list = listOf(
            record("c1", "", 9.0),
            record("c2", "2026-1", 3.0),
            record("c3", "2026-12-01", 4.0)
        )
        val stats = summarizeChargeByMonth(list) { ChargeCost(amount = 2.0) }
        assertEquals(1, stats.size)
        assertEquals("2026-12", stats.single().month)
        assertEquals(4.0, stats.single().energy, 1e-9)
    }

    @Test
    fun integratesWithTariffEstimateAndActualOverride() {
        val tariff = TariffConfig.default()
        val start = ms(2026, 12, 10, 10, 0)
        val rec = record("c1", "2026-12-10", 10.0, isDc = false, startMs = start)
            .copy(durationSec = 3600.0)
        val actualFees = mapOf(ChargeCostCalculator.keyOf(rec) to 5.0)
        val stats = summarizeChargeByMonth(listOf(rec)) { r ->
            ChargeCostCalculator.resolve(r, tariff, actualFees)
        }
        assertEquals(10.0, stats.single().energy, 1e-9)
        assertEquals(5.0, stats.single().fee!!, 1e-9)
    }

    @Test
    fun monthLabelFormatsShortInputAsIs() {
        assertEquals("26/12", monthLabel("2026-12"))
        assertEquals("bad", monthLabel("bad"))
    }
}
