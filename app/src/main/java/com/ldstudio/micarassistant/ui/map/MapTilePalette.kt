package com.ldstudio.micarassistant.ui.map

/**
 * 深色地图瓦片配色：把高德公开亮色瓦片逐像素重着色为「小米汽车」风格的深色地图
 * （近黑中性底色、蓝灰道路、深蓝水域、暗绿绿地、浅灰注记）。
 * 不依赖 Android 框架，便于单元测试。
 */
object MapTilePalette {
    /** 中性/暖灰像素按亮度分段的默认映射（亮度越高越接近底色，暗色文字/图标反相提亮） */
    private val STOPS_L = intArrayOf(0, 60, 80, 100, 123, 150, 170, 200, 225, 240, 252, 255)
    private val STOPS_R = intArrayOf(245, 220, 198, 178, 150, 128, 104, 56, 36, 26, 16, 16)
    private val STOPS_G = intArrayOf(248, 226, 205, 186, 158, 136, 112, 64, 44, 32, 20, 20)
    private val STOPS_B = intArrayOf(250, 232, 213, 196, 168, 146, 123, 74, 54, 40, 25, 25)

    /** 预计算 0..255 亮度查找表，避免逐像素重复插值 */
    private val LUT_R = IntArray(256) { r -> interp(r.toFloat(), STOPS_L, STOPS_R) }
    private val LUT_G = IntArray(256) { r -> interp(r.toFloat(), STOPS_L, STOPS_G) }
    private val LUT_B = IntArray(256) { r -> interp(r.toFloat(), STOPS_L, STOPS_B) }

    private fun interp(x: Float, xs: IntArray, ys: IntArray): Int {
        if (x <= xs[0]) return ys[0]
        if (x >= xs[xs.size - 1]) return ys[ys.size - 1]
        var i = 1
        while (i < xs.size && x > xs[i]) i++
        val x0 = xs[i - 1]
        val x1 = xs[i]
        val y0 = ys[i - 1]
        val y1 = ys[i]
        val t = (x - x0) / (x1 - x0)
        return (y0 + (y1 - y0) * t + 0.5f).toInt()
    }

    /** 将单个 ARGB 像素重着色为深色地图配色；透明像素原样返回 */
    fun recolor(argb: Int): Int {
        val a = argb ushr 24 and 0xFF
        if (a == 0) return argb
        val r = argb ushr 16 and 0xFF
        val g = argb ushr 8 and 0xFF
        val b = argb and 0xFF
        val mx = maxOf(r, g, b)
        val mn = minOf(r, g, b)
        val diff = mx - mn
        val lum = 0.299f * r + 0.587f * g + 0.114f * b

        // 1. 纯白 = 道路：映射为比底色更亮的蓝灰，形成小米地图式的浅色路网
        if (diff <= 5 && lum >= 246f) return pack(a, 59, 71, 87)
        // 2. 高速/快速路（暖黄橙填充）：同样并入蓝灰道路，避免反色后发红
        if (r >= 195 && r > g && r - b > 25 && g >= 140) return pack(a, 70, 82, 99)
        // 3. 水域（浅蓝）：按亮度映射为深蓝，不再偏紫
        if (b - r > 18 && b - g > 2 && b >= 150) {
            val wl = ((lum - 140f) / 120f).coerceIn(0f, 1f)
            return pack(
                a,
                (18 + wl * 14f).toInt(),
                (52 + wl * 22f).toInt(),
                (94 + wl * 32f).toInt()
            )
        }
        // 4. 蓝色 POI / 轨道图标：保持为醒目蓝色
        if (b - r > 40 && b - g > 30 && lum < 175f) return pack(a, 62, 124, 230)
        // 5. 绿地与绿色 POI / 公园注记
        if (g - r > 10 && g - b > 10) {
            return when {
                lum >= 160f -> pack(a, 20, 42, 30)   // 绿地填充：暗绿
                lum < 115f -> pack(a, 58, 175, 112)  // 绿色 POI 点：提亮
                else -> pack(a, 130, 155, 140)       // 公园注记文字：柔和的灰绿
            }
        }
        // 6. 红色 POI / 地铁线：压低饱和度的暗红
        if (r - g > 30 && r - b > 30 && g - b < 25) return pack(a, 182, 98, 98)

        // 7. 其余中性/暖灰像素（底色、建筑、文字、图标）按亮度分段反相
        val li = lum.toInt().coerceIn(0, 255)
        return pack(a, LUT_R[li], LUT_G[li], LUT_B[li])
    }

    private fun pack(a: Int, r: Int, g: Int, b: Int): Int =
        (a shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
}
