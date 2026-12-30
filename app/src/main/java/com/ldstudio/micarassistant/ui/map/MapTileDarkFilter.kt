package com.ldstudio.micarassistant.ui.map

import android.graphics.Bitmap

/** 将高德亮色瓦片位图按深色地图配色原地重着色（仅在瓦片解码线程调用） */
object MapTileDarkFilter {
    /** 返回重着色后的位图；原图不可变时自动复制一份可变位图 */
    fun applyTo(source: Bitmap): Bitmap {
        val bitmap = if (source.isMutable) source else {
            source.copy(Bitmap.Config.ARGB_8888, true) ?: return source
        }
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return bitmap
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val p = pixels[i]
            if ((p ushr 24) != 0) pixels[i] = MapTilePalette.recolor(p)
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
        return bitmap
    }
}
