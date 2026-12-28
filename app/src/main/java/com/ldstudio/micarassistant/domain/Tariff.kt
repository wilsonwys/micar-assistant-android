package com.ldstudio.micarassistant.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** 分时电价时段：分钟数范围 0..1440（结束 1440 表示 24:00），price 单位为元/kWh */
data class TariffSlot(
    val startMinute: Int,
    val endMinute: Int,
    val price: Double
) {
    /** 时段合法：开始早于结束、范围在一天内、电价在 0~100 元/kWh */
    val valid: Boolean
        get() = startMinute in 0..1439 &&
            endMinute in 1..1440 &&
            startMinute < endMinute &&
            price.isFinite() &&
            price >= 0.0 &&
            price <= MAX_PRICE

    fun covers(minuteOfDay: Int): Boolean = minuteOfDay >= startMinute && minuteOfDay < endMinute

    companion object {
        const val MAX_PRICE = 100.0
    }
}

/** 分时电价配置：慢充 / 快充分别维护时段列表 */
data class TariffConfig(
    val slow: List<TariffSlot> = emptyList(),
    val dc: List<TariffSlot> = emptyList()
) {
    fun slots(isDc: Boolean): List<TariffSlot> = if (isDc) dc else slow

    fun withSlots(isDc: Boolean, slots: List<TariffSlot>): TariffConfig {
        val sorted = slots.sortedBy { it.startMinute }
        return if (isDc) copy(dc = sorted) else copy(slow = sorted)
    }

    val configured: Boolean get() = slow.any { it.valid } || dc.any { it.valid }

    fun summary(): String {
        val s = slow.count { it.valid }
        val d = dc.count { it.valid }
        return if (s == 0 && d == 0) "未配置" else "慢充 $s 段 · 快充 $d 段"
    }

    /** 某一时刻（当天分钟数）对应的电价；未命中任何时段返回 null */
    fun priceAt(isDc: Boolean, minuteOfDay: Int): Double? =
        slots(isDc).firstOrNull { it.valid && it.covers(minuteOfDay) }?.price
}

/** 单条充电记录的电费结果：实际电费优先，否则按分时电价估算 */
data class ChargeCost(
    val amount: Double? = null,
    val isActual: Boolean = false,
    val avgPrice: Double? = null
)

object ChargeCostCalculator {
    private val ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
    private const val MAX_SPAN_MINUTES = 48 * 60

    /** 充电记录的唯一键：优先 chargeId，否则由开始时间与电量组成（与列表去重规则一致） */
    fun keyOf(record: ChargeRecord): String =
        record.chargeId.ifBlank { "${record.startTime}_${record.energy}" }

    fun resolve(record: ChargeRecord, config: TariffConfig, actualFees: Map<String, Double>): ChargeCost {
        val actual = actualFees[keyOf(record)]
        if (actual != null && actual.isFinite() && actual >= 0.0) {
            return ChargeCost(
                amount = actual,
                isActual = true,
                avgPrice = if (record.energy > 0.0) actual / record.energy else null
            )
        }
        val estimate = estimate(record, config) ?: return ChargeCost()
        return ChargeCost(
            amount = estimate,
            isActual = false,
            avgPrice = if (record.energy > 0.0) estimate / record.energy else null
        )
    }

    /** 按充电类型取分时电价，按充电起止时段加权平均后乘以充电电量；无法估算返回 null */
    fun estimate(record: ChargeRecord, config: TariffConfig): Double? {
        if (record.energy <= 0.0) return null
        val start = record.startTime ?: return null
        val slots = config.slots(record.isDc).filter { it.valid }
        if (slots.isEmpty()) return null
        val end = record.endTime
        val avgPrice = if (end != null && end > start) {
            averagePrice(slots, start, end)
        } else {
            slots.firstOrNull { it.covers(minuteOfDay(start)) }?.price
        }
        return avgPrice?.let { it * record.energy }
    }

