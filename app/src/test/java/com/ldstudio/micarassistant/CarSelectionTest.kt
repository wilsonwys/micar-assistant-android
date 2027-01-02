package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.domain.CarOption
import com.ldstudio.micarassistant.domain.CarSelection
import org.junit.Assert.assertEquals
import org.junit.Test

class CarSelectionTest {
    private val su7 = CarOption("vid_su7", currentCar = false, defaultCar = false)
    private val n90 = CarOption("vid_n90", currentCar = true, defaultCar = true)

    @Test
    fun picksCurrentCarInsteadOfFirstInList() {
        // 备份场景一：列表第一辆是非当前车（SU7），当前车为 N90 —— 之前取 first() 导致同步错车
        assertEquals("vid_n90", CarSelection.choose(listOf(su7, n90)))
        // 备份场景二：列表第一辆恰好是当前车，默认车是另一辆时仍以当前车为准
        assertEquals(
            "su7max",
            CarSelection.choose(listOf(CarOption("su7max", currentCar = true), CarOption("su7", defaultCar = true)))
        )
    }

    @Test
    fun explicitSelectionWinsWhenStillBound() {
        assertEquals("vid_su7", CarSelection.choose(listOf(su7, n90), selectedVid = "vid_su7"))
    }

    @Test
    fun explicitSelectionIgnoredAfterUnbind() {
        // 用户选中的车已解绑（不在列表里）→ 回退到当前车
        assertEquals("vid_n90", CarSelection.choose(listOf(su7, n90), selectedVid = "vid_removed"))
    }

    @Test
    fun fallsBackToDefaultThenCursorThenFirst() {
        val a = CarOption("a")
        val b = CarOption("b", defaultCar = true)
        assertEquals("b", CarSelection.choose(listOf(a, b)))
        assertEquals("c", CarSelection.choose(listOf(a, CarOption("c")), cursorVid = "c"))
        assertEquals("a", CarSelection.choose(listOf(a, CarOption("c"))))
    }

    @Test
    fun emptyCarListReturnsEmpty() {
        assertEquals("", CarSelection.choose(emptyList(), "anything"))
    }
}
