package com.ldstudio.micarassistant.domain

/**
 * 「近30天能耗」卡片的展示辅助：数据与小米汽车 App 同源（data_page.energyStat），
 * rank 在官方界面中作为「超越 xx% 车友」的百分比展示，province 作为车友范围。
 */
object EnergyShare {
    /** 解析排名百分比（兼容 "33"、"33%" 等形态），限定在 0..100 */
    fun percent(rank: String?): Int? {
        val raw = rank?.trim()?.removeSuffix("%")?.trim().orEmpty()
        val value = raw.toDoubleOrNull() ?: return null
        if (!value.isFinite()) return null
        return value.toInt().coerceIn(0, 100)
    }

    /** 圆环下方文案：有省份时「超越安徽车友」，无省份时回退「超越同城车友」 */
    fun subtitle(province: String?): String {
        val p = province?.trim().orEmpty()
        return if (p.isEmpty()) "超越同城车友" else "超越${p}车友"
    }
}
