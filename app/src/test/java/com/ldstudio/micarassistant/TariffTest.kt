package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.domain.ChargeCostCalculator
import com.ldstudio.micarassistant.domain.ChargeFeeCodec
import com.ldstudio.micarassistant.domain.ChargeRecord
import com.ldstudio.micarassistant.domain.TariffCodec
import com.ldstudio.micarassistant.domain.TariffConfig
import com.ldstudio.micarassistant.domain.TariffSlot
import com.ldstudio.micarassistant.domain.formatMinuteOfDay
import com.ldstudio.micarassistant.domain.parseMinuteOfDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class TariffTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    private fun ms(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    private fun record(
        start: Long? = ms(2026, 1, 1, 0, 0),
        durationSec: Double = 3600.0,
        energy: Double = 10.0,
        type: String = "AC",
        id: String = "c1"
    ) = ChargeRecord(
        chargeId = id,
        startTime = start,
        energy = energy,
        type = type,
        durationSec = durationSec,
        batteryEnergy = energy,
        date = "2026-01-01"
    )

    @Test
    fun tariffCodecRoundTripAndFallback() {
        val config = TariffConfig(
            slow = listOf(TariffSlot(0, 360, 0.3), TariffSlot(360, 1440, 0.6)),
            dc = listOf(TariffSlot(0, 1440, 1.2))
        )
        assertEquals(config, TariffCodec.decode(TariffCodec.encode(config)))
        assertEquals(TariffConfig(), TariffCodec.decode(""))
        assertEquals(TariffConfig(), TariffCodec.decode("not-json"))
        assertEquals(TariffConfig(), TariffCodec.decode("{\"slow\":[{\"s\":600,\"e\":300,\"p\":0.5}]}"))
        assertEquals("慢充 2 段 · 快充 1 段", config.summary())
        assertEquals("未配置", TariffConfig().summary())
    }

    @Test
    fun feeCodecRoundTripAndFallback() {
        val fees = mapOf("c1" to 35.6, "1700000000000_12.5" to 0.0)
        assertEquals(fees, ChargeFeeCodec.decode(ChargeFeeCodec.encode(fees)))
        assertTrue(ChargeFeeCodec.decode("").isEmpty())
        assertTrue(ChargeFeeCodec.decode("oops").isEmpty())
        assertEquals("", ChargeFeeCodec.encode(emptyMap()))
    }

    @Test
    fun minuteFormattingAndParsing() {
        assertEquals("00:00", formatMinuteOfDay(0))
        assertEquals("01:30", formatMinuteOfDay(90))
        assertEquals("24:00", formatMinuteOfDay(1440))
        assertEquals(90, parseMinuteOfDay("01:30") ?: -1)
        assertEquals(1440, parseMinuteOfDay("24:00") ?: -1)
        assertNull(parseMinuteOfDay("24:01"))
        assertNull(parseMinuteOfDay("12:60"))
        assertNull(parseMinuteOfDay("abc"))
    }

    @Test
    fun priceAtCoversStartInclusiveEndExclusive() {
        val config = TariffConfig(slow = listOf(TariffSlot(0, 360, 0.3), TariffSlot(360, 1440, 0.6)))
        assertEquals(0.3, config.priceAt(false, 0)!!, 1e-9)
        assertEquals(0.3, config.priceAt(false, 359)!!, 1e-9)
        assertEquals(0.6, config.priceAt(false, 360)!!, 1e-9)
        assertEquals(0.6, config.priceAt(false, 1439)!!, 1e-9)
        assertNull(config.priceAt(true, 100))
        assertNull(TariffConfig(slow = listOf(TariffSlot(600, 1200, 0.5))).priceAt(false, 300))
    }

    @Test
    fun estimateUsesChargingTypeAndWeightedAverage() {
        val config = TariffConfig(
            slow = listOf(TariffSlot(0, 360, 0.3), TariffSlot(360, 1440, 0.6)),
            dc = listOf(TariffSlot(0, 1440, 1.2))
        )
        // 慢充 00:00-06:00，全在谷段 0.3
        val slowValley = record(start = ms(2026, 1, 1, 0, 0), durationSec = 6 * 3600.0, energy = 10.0)
        assertEquals(3.0, ChargeCostCalculator.estimate(slowValley, config)!!, 1e-6)
        // 慢充 05:00-07:00：1 小时谷 0.3 + 1 小时平 0.6 → 均价 0.45
        val slowCross = record(start = ms(2026, 1, 1, 5, 0), durationSec = 2 * 3600.0, energy = 10.0)
        assertEquals(4.5, ChargeCostCalculator.estimate(slowCross, config)!!, 1e-6)
        // 快充使用快充电价 1.2
        val dc = record(start = ms(2026, 1, 1, 5, 0), durationSec = 2 * 3600.0, energy = 10.0, type = "DC")
        assertEquals(12.0, ChargeCostCalculator.estimate(dc, config)!!, 1e-6)
        // 时长为 0 时按开始时间所在时段
        val noDuration = record(start = ms(2026, 1, 1, 7, 0), durationSec = 0.0, energy = 5.0)
        assertEquals(3.0, ChargeCostCalculator.estimate(noDuration, config)!!, 1e-6)
    }

    @Test
    fun estimateReturnsNullWhenUnconfiguredOrInvalid() {
        val config = TariffConfig(slow = listOf(TariffSlot(0, 360, 0.3)))
        val inUncovered = record(start = ms(2026, 1, 1, 10, 0), durationSec = 3600.0, energy = 10.0)
        assertNull(ChargeCostCalculator.estimate(inUncovered, config))
        assertNull(ChargeCostCalculator.estimate(record(start = null), config))
        assertNull(ChargeCostCalculator.estimate(record(energy = 0.0), config))
        assertNull(ChargeCostCalculator.estimate(record(), TariffConfig()))
        assertNull(ChargeCostCalculator.estimate(record(type = "DC"), config))
    }

    @Test
    fun actualFeeTakesPriorityOverEstimate() {
        val config = TariffConfig(slow = listOf(TariffSlot(0, 1440, 0.5)))
        val rec = record(energy = 10.0)
        val estimated = ChargeCostCalculator.resolve(rec, config, emptyMap())
        assertFalse(estimated.isActual)
        assertEquals(5.0, estimated.amount!!, 1e-6)
        assertEquals(0.5, estimated.avgPrice!!, 1e-6)

        val actual = ChargeCostCalculator.resolve(rec, config, mapOf("c1" to 88.8))
        assertTrue(actual.isActual)
        assertEquals(88.8, actual.amount!!, 1e-6)
        assertEquals(8.88, actual.avgPrice!!, 1e-6)

        val none = ChargeCostCalculator.resolve(rec, TariffConfig(), emptyMap())
        assertNull(none.amount)
        assertFalse(none.isActual)
    }

    @Test
    fun keyFallsBackToStartAndEnergy() {
        val noId = ChargeRecord(chargeId = "", startTime = 1700000000000L, energy = 12.5)
        assertEquals("1700000000000_12.5", ChargeCostCalculator.keyOf(noId))
        assertEquals("cid", ChargeCostCalculator.keyOf(noId.copy(chargeId = "cid")))
    }
}
