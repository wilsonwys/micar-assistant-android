package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.domain.ChargeCostCalculator
import com.ldstudio.micarassistant.domain.ChargeFeeCodec
import com.ldstudio.micarassistant.domain.ChargeRecord
import com.ldstudio.micarassistant.domain.TariffCodec
import com.ldstudio.micarassistant.domain.TariffConfig
import com.ldstudio.micarassistant.domain.TariffSlot
import com.ldstudio.micarassistant.domain.formatMinuteOfDay
import com.ldstudio.micarassistant.domain.formatSlotEnd
import com.ldstudio.micarassistant.domain.formatTariffPrice
import com.ldstudio.micarassistant.domain.formatTariffPricePadded
import com.ldstudio.micarassistant.domain.hasTariffOverlap
import com.ldstudio.micarassistant.domain.padTariffPriceText
import com.ldstudio.micarassistant.domain.parseMinuteOfDay
import com.ldstudio.micarassistant.domain.roundToCents
import com.ldstudio.micarassistant.domain.sanitizeTariffPriceInput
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
        // 未配置/损坏时回退默认电价；显式保存的空配置保持为空
        assertEquals(TariffConfig.default(), TariffCodec.decode(""))
        assertEquals(TariffConfig.default(), TariffCodec.decode("not-json"))
        assertEquals(TariffConfig(), TariffCodec.decode("{\"slow\":[],\"dc\":[]}"))
        // 结束早于开始视为跨天，合法配置可正常编解码
        val crossDay = TariffConfig(slow = listOf(TariffSlot(1320, 480, 0.3)))
        assertEquals(crossDay, TariffCodec.decode(TariffCodec.encode(crossDay)))
        assertEquals(crossDay, TariffCodec.decode("{\"slow\":[{\"s\":1320,\"e\":480,\"p\":0.3}]}"))
        // 越界时间或非法电价仍回退空配置
        assertEquals(TariffConfig(), TariffCodec.decode("{\"slow\":[{\"s\":1500,\"e\":300,\"p\":0.5}]}"))
        assertEquals(TariffConfig(), TariffCodec.decode("{\"slow\":[{\"s\":600,\"e\":1500,\"p\":0.5}]}"))
        assertEquals(TariffConfig(), TariffCodec.decode("{\"slow\":[{\"s\":600,\"e\":700,\"p\":-1}]}"))
        assertEquals("慢充 2 段 · 快充 1 段", config.summary())
        assertEquals("未配置", TariffConfig().summary())
    }

    @Test
    fun defaultTariffValues() {
        val config = TariffConfig.default()
        assertEquals(2, config.slow.size)
        assertEquals(1, config.dc.size)
        assertEquals(TariffSlot(480, 1320, 0.6153), config.slow[0])
        assertEquals(TariffSlot(1320, 480, 0.3353), config.slow[1])
        assertEquals(TariffSlot(0, 1440, 1.0), config.dc[0])
        assertEquals("慢充 2 段 · 快充 1 段", config.summary())
        assertEquals(0.6153, config.priceAt(false, 8 * 60)!!, 1e-9)
        assertEquals(0.6153, config.priceAt(false, 21 * 60 + 59)!!, 1e-9)
        assertEquals(0.3353, config.priceAt(false, 22 * 60)!!, 1e-9)
        assertEquals(0.3353, config.priceAt(false, 0)!!, 1e-9)
        assertEquals(0.3353, config.priceAt(false, 7 * 60 + 59)!!, 1e-9)
        assertEquals(1.0, config.priceAt(true, 0)!!, 1e-9)
        assertEquals(1.0, config.priceAt(true, 23 * 60 + 59)!!, 1e-9)
        // 默认电价可直接估算：10 kWh 慢充平段 6.153 → 6.15；谷段 3.353 → 3.35
        val dayCharge = record(start = ms(2026, 1, 1, 10, 0), durationSec = 3600.0, energy = 10.0)
        assertEquals(6.15, ChargeCostCalculator.estimate(dayCharge, config)!!, 1e-9)
        val nightCharge = record(start = ms(2026, 1, 1, 23, 0), durationSec = 2 * 3600.0, energy = 10.0)
        assertEquals(3.35, ChargeCostCalculator.estimate(nightCharge, config)!!, 1e-9)
        val dcCharge = record(start = ms(2026, 1, 1, 10, 0), durationSec = 3600.0, energy = 10.0, type = "DC")
        assertEquals(10.0, ChargeCostCalculator.estimate(dcCharge, config)!!, 1e-9)
    }

    @Test
    fun priceInputSupportsFourDecimalsAndResultRoundsToCents() {
        assertEquals("0.3353", sanitizeTariffPriceInput("0.3353"))
        assertEquals("0.3353", sanitizeTariffPriceInput("0.33539"))
        assertEquals("0.6153", sanitizeTariffPriceInput("00.6153"))
        assertEquals("0.5", sanitizeTariffPriceInput(".5"))
        assertEquals("0.", sanitizeTariffPriceInput("0."))
        assertEquals("1.23", sanitizeTariffPriceInput("1.2.3"))
        assertEquals("100.0000", sanitizeTariffPriceInput("100.0000"))
        assertEquals("123", sanitizeTariffPriceInput("1234"))
        assertEquals("", sanitizeTariffPriceInput("abc"))
        assertEquals("0", sanitizeTariffPriceInput("0"))

        assertEquals("0.6153", formatTariffPrice(0.6153))
        assertEquals("0.3353", formatTariffPrice(0.3353))
        assertEquals("0.3354", formatTariffPrice(0.33539))
        assertEquals("1", formatTariffPrice(1.0))
        assertEquals("0.5", formatTariffPrice(0.5))
        assertEquals("0", formatTariffPrice(0.0))
        assertEquals("", formatTariffPrice(-1.0))

        assertEquals(3.35, roundToCents(3.353), 1e-9)
        assertEquals(3.36, roundToCents(3.356), 1e-9)
        // 4 位小数电价参与计算，结果精确到 2 位
        val config = TariffConfig(slow = listOf(TariffSlot(0, 1440, 0.3353)))
        val rec = record(start = ms(2026, 1, 1, 10, 0), durationSec = 3600.0, energy = 10.0)
        assertEquals(3.35, ChargeCostCalculator.estimate(rec, config)!!, 1e-9)
        // 跨时段加权仍按完整精度计算后取 2 位：1 小时 0.6153 + 1 小时 0.3353，均价 0.4753 × 10 = 4.753 → 4.75
        val mixed = TariffConfig(
            slow = listOf(TariffSlot(480, 1320, 0.6153), TariffSlot(1320, 480, 0.3353))
        )
        val cross = record(start = ms(2026, 1, 1, 21, 0), durationSec = 2 * 3600.0, energy = 10.0)
        assertEquals(4.75, ChargeCostCalculator.estimate(cross, mixed)!!, 1e-9)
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
    fun crossMidnightSlotCoversAndFormatsNextDay() {
        // 22:00-次日 08:00
        val night = TariffSlot(1320, 480, 0.3)
        assertTrue(night.valid)
        assertTrue(night.crossesMidnight)
        assertEquals(480 + 1440, night.endAbsoluteMinute)
        assertTrue(night.covers(1320))
        assertTrue(night.covers(1439))
        assertTrue(night.covers(0))
        assertTrue(night.covers(479))
        assertFalse(night.covers(480))
        assertFalse(night.covers(1319))
        assertEquals("次日 08:00", formatSlotEnd(night))
        assertEquals("次日 00:00", formatSlotEnd(TariffSlot(1320, 0, 0.3)))
        assertEquals("24:00", formatSlotEnd(TariffSlot(600, 1440, 0.3)))
        assertEquals("24:00", formatSlotEnd(TariffSlot(0, 0, 0.3)))
        assertEquals("18:00", formatSlotEnd(TariffSlot(600, 1080, 0.3)))

        // 开始与结束相同视为跨天 24 小时
        val allDay = TariffSlot(600, 600, 0.5)
        assertTrue(allDay.valid)
        assertTrue(allDay.crossesMidnight)
        assertEquals(600 + 1440, allDay.endAbsoluteMinute)
        assertTrue(allDay.covers(0))
        assertTrue(allDay.covers(600))
        assertTrue(allDay.covers(1439))
    }

    @Test
    fun crossMidnightPriceAtAndEstimate() {
        val config = TariffConfig(
            slow = listOf(
                TariffSlot(1320, 480, 0.3), // 22:00-次日 08:00 谷
                TariffSlot(480, 1320, 0.6)  // 08:00-22:00 平
            )
        )
        assertEquals(0.3, config.priceAt(false, 23 * 60)!!, 1e-9)
        assertEquals(0.3, config.priceAt(false, 3 * 60)!!, 1e-9)
        assertEquals(0.3, config.priceAt(false, 7 * 60 + 59)!!, 1e-9)
        assertEquals(0.6, config.priceAt(false, 8 * 60)!!, 1e-9)
        assertEquals(0.6, config.priceAt(false, 21 * 60 + 59)!!, 1e-9)

        // 慢充 23:00-次日 01:00 全在跨天谷段 0.3
        val nightCharge = record(start = ms(2026, 1, 1, 23, 0), durationSec = 2 * 3600.0, energy = 10.0)
        assertEquals(3.0, ChargeCostCalculator.estimate(nightCharge, config)!!, 1e-6)
        // 慢充 次日 07:00-09:00：1 小时谷 0.3 + 1 小时平 0.6 → 均价 0.45
        val morningCharge = record(start = ms(2026, 1, 2, 7, 0), durationSec = 2 * 3600.0, energy = 10.0)
        assertEquals(4.5, ChargeCostCalculator.estimate(morningCharge, config)!!, 1e-6)
        // 时长为 0 且开始时间在跨天时段内
        val noDuration = record(start = ms(2026, 1, 1, 23, 30), durationSec = 0.0, energy = 4.0)
        assertEquals(1.2, ChargeCostCalculator.estimate(noDuration, config)!!, 1e-6)
    }

    @Test
    fun overlapDetectionHandlesCrossMidnight() {
        assertFalse(hasTariffOverlap(listOf(TariffSlot(1320, 480, 0.3), TariffSlot(480, 1320, 0.6))))
        // 跨天 22:00-08:00 与次日早段 07:00-09:00 重叠
        assertTrue(hasTariffOverlap(listOf(TariffSlot(1320, 480, 0.3), TariffSlot(420, 540, 0.6))))
        // 跨天 22:00-06:00 与晚段 21:00-23:00 重叠
        assertTrue(hasTariffOverlap(listOf(TariffSlot(1320, 360, 0.3), TariffSlot(1260, 1380, 0.6))))
        // 相邻不重叠
        assertFalse(hasTariffOverlap(listOf(TariffSlot(1320, 360, 0.3), TariffSlot(360, 1320, 0.6))))
        // 24 小时时段与任意时段重叠
        assertTrue(hasTariffOverlap(listOf(TariffSlot(0, 0, 0.5), TariffSlot(600, 700, 0.6))))
        // 非法时段不参与重叠判断
        assertFalse(hasTariffOverlap(listOf(TariffSlot(0, 1440, 0.5), TariffSlot(600, 700, -1.0))))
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

    @Test
    fun priceDisplayPadsToFourDecimals() {
        assertEquals("1.0000", formatTariffPricePadded(1.0))
        assertEquals("0.6153", formatTariffPricePadded(0.6153))
        assertEquals("0.1000", formatTariffPricePadded(0.1))
        assertEquals("0.0000", formatTariffPricePadded(0.0))
        assertEquals("", formatTariffPricePadded(-1.0))

        assertEquals("1.0000", padTariffPriceText("1"))
        assertEquals("1.2000", padTariffPriceText("1.2"))
        assertEquals("0.3353", padTariffPriceText("0.3353"))
        assertEquals("0.0000", padTariffPriceText("0."))
        assertEquals("", padTariffPriceText(""))
        assertEquals("1.0000", padTariffPriceText("1."))
    }
}
