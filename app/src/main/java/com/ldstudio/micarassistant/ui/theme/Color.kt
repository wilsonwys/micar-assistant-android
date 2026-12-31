package com.ldstudio.micarassistant.ui.theme

import androidx.compose.ui.graphics.Color

data class MicarColors(
    val bg: Color,
    /** 页面背景顶部色，与 [bg] 组成纵向微渐变，避免大面积纯色发闷 */
    val bgTop: Color,
    val surface: Color,
    /** 卡片纵向渐变（上浅下深/上白下灰），塑造轻微质感 */
    val cardTop: Color,
    val cardBottom: Color,
    val surface2: Color,
    val surface3: Color,
    val border: Color,
    val borderSoft: Color,
    val text: Color,
    val text2: Color,
    val muted: Color,
    val accent: Color,
    val accentStrong: Color,
    val accentSoft: Color,
    val accentInk: Color,
    val data: Color,
    val dataSoft: Color,
    val track: Color,
    val start: Color,
    val end: Color,
    val warn: Color,
    val danger: Color,
    val ok: Color,
    val isDark: Boolean
)

/**
 * 深色主题：参考小米汽车 App，近黑画布 + 深灰渐变卡片 + 8% 白色细描边 + 单一蓝色强调。
 * 卡片之间靠明度层次而不是粗边框区分，文字保持高对比但压住字重。
 */
val DarkMicarColors = MicarColors(
    bg = Color(0xFF090A0C),
    bgTop = Color(0xFF111317),
    surface = Color(0xFF17191D),
    cardTop = Color(0xFF1E2026),
    cardBottom = Color(0xFF17191D),
    surface2 = Color(0xFF23252B),
    surface3 = Color(0xFF2E3138),
    border = Color(0x14FFFFFF),
    borderSoft = Color(0x0AFFFFFF),
    text = Color(0xFFF3F4F6),
    text2 = Color(0xFFC3C8D0),
    muted = Color(0xFF878E99),
    accent = Color(0xFF3E82F7),
    accentStrong = Color(0xFF2E6FE8),
    accentSoft = Color(0x263E82F7),
    accentInk = Color(0xFFFFFFFF),
    data = Color(0xFF5B93FF),
    dataSoft = Color(0x1F5B93FF),
    track = Color(0xFFFF6A00),
    start = Color(0xFF2F7CF6),
    end = Color(0xFFE5484D),
    warn = Color(0xFFF2B24C),
    danger = Color(0xFFF26D6D),
    ok = Color(0xFF34C77B),
    isDark = true
)

/**
 * 浅色主题：中性冷灰画布 + 纯白卡片 + 极淡描边，强调色与深色统一为蓝，避免绿色与橙色同时抢眼。
 */
val LightMicarColors = MicarColors(
    bg = Color(0xFFF3F4F6),
    bgTop = Color(0xFFFBFBFD),
    surface = Color(0xFFFFFFFF),
    cardTop = Color(0xFFFFFFFF),
    cardBottom = Color(0xFFFBFBFD),
    surface2 = Color(0xFFF3F4F7),
    surface3 = Color(0xFFE8EAEF),
    border = Color(0xFFE6E8ED),
    borderSoft = Color(0xFFEEF0F4),
    text = Color(0xFF0E1013),
    text2 = Color(0xFF3B4048),
    muted = Color(0xFF858B95),
    accent = Color(0xFF2B6FF2),
    accentStrong = Color(0xFF1F5FE0),
    accentSoft = Color(0x1A2B6FF2),
    accentInk = Color(0xFFFFFFFF),
    data = Color(0xFF2B6FF2),
    dataSoft = Color(0x1A2B6FF2),
    track = Color(0xFFFF6A00),
    start = Color(0xFF2F7CF6),
    end = Color(0xFFE5484D),
    warn = Color(0xFFB4731A),
    danger = Color(0xFFD95858),
    ok = Color(0xFF1FA971),
    isDark = false
)
