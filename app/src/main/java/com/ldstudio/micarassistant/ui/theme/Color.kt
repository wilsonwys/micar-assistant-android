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

val DarkMicarColors = MicarColors(
    bg = Color(0xFF0B1016),
    surface = Color(0xFF131A22),
    surface2 = Color(0xFF1B2430),
    surface3 = Color(0xFF24303D),
    border = Color(0xFF293542),
    borderSoft = Color(0xFF1F2934),
    text = Color(0xFFE9EFF5),
    text2 = Color(0xFFB9C6D3),
    muted = Color(0xFF7F90A2),
    accent = Color(0xFF3ECFAF),
    accentStrong = Color(0xFF2AB896),
    accentSoft = Color(0x1F3ECFAF),
    accentInk = Color(0xFF03231C),
    data = Color(0xFFFF8A3D),
    dataSoft = Color(0x21FF8A3D),
    track = Color(0xFFFF6700),
    start = Color(0xFF2F7CF6),
    end = Color(0xFFE5484D),
    warn = Color(0xFFF5B454),
    danger = Color(0xFFF07178),
    ok = Color(0xFF3ECFAF),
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
