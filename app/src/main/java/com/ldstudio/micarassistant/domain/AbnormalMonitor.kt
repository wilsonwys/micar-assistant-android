package com.ldstudio.micarassistant.domain

/** 异常通知分类 */
enum class AlertCategory(val key: String) {
    LOCK("lock"),
    DOOR("door"),
    WINDOW("window"),
    TIRE("tire")
}

data class AlertSettings(
    val masterEnabled: Boolean = true,
    val lock: Boolean = true,
    val door: Boolean = true,
    val window: Boolean = true,
    val tire: Boolean = true,
    /** 系统通知权限是否可用；不可用时只累计持续时间，不标记已提醒，授权后可立即补发 */
    val canPost: Boolean = true
) {
    fun allows(category: AlertCategory): Boolean {
        if (!masterEnabled || !canPost) return false
        return when (category) {
            AlertCategory.LOCK -> lock
            AlertCategory.DOOR -> door
            AlertCategory.WINDOW -> window
            AlertCategory.TIRE -> tire
        }
    }
}

data class VehicleAlert(
    val category: AlertCategory,
    val title: String,
    val message: String
)

data class AlertUpdate(
    val toNotify: List<VehicleAlert> = emptyList(),
    val toCancel: List<AlertCategory> = emptyList()
)

/**
 * 车辆异常状态监测（纯逻辑，便于单测）：
 * - 未锁车 / 车窗未关：驻车状态下持续 5 分钟；
 * - 车门/舱盖未关（前备箱、后备箱）：持续 3 分钟；
 * - 胎压异常（低于 230 kPa）：持续 10 秒后提醒；
 * - 同一异常只在首次达到阈值时提醒一次，状态恢复后取消通知并重置；关闭总开关或分类开关不提醒。
 */
class AbnormalMonitor(
    private val lockDelayMs: Long = 5 * 60_000L,
    private val doorDelayMs: Long = 3 * 60_000L,
    private val windowDelayMs: Long = 5 * 60_000L,
    private val tireDelayMs: Long = 10_000L
) {
    private data class Active(val firstSeen: Long, val alerted: Boolean)

    private val active = LinkedHashMap<AlertCategory, Active>()

    fun update(status: StatusInfo, now: Long, settings: AlertSettings): AlertUpdate {
        if (!settings.masterEnabled) {
            val cancel = active.filterValues { it.alerted }.keys.toList()
            active.clear()
            return AlertUpdate(toCancel = cancel)
        }
        if (!settings.canPost) {
            // 无通知权限：撤销已显示的通知但保留首次异常时间，授权恢复后若仍超阈值可立即补发
            val cancel = active.filterValues { it.alerted }.keys.toList()
            for ((category, value) in active.entries.toList()) {
                active[category] = value.copy(alerted = false)
            }
            return AlertUpdate(toCancel = cancel)
        }
        val conditions = buildConditions(status)
        val notify = mutableListOf<VehicleAlert>()
        val cancel = mutableListOf<AlertCategory>()
        for (category in AlertCategory.values()) {
            val condition = conditions[category]
            if (condition == null) {
                val prev = active.remove(category)
                if (prev?.alerted == true) cancel.add(category)
                continue
            }
            val current = active[category]
            if (!settings.allows(category)) {
                // 分类开关关闭：撤销已发通知，保留首次异常时间
                if (current?.alerted == true) {
                    cancel.add(category)
                    active[category] = current.copy(alerted = false)
                }
                continue
            }
            val (delayMs, alert) = condition
            if (current == null) {
                active[category] = Active(firstSeen = now, alerted = false)
                if (delayMs <= 0L) {
                    active[category] = Active(firstSeen = now, alerted = true)
                    notify.add(alert)
                }
            } else if (!current.alerted && now - current.firstSeen >= delayMs) {
                active[category] = current.copy(alerted = true)
                notify.add(alert)
            }
        }
        return AlertUpdate(toNotify = notify, toCancel = cancel)
    }

    fun reset() {
        active.clear()
    }

    private fun buildConditions(status: StatusInfo): Map<AlertCategory, Pair<Long, VehicleAlert>> {
        if (!status.hasData) return emptyMap()
        val speed = status.speed ?: 0.0
        val parked = speed < 1.0 && status.gear != 3
        val out = LinkedHashMap<AlertCategory, Pair<Long, VehicleAlert>>()

        if (parked && status.lock == 1) {
            out[AlertCategory.LOCK] = lockDelayMs to VehicleAlert(
                category = AlertCategory.LOCK,
                title = "车辆未锁车",
                message = "车辆已解锁超过 5 分钟，请确认是否已锁车"
            )
        }

        val openDoors = buildList {
            if (status.frunk == 1) add("前备箱")
            if (status.trunk == 1) add("后备箱")
        }
        if (openDoors.isNotEmpty()) {
            out[AlertCategory.DOOR] = doorDelayMs to VehicleAlert(
                category = AlertCategory.DOOR,
                title = "车门/舱盖未关",
                message = "${openDoors.joinToString("、")}已打开超过 3 分钟，请检查是否关好"
            )
        }

        val openWindows = buildList {
            val items = listOf(
                "主驾" to status.windowFl,
                "副驾" to status.windowFr,
                "左后" to status.windowRl,
                "右后" to status.windowRr
            )
            for ((name, value) in items) {
                if (value != null && value > 0.0) {
                    add("$name ${StatusCalculator.windowText(value).removePrefix("已打开 ")}")
                }
            }
        }
        if (parked && openWindows.isNotEmpty()) {
            out[AlertCategory.WINDOW] = windowDelayMs to VehicleAlert(
                category = AlertCategory.WINDOW,
                title = "车窗未关",
                message = "车窗未关超过 5 分钟：${openWindows.joinToString("、")}"
            )
        }

        val lowTires = buildList {
            val items = listOf(
                "主驾" to status.tireFl,
                "副驾" to status.tireFr,
                "左后" to status.tireRl,
                "右后" to status.tireRr
            )
            for ((name, value) in items) {
                if (StatusCalculator.tireWarn(value)) add("$name ${value} kPa")
            }
        }
        if (lowTires.isNotEmpty()) {
            out[AlertCategory.TIRE] = tireDelayMs to VehicleAlert(
                category = AlertCategory.TIRE,
                title = "胎压异常",
                message = "胎压低于 230 kPa：${lowTires.joinToString("、")}"
            )
        }
        return out
    }
}
