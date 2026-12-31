package com.ldstudio.micarassistant.domain

import com.ldstudio.micarassistant.core.Constants
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.core.arr
import com.ldstudio.micarassistant.core.asDoubleOrNull
import com.ldstudio.micarassistant.core.asStringOrNull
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
        val timestamps = LinkedHashMap<String, Long?>()
        val ts = epochMillis(iids.firstOrNull()?.get("timestamp"))
        for (it in iids) {
            val code = it.str("iid") ?: continue
            values[code] = it["value"]
            timestamps[code] = epochMillis(it["timestamp"])
        }
        fun numOrNull(code: String): Double? = values[code].asDoubleOrNull()
        fun intOrNull(code: String): Int? = numOrNull(code)?.toInt()

        val tireUnit = intOrNull("9.5.1")
        fun tire(code: String): Int? = toTireKpa(values[code], tireUnit)

        // 实时位置：13.1.9=经度、13.1.10=纬度（字符串小数），13.1.8=坐标系类型（2=GCJ-02，0=WGS-84）
        val gpsType = intOrNull("13.1.8")
        val gpsLng = values["13.1.9"].asDoubleOrNull()
        val gpsLat = values["13.1.10"].asDoubleOrNull()
        val position = vehiclePosition(gpsLat, gpsLng, gpsType)
        val gpsTime = timestamps["13.1.9"] ?: timestamps["13.1.10"] ?: timestamps["13.1.8"]

        return StatusInfo(
            batteryLevel = numOrNull("4.4.1"),
            // 4.4.3 为动态续航（按近期能耗估算），4.4.18 为 CLTC；可行驶续航优先动态值
            remainingRange = numOrNull("4.4.3") ?: numOrNull("4.4.18"),
            dynamicRange = numOrNull("4.4.3"),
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
            scheduledStart = clockText(values["17.1.6"]),
            scheduledEnd = clockText(values["17.1.7"]),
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
            lastRemoteStart = epochMillis(values["13.11.5"]),
            timestamp = ts,
            vehicleLat = position?.first,
            vehicleLng = position?.second,
            gpsType = gpsType,
            gpsTime = gpsTime,
            hasData = true
        )
    }

    /**
     * 校验并转换车辆实时位置：过滤空值、0、越界坐标；13.1.8=0 表示 WGS-84，需转为高德底图使用的 GCJ-02，
     * 其他值（实测 2）按 GCJ-02 直接使用。
     */
    private fun vehiclePosition(lat: Double?, lng: Double?, gpsType: Int?): Pair<Double, Double>? {
        if (lat == null || lng == null) return null
        if (!lat.isFinite() || !lng.isFinite()) return null
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
        if (lat == 0.0 && lng == 0.0) return null
        return if (gpsType == 0) CoordTransform.wgs84ToGcj02(lat, lng) else lat to lng
    }

    /** 兼容 10 位秒级与 13 位毫秒级时间戳，以及日期字符串 */
    private fun epochMillis(element: JsonElement?): Long? {
        val raw = element.asStringOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return TimeUtil.parseTime(raw)
    }

    /** 定时充电时间：兼容 "22:00"、"2200"、"800" 等形态，统一显示 HH:mm */
    internal fun clockText(element: JsonElement?): String? {
        val raw = element.asStringOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val hm = Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(raw)
        if (hm != null) {
            val h = hm.groupValues[1].toIntOrNull()
            val m = hm.groupValues[2].toIntOrNull()
            if (h != null && m != null && h in 0..23 && m in 0..59) {
                return String.format(java.util.Locale.CHINA, "%02d:%02d", h, m)
            }
        }
        val n = raw.toIntOrNull()
        if (n != null && n in 0..2359 && n % 100 in 0..59) {
            return String.format(java.util.Locale.CHINA, "%02d:%02d", n / 100, n % 100)
        }
        return raw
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
        2 -> "已锁车"
        else -> "状态 $lock"
    }

    /** 前备箱 / 后备箱 / 充电口：val_map 1=已打开，2=已关闭（0 兼容旧数据） */
    fun openCloseText(v: Int?): String = when (v) {
        null -> "—"
        1 -> "已打开"
        0, 2 -> "已关闭"
        else -> "状态 $v"
    }

    fun trunkText(trunk: Int?): String = openCloseText(trunk)

    /**
     * 哨兵模式：0=已关闭，1=已开启，2=行车记录。
     * 与通用开关不同，2 不是简单的「已开启」，需单独展示。
     */
    fun sentryText(v: Int?): String = when (v) {
        null -> "—"
        0 -> "已关闭"
        1 -> "已开启"
        2 -> "行车记录"
        else -> "状态 $v"
    }

    /** 通用开关状态：关闭统一显示「已关闭」，开启统一显示「已开启」 */
    fun onOff(v: Int?): String = when (v) {
        null -> "—"
        0 -> "已关闭"
        1 -> "已开启"
        else -> "状态 $v"
    }

    /**
     * 车窗状态来自打开百分比（0~100）：
     * 0 显示「已关闭」，其余显示「已打开 N%」。
     */
    fun windowText(v: Double?): String {
        if (v == null) return "—"
        val pct = v.coerceIn(0.0, 100.0)
        if (pct <= 0.0) return "已关闭"
        val text = if (pct == Math.floor(pct)) {
            pct.toInt().toString()
        } else {
            String.format(java.util.Locale.CHINA, "%.1f", pct).trimEnd('0').trimEnd('.')
        }
        return "已打开 $text%"
    }

    fun tireWarn(v: Int?): Boolean = v != null && v < Constants.TIRE_WARN_KPA
}
