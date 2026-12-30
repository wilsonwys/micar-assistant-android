package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.ui.map.MapTilePalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapTilePaletteTest {

    private fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private fun red(p: Int) = p ushr 16 and 0xFF
    private fun green(p: Int) = p ushr 8 and 0xFF
    private fun blue(p: Int) = p and 0xFF

    @Test
    fun landBecomesNeutralNearBlack() {
        val out = MapTilePalette.recolor(rgb(252, 249, 242))
        val r = red(out); val g = green(out); val b = blue(out)
        assertTrue("底色应足够暗: $r,$g,$b", r < 40 && g < 40 && b < 45)
        // 中性偏冷但不偏紫：蓝与红差距不超过 15，且蓝不高于红过多
        assertTrue("底色不应偏紫: $r,$g,$b", b - r <= 15 && r <= g + 2)
    }

    @Test
    fun roadIsLighterThanLandAndBlueGray() {
        val land = MapTilePalette.recolor(rgb(252, 249, 242))
        val road = MapTilePalette.recolor(rgb(254, 254, 254))
        assertTrue("道路应比底色更亮", blue(road) > blue(land) + 30)
        assertTrue("道路应为蓝灰", blue(road) > green(road) && green(road) > red(road))
    }

    @Test
    fun highwayStaysRoadColoredInsteadOfRed() {
        val out = MapTilePalette.recolor(rgb(255, 163, 92))
        assertTrue("高速不应反色成红色", green(out) >= red(out) - 20 && blue(out) > red(out))
        assertTrue("高速应比底色亮", blue(out) > 60)
    }

    @Test
    fun waterBecomesBlueNotPurple() {
        val out = MapTilePalette.recolor(rgb(163, 204, 255))
        val r = red(out); val g = green(out); val b = blue(out)
        assertTrue("水域应为蓝色: $r,$g,$b", b > g && g > r && b - r > 60)
        assertTrue("水域不应偏紫（红不超过绿）: $r,$g,$b", r <= g)
    }

    @Test
    fun parkAndGreenPoiKeepGreen() {
        val park = MapTilePalette.recolor(rgb(200, 228, 157))
        assertTrue("绿地应为暗绿", green(park) > red(park) && green(park) > blue(park))
        assertTrue("绿地应足够暗", green(park) < 70)

        val poi = MapTilePalette.recolor(rgb(29, 119, 14))
        assertTrue("绿色 POI 应保持醒目绿色", green(poi) > 150 && green(poi) > red(poi) + 80)
    }

    @Test
    fun textBecomesLightGray() {
        val out = MapTilePalette.recolor(rgb(79, 80, 83))
        val r = red(out); val g = green(out); val b = blue(out)
        assertTrue("注记文字应提亮: $r,$g,$b", r > 170 && g > 170 && b > 170)
        assertTrue("文字应接近中性灰", b - r <= 20)
    }

    @Test
    fun brownLabelFallsBackToNeutralLightGray() {
        val out = MapTilePalette.recolor(rgb(123, 73, 30))
        assertTrue("棕色注记不应判为红色 POI", green(out) > 150 && blue(out) > 150)
    }

    @Test
    fun redPoiBecomesMutedRed() {
        val out = MapTilePalette.recolor(rgb(228, 120, 120))
        assertEquals(182, red(out))
        assertEquals(98, green(out))
        assertEquals(98, blue(out))
    }

    @Test
    fun transparentPixelIsUntouched() {
        assertEquals(0x00000000, MapTilePalette.recolor(0x00000000))
    }
}
