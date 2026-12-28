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
import kotlin.math.roundToLong

/**
 * 分时电价时段：分钟数范围 0..1440（结束 1440 表示 24:00），price 单位为元/kWh。
 * 支持跨天：结束时间不晚于开始时间时视为次日时间（如 22:00-08:00 表示到次日 08:00），
 * 开始与结束相同视为跨天 24 小时。
 */
data class TariffSlot(
    val startMinute: Int,
    val endMinute: Int,
    val price: Double
) {
    /** 结束时间是否落在次日（结束钟表时间不晚于开始时间，24:00 除外） */
    val crossesMidnight: Boolean
        get() = endMinute in 0..1439 && endMinute <= startMinute

    /** 结束时间相对开始当天的绝对分钟数（跨天时大于 1440） */
    val endAbsoluteMinute: Int
        get() = when {
            endMinute == 1440 -> 1440
            endMinute <= startMinute -> endMinute + 1440
            else -> endMinute
        }

    /** 时段合法：分钟范围在一天内（结束 1440 表示 24:00）、电价在 0~100 元/kWh */
    val valid: Boolean
        get() = startMinute in 0..1439 &&
            endMinute in 0..1440 &&
            price.isFinite() &&
            price >= 0.0 &&
            price <= MAX_PRICE

    fun covers(minuteOfDay: Int): Boolean = when {
        endMinute == 1440 -> minuteOfDay >= startMinute && minuteOfDay < 1440
        endMinute > startMinute -> minuteOfDay >= startMinute && minuteOfDay < endMinute
        endMinute < startMinute -> minuteOfDay >= startMinute || minuteOfDay < endMinute
        else -> true // 开始与结束相同：视为跨天 24 小时
    }

    companion object {
        const val MAX_PRICE = 100.0
    }
}

/** 同一类型内时段是否重叠（按分钟标记，跨天时段与次日时段的重叠也会检出） */
fun hasTariffOverlap(slots: List<TariffSlot>): Boolean {
    val covered = BooleanArray(1440)
    for (slot in slots) {
        if (!slot.valid) continue
        for (m in 0 until 1440) {
            if (slot.covers(m)) {
                if (covered[m]) return true
                covered[m] = true
            }
        }
    }
    return false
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

    companion object {
        /** 默认电价：慢充 08:00-22:00 0.6153、22:00-次日 08:00 0.3353；快充 00:00-24:00 1.00 */
        fun default(): TariffConfig = TariffConfig(
            slow = listOf(
                TariffSlot(480, 1320, 0.6153),
                TariffSlot(1320, 480, 0.3353)
            ),
            dc = listOf(TariffSlot(0, 1440, 1.0))
        )
    }
}

/** 电价最多保留 4 位小数 */
const val TARIFF_PRICE_DECIMALS = 4

/** 清洗电价输入：仅数字与一个小数点，整数最多 3 位、小数最多 4 位（如 0.3353） */
fun sanitizeTariffPriceInput(raw: String): String {
    val filtered = raw.filter { it.isDigit() || it == '.' }
    if (filtered.isEmpty()) return ""
    val dot = filtered.indexOf('.')
    val intRaw = if (dot >= 0) filtered.substring(0, dot) else filtered
    val intPart = intRaw.filter { it.isDigit() }.take(3).trimStart('0').ifEmpty { "0" }
    if (dot < 0) return intPart
    val decPart = filtered.substring(dot + 1).filter { it.isDigit() }.take(TARIFF_PRICE_DECIMALS)
    return "$intPart.$decPart"
}

/** 电价文本格式化：固定补齐 4 位小数（如 1 -> 1.0000） */
fun formatTariffPricePadded(price: Double): String {
    if (!price.isFinite() || price < 0.0) return ""
    val rounded = (price * 10_000.0).roundToLong() / 10_000.0
    return String.format(Locale.US, "%.4f", rounded)
}

/** 电价文本补齐到 4 位小数；无法解析或为负数时原样返回 */
fun padTariffPriceText(text: String): String {
    val value = text.trim().toDoubleOrNull() ?: return text
    return formatTariffPricePadded(value).ifEmpty { text }
}

/** 电价文本格式化：保留最多 4 位小数并去掉末尾多余的 0 */
fun formatTariffPrice(price: Double): String =
    formatTariffPricePadded(price).trimEnd('0').trimEnd('.').ifEmpty { "0" }.let {
        if (price.isFinite() && price >= 0.0) it else ""
    }

/** 电费结果保留到分（2 位小数） */
fun roundToCents(amount: Double): Double = (amount * 100.0).roundToLong() / 100.0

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
            val amount = roundToCents(actual)
            return ChargeCost(
                amount = amount,
                isActual = true,
                avgPrice = if (record.energy > 0.0) amount / record.energy else null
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
        return avgPrice?.let { roundToCents(it * record.energy) }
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

/** 时段结束时间展示：跨天显示「次日 HH:mm」（结束 24:00 仍显示 24:00） */
fun formatSlotEnd(slot: TariffSlot): String = when {
    slot.endMinute == 1440 -> "24:00"
    slot.startMinute == 0 && slot.endMinute == 0 -> "24:00"
    slot.crossesMidnight -> "次日 ${formatMinuteOfDay(slot.endMinute)}"
    else -> formatMinuteOfDay(slot.endMinute)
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
        if (text.isNullOrBlank()) return TariffConfig.default()
        return runCatching {
            val root = Json.parseToJsonElement(text).jsonObject
            TariffConfig(
                slow = parseSlots(root["slow"]),
                dc = parseSlots(root["dc"])
            )
        }.getOrDefault(TariffConfig.default())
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
