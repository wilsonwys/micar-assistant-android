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

/**
 * 卡片内紧凑时间：当年省略年份与秒（MM-dd HH:mm），跨年保留年份（yyyy-MM-dd HH:mm）。
 * 避免半宽卡片里 "yyyy-MM-dd HH:mm" 被截断；跨年文本由卡片自动缩放字号保证完整显示。
 */
fun fmtShortDateTime(value: String?): String = compactCardTime(TimeUtil.formatDateTime(value))

fun fmtShortDateTime(ms: Long?): String = compactCardTime(TimeUtil.formatDateTime(ms))

/** 需要精确到秒的卡片时间（实时状态「最近刷新」）：当年 MM-dd HH:mm:ss，跨年保留年份 */
fun fmtShortDateTimeWithSeconds(ms: Long?): String {
    val full = TimeUtil.formatDateTime(ms)
    if (full.length < 19) return full
    val year = full.substring(0, 4)
    return if (year == TimeUtil.todayCst().take(4)) full.substring(5, 19) else full
}

private fun compactCardTime(full: String): String {
    if (full.length < 16) return full
    val year = full.substring(0, 4)
    return if (year == TimeUtil.todayCst().take(4)) full.substring(5, 16) else full.substring(0, 16)
}
