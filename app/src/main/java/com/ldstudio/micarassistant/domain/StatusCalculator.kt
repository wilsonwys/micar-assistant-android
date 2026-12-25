package com.ldstudio.micarassistant.domain

import com.ldstudio.micarassistant.core.Constants
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.core.arr
import com.ldstudio.micarassistant.core.asDoubleOrNull
import com.ldstudio.micarassistant.core.asLongOrNull
import com.ldstudio.micarassistant.core.asStringOrNull
import com.ldstudio.micarassistant.core.long
import com.ldstudio.micarassistant.core.num
import com.ldstudio.micarassistant.core.obj
import com.ldstudio.micarassistant.core.str
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

object StatusCalculator {
    fun parse(raw: JsonObject?): StatusInfo {
        if (raw == null) return StatusInfo()
        val iids = raw.arr("iids").filterIsInstance<JsonObject>()
        if (iids.isEmpty()) return StatusInfo()
        val values = LinkedHashMap<String, JsonElement?>()
        var ts: Long? = null
        for (it in iids) {
            val code = it.str("iid") ?: continue
            values[code] = it["value"]
            if (ts == null) ts = it["timestamp"].asLongOrNull() ?: TimeUtil.parseTime(it.str("timestamp"))
        }
        fun numOrNull(code: String): Double? = values[code].asDoubleOrNull()
        fun intOrNull(code: String): Int? = numOrNull(code)?.toInt()

        val tireUnit = intOrNull("9.5.1")
        fun tire(code: String): Int? = toTireKpa(values[code], tireUnit)

        return StatusInfo(
            batteryLevel = numOrNull("4.4.1"),
            // 优先 CLTC 续航(4.4.18)，旧字段 4.4.3 作为 WLTC/兜底
            remainingRange = numOrNull("4.4.18") ?: numOrNull("4.4.3"),
            cltcRange = numOrNull("4.4.18"),
            wltcRange = numOrNull("4.4.3"),
            totalMileage = numOrNull("13.2.1"),
            speed = numOrNull("13.3.1"),
            gear = intOrNull("13.6.1"),
            inTemp = numOrNull("7.2.1"),
            targetTemp = numOrNull("7.2.3"),
            acOn = intOrNull("7.1.1"),
            defrost = intOrNull("7.1.4"),
            rearDefrost = intOrNull("12.1.2"),
            maxCool = intOrNull("7.7.13"),
            maxHeat = intOrNull("7.7.12"),
            lock = intOrNull("2.1.3"),
            frunk = intOrNull("2.7.1"),
            trunk = intOrNull("2.8.1") ?: intOrNull("2.8.3"),
            chargePort = intOrNull("8.1.1"),
            sentry = intOrNull("10.1.1"),
            scheduledCharge = intOrNull("17.1.5"),
            scheduledStart = values["17.1.6"].asStringOrNull(),
            scheduledEnd = values["17.1.7"].asStringOrNull(),
            windowFl = numOrNull("5.1.1"),
            windowFr = numOrNull("5.2.1"),
            windowRl = numOrNull("5.3.1"),
            windowRr = numOrNull("5.4.1"),
            tireFl = tire("9.1.1"),
            tireFr = tire("9.2.1"),
            tireRl = tire("9.3.1"),
            tireRr = tire("9.4.1"),
            tireUnit = tireUnit,
            remoteStart = intOrNull("13.11.4"),
            lastRemoteStart = values["13.11.5"].asLongOrNull() ?: TimeUtil.parseTime(values["13.11.5"].asStringOrNull()),
            timestamp = ts,
            hasData = true
        )
    }

    private fun toTireKpa(element: JsonElement?, unit: Int?): Int? {
        if (element == null) return null
        val raw = element.asStringOrNull() ?: return null
        val n = raw.toDoubleOrNull() ?: Regex("-?\\d+(?:\\.\\d+)?").find(raw)?.value?.toDoubleOrNull() ?: return null
        val lower = raw.lowercase()
        val u = when {
            lower.contains("bar") -> 1
            lower.contains("psi") -> 2
            lower.contains("kpa") || lower.contains("pa") -> 0
            else -> unit ?: if (n > 10) 0 else 1
        }
        val kpa = when (u) {
            1 -> n * 100.0
            2 -> n * 6.894757
            else -> if (n >= 1000) n / 1000.0 else n
        }
        return Math.round(kpa).toInt()
    }

    fun lockText(lock: Int?): String = when (lock) {
        null -> "—"
        1 -> "已解锁"
        2 -> "已锁定"
        else -> "状态 $lock"
    }

    fun trunkText(trunk: Int?): String = when (trunk) {
        null -> "—"
        0 -> "已关闭"
        1, 6 -> "已开启"
        2 -> "正在关闭"
        3 -> "已停止"
        5 -> "正在开启"
        else -> "状态 $trunk"
    }

    fun openCloseText(v: Int?): String = when (v) {
        null -> "—"
        0 -> "已关闭"
        else -> "已开启"
    }

    fun onOff(v: Int?): String = when (v) {
        null -> "—"
        0 -> "关闭"
        else -> "开启"
    }

    fun windowText(v: Double?): String = when {
        v == null -> "—"
        v.toInt() == 0 -> "关闭"
        else -> "开启 ${Math.round(v)}%"
    }

    fun tireWarn(v: Int?): Boolean = v != null && v < Constants.TIRE_WARN_KPA
}
