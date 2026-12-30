package com.ldstudio.micarassistant.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object TimeUtil {
    val zone: ZoneId = ZoneId.of(Constants.TIMEZONE)
    private val dateTimeFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
    private val dateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CHINA)
    private val syncFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.CHINA)
    private val hmFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
    private val weekdayNames = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    /**
     * 兼容小米接口的两种时间形态：
     * - 毫秒/秒时间戳字符串或数字（绝对时刻，UTC）
     * - "YYYY-MM-DD HH:mm:ss" 本地时间字符串（按北京时间解析，无时区后缀）
     * - 带时区的 ISO 字符串
     */
    fun parseTime(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        val s = value.trim()
        if (s.matches(Regex("^\\d{10,}$"))) {
            val n = s.toLongOrNull() ?: return null
            return if (n < 10_000_000_000L) n * 1000 else n
        }
        if (s.matches(Regex("^\\d{4}-\\d{2}-\\d{2}[T ]\\d{2}:\\d{2}(:\\d{2}(\\.\\d+)?)?(Z|[+-]\\d{2}:?\\d{2})$", RegexOption.IGNORE_CASE))) {
            val iso = s.replace(' ', 'T')
            runCatching { return Instant.parse(iso).toEpochMilli() }
            runCatching { return OffsetDateTime.parse(iso).toInstant().toEpochMilli() }
        }
        val m = Regex("^(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})(?:[ T](\\d{1,2}):(\\d{2})(?::(\\d{2}))?)?").find(s)
        if (m != null) {
            val g = m.groupValues
            val ldt = LocalDateTime.of(
                g[1].toInt(), g[2].toInt(), g[3].toInt(),
                g.getOrNull(4)?.toIntOrNull() ?: 0,
                g.getOrNull(5)?.toIntOrNull() ?: 0,
                g.getOrNull(6)?.toIntOrNull() ?: 0
            )
            return ldt.atZone(zone).toInstant().toEpochMilli()
        }
        return runCatching { Instant.parse(s).toEpochMilli() }.getOrNull()
    }

    fun parseTime(value: Long?): Long? = value

    fun parseTime(value: Any?): Long? = when (value) {
        null -> null
        is Number -> {
            val n = value.toLong()
            if (n < 10_000_000_000L) n * 1000 else n
        }
        else -> parseTime(value.toString())
    }

    fun formatDateTime(ms: Long?): String {
        if (ms == null) return "—"
        return Instant.ofEpochMilli(ms).atZone(zone).format(dateTimeFmt)
    }

    fun formatDateTime(value: String?): String = formatDateTime(parseTime(value))

    fun formatSync(ms: Long?): String {
        if (ms == null) return "—"
        return Instant.ofEpochMilli(ms).atZone(zone).format(syncFmt)
    }

    fun formatDate(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).format(dateFmt)

    fun dayKey(value: String?): String {
        if (value.isNullOrBlank()) return ""
        val s = value.trim()
        if (Regex("^\\d{4}-\\d{2}-\\d{2}").containsMatchIn(s)) return s.take(10)
        val t = parseTime(s) ?: return ""
        return formatDate(t)
    }

    fun dayKey(value: Long?): String = if (value == null) "" else formatDate(value)

    /** 统一日期键为紧凑 8 位（yyyyMMdd），兼容 yyyy-MM-dd、yyyyMMdd 与时间戳 */
    fun compactKey(value: String?): String {
        val s = value?.trim().orEmpty()
        if (s.isEmpty()) return ""
        if (Regex("^\\d{8}$").matches(s)) return s
        val day = dayKey(s)
        if (Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(day)) return day.replace("-", "")
        return ""
    }

    fun hourMinute(ms: Long?): String {
        if (ms == null) return "—"
        return Instant.ofEpochMilli(ms).atZone(zone).format(hmFmt)
    }

    fun hourMinute(value: String?): String {
        if (value.isNullOrBlank()) return "—"
        val s = value.trim()
        if (!Regex("(Z|[+-]\\d{2}:?\\d{2})$", RegexOption.IGNORE_CASE).containsMatchIn(s)) {
            val m = Regex("(\\d{1,2}):(\\d{2})").find(s)
            if (m != null) return "${m.groupValues[1].padStart(2, '0')}:${m.groupValues[2]}"
        }
        val t = parseTime(s) ?: return "—"
        return Instant.ofEpochMilli(t).atZone(zone).format(hmFmt)
    }

    fun todayCst(): String = LocalDate.now(zone).format(dateFmt)

    fun cstDay(offsetDays: Int): String = LocalDate.now(zone).plusDays(offsetDays.toLong()).format(dateFmt)

    fun compactDay(offsetDays: Int): String = cstDay(offsetDays).replace("-", "")

    fun recentCompactDays(count: Int): List<String> = (0 until count).map { compactDay(-it) }

    fun recentMonthKeys(count: Int): Set<String> {
        val ym = java.time.YearMonth.now(zone)
        return (0 until count).map {
            ym.minusMonths(it.toLong()).format(DateTimeFormatter.ofPattern("yyyyMM", Locale.CHINA))
        }.toSet()
    }

    fun formatDay(day: String?): String {
        if (day.isNullOrBlank()) return "—"
        return runCatching {
            val d = LocalDate.parse(day)
            val wd = weekdayNames[d.dayOfWeek.value - 1]
            "${d.year}年${String.format(Locale.CHINA, "%02d", d.monthValue)}月${String.format(Locale.CHINA, "%02d", d.dayOfMonth)}日 $wd"
        }.getOrDefault(day)
    }

    fun formatDayFromValue(value: String?): String {
        val day = dayKey(value)
        return if (day.isBlank()) "—" else formatDay(day)
    }

    fun monthLabel(yyyymm: String): String {
        if (yyyymm.length < 6) return yyyymm
        return "${yyyymm.take(4)}年${yyyymm.substring(4, 6)}月"
    }

    fun nowMs(): Long = System.currentTimeMillis()
}