    private fun averagePrice(slots: List<TariffSlot>, startMs: Long, endMs: Long): Double? {
        val startMin = startMs / 60_000L
        val endMin = minOf(endMs / 60_000L, startMin + MAX_SPAN_MINUTES)
        if (endMin <= startMin) return null
        var sum = 0.0
        var count = 0
        var m = startMin
        while (m < endMin) {
            val minuteOfDay = minuteOfDay(m * 60_000L)
            val price = slots.firstOrNull { it.covers(minuteOfDay) }?.price
            if (price != null) {
                sum += price
                count++
            }
            m++
        }
        return if (count > 0) sum / count else null
    }

    private fun minuteOfDay(ms: Long): Int {
        val t = Instant.ofEpochMilli(ms).atZone(ZONE).toLocalTime()
        return t.hour * 60 + t.minute
    }
}

/** 分钟数格式化为 HH:mm（1440 → 24:00） */
fun formatMinuteOfDay(minute: Int): String {
    val m = minute.coerceIn(0, 1440)
    return String.format(Locale.CHINA, "%02d:%02d", m / 60, m % 60)
}

/** 解析 HH:mm 为分钟数（允许 24:00 表示 1440），非法返回 null */
fun parseMinuteOfDay(text: String?): Int? {
    val s = text?.trim().orEmpty()
    val match = Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(s) ?: return null
    val h = match.groupValues[1].toIntOrNull() ?: return null
    val m = match.groupValues[2].toIntOrNull() ?: return null
    if (m !in 0..59) return null
    if (h == 24 && m == 0) return 1440
    if (h !in 0..23) return null
    return h * 60 + m
}

/** 电价配置持久化编解码（JSON，解析失败回退空配置） */
object TariffCodec {
    fun encode(config: TariffConfig): String {
        val root = buildJsonObject {
            put("slow", buildJsonArray { config.slow.forEach { add(slotJson(it)) } })
            put("dc", buildJsonArray { config.dc.forEach { add(slotJson(it)) } })
        }
        return root.toString()
    }

    fun decode(text: String?): TariffConfig {
        if (text.isNullOrBlank()) return TariffConfig()
        return runCatching {
            val root = Json.parseToJsonElement(text).jsonObject
            TariffConfig(
                slow = parseSlots(root["slow"]),
                dc = parseSlots(root["dc"])
            )
        }.getOrDefault(TariffConfig())
    }

    private fun slotJson(slot: TariffSlot) = buildJsonObject {
        put("s", JsonPrimitive(slot.startMinute))
        put("e", JsonPrimitive(slot.endMinute))
        put("p", JsonPrimitive(slot.price))
    }

    private fun parseSlots(el: JsonElement?): List<TariffSlot> {
        val arr = runCatching { el?.jsonArray }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { item ->
            val o = runCatching { item.jsonObject }.getOrNull() ?: return@mapNotNull null
            val s = (o["s"] as? JsonPrimitive)?.intOrNull
            val e = (o["e"] as? JsonPrimitive)?.intOrNull
            val p = (o["p"] as? JsonPrimitive)?.doubleOrNull
            if (s == null || e == null || p == null) return@mapNotNull null
            TariffSlot(s, e, p).takeIf { it.valid }
        }.sortedBy { it.startMinute }
    }
}

/** 单条充电记录实际电费映射的持久化编解码（key 为记录唯一键，value 为元） */
object ChargeFeeCodec {
    fun encode(fees: Map<String, Double>): String {
        if (fees.isEmpty()) return ""
        return buildJsonObject {
            fees.forEach { (k, v) ->
                if (k.isNotBlank() && v.isFinite() && v >= 0.0) put(k, JsonPrimitive(v))
            }
        }.toString()
    }

    fun decode(text: String?): Map<String, Double> {
        if (text.isNullOrBlank()) return emptyMap()
        return runCatching {
            Json.parseToJsonElement(text).jsonObject.mapNotNull { (k, v) ->
                val d = (v as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
                if (d.isFinite() && d >= 0.0) k to d else null
            }.toMap()
        }.getOrDefault(emptyMap())
    }
}
