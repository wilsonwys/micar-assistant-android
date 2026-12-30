package com.ldstudio.micarassistant.ui.theme

import androidx.compose.ui.graphics.Color

data class MicarColors(
    val bg: Color,
    val surface: Color,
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

/** 深色主题：参考小米汽车 App，中性近黑底色 + 深灰卡片 + 白色文字 + 小米蓝强调色，避免蓝紫/青绿偏色 */
val DarkMicarColors = MicarColors(
    bg = Color(0xFF0C0D0F),
    surface = Color(0xFF17181B),
    surface2 = Color(0xFF1F2125),
    surface3 = Color(0xFF2A2C31),
    border = Color(0xFF2C2E33),
    borderSoft = Color(0xFF212327),
    text = Color(0xFFF3F4F6),
    text2 = Color(0xFFC7CBD1),
    muted = Color(0xFF8C9199),
    accent = Color(0xFF3B82F6),
    accentStrong = Color(0xFF2563EB),
    accentSoft = Color(0x263B82F6),
    accentInk = Color(0xFFFFFFFF),
    data = Color(0xFFF3F4F6),
    dataSoft = Color(0x1FF3F4F6),
    track = Color(0xFFFF6700),
    start = Color(0xFF2F7CF6),
    end = Color(0xFFE5484D),
    warn = Color(0xFFF5B454),
    danger = Color(0xFFF07178),
    ok = Color(0xFF3CCB7F),
    isDark = true
)

val LightMicarColors = MicarColors(
    bg = Color(0xFFF2F5F8),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFEEF3F7),
    surface3 = Color(0xFFE3EAF1),
    border = Color(0xFFD8E1E9),
    borderSoft = Color(0xFFE6EDF3),
    text = Color(0xFF14212C),
    text2 = Color(0xFF3D4F60),
    muted = Color(0xFF5F7082),
    accent = Color(0xFF0D8A70),
    accentStrong = Color(0xFF0A755F),
    accentSoft = Color(0x1A0D8A70),
    accentInk = Color(0xFFFFFFFF),
    data = Color(0xFFD96312),
    dataSoft = Color(0x1AD96312),
    track = Color(0xFFFF6700),
    start = Color(0xFF2F7CF6),
    end = Color(0xFFE5484D),
    warn = Color(0xFFA86A10),
    danger = Color(0xFFD64545),
    ok = Color(0xFF0D8A70),
    isDark = false
)
