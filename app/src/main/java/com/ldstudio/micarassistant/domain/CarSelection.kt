package com.ldstudio.micarassistant.domain

/** 车辆列表里用于选择同步目标的一辆车（纯数据，供单测与同步引擎共用） */
data class CarOption(
    val vid: String,
    val currentCar: Boolean = false,
    val defaultCar: Boolean = false
)

/**
 * 多车同步目标选择：
 * 1. 用户显式切换过的车（[selectedVid]，仍绑定在账号下）；
 * 2. 账号当前车（currentCar）；
 * 3. 默认车（defaultCarMark）；
 * 4. 上次同步的车（游标里的 vid，仍绑定）；
 * 5. 列表第一辆。
 */
object CarSelection {
    fun choose(cars: List<CarOption>, selectedVid: String = "", cursorVid: String = ""): String {
        if (cars.isEmpty()) return ""
        val vids = cars.map { it.vid }.toSet()
        return selectedVid.takeIf { it.isNotBlank() && it in vids }
            ?: cars.firstOrNull { it.currentCar }?.vid
            ?: cars.firstOrNull { it.defaultCar }?.vid
            ?: cursorVid.takeIf { it.isNotBlank() && it in vids }
            ?: cars.first().vid
    }
}
