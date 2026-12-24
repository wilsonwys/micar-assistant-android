package com.ldstudio.micarassistant.ui

import com.ldstudio.micarassistant.core.TimeUtil
import java.util.Locale

fun fmtNum(v: Double?, digits: Int = 1): String {
    if (v == null || v.isNaN()) return "—"
    return String.format(Locale.CHINA, "%.${digits}f", v)
}

fun fmtInt(v: Double?): String = fmtNum(v, 0)

fun fmtInt(v: Int?): String = v?.toString() ?: "—"

fun fmtKm(meters: Double?): String {
    if (meters == null) return "—"
    return fmtNum(meters / 1000.0, 1)
}

fun fmtDurationMinutes(ms: Double?): String {
    if (ms == null) return "—"
    val min = ms / 60000.0
    return if (min >= 60) fmtNum(min / 60.0, 1) + " 小时" else fmtNum(min, 0) + " 分钟"
}

fun fmtChargeDuration(sec: Double): String {
    return if (sec >= 3600) fmtNum(sec / 3600.0, 1) + " 小时" else fmtNum(sec / 60.0, 0) + " 分钟"
}

/** 卡片内紧凑时间：MM-dd HH:mm（省略年份与秒，避免半宽卡片折行/截断） */
fun fmtShortDateTime(value: String?): String {
    val full = TimeUtil.formatDateTime(value)
    return if (full.length >= 16) full.substring(5, 16) else full
}

fun fmtShortDateTime(ms: Long?): String {
    val full = TimeUtil.formatDateTime(ms)
    return if (full.length >= 16) full.substring(5, 16) else full
}
