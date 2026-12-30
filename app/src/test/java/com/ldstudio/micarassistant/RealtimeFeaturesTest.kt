package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.domain.AbnormalMonitor
import com.ldstudio.micarassistant.domain.AlertCategory
import com.ldstudio.micarassistant.domain.AlertSettings
import com.ldstudio.micarassistant.domain.RealtimePolicy
import com.ldstudio.micarassistant.domain.StatusInfo
import com.ldstudio.micarassistant.domain.StatusMerge
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RealtimeFeaturesTest {
    @Test
    fun intervalsAreClampedToSupportedRanges() {
        assertEquals(1L, RealtimePolicy.normalizeIntervalSeconds(0))
        assertEquals(1L, RealtimePolicy.normalizeIntervalSeconds(-10))
        assertEquals(1L, RealtimePolicy.normalizeIntervalSeconds(1))
        assertEquals(60L, RealtimePolicy.normalizeIntervalSeconds(60))
        assertEquals(3600L, RealtimePolicy.normalizeIntervalSeconds(99999))
        assertEquals(15L, RealtimePolicy.normalizeSyncIntervalMinutes(1))
        assertEquals(60L, RealtimePolicy.normalizeSyncIntervalMinutes(60))
        assertEquals(1440L, RealtimePolicy.normalizeSyncIntervalMinutes(5000))
    }

    @Test
    fun backgroundPollingUsesMaxOfSettingAnd60Seconds() {
        // 前台保持设置值（含归一化）
        assertEquals(1L, RealtimePolicy.effectiveIntervalSeconds(1L, false))
        assertEquals(30L, RealtimePolicy.effectiveIntervalSeconds(30L, false))
        assertEquals(60L, RealtimePolicy.effectiveIntervalSeconds(60L, false))
        assertEquals(300L, RealtimePolicy.effectiveIntervalSeconds(300L, false))
        assertEquals(1L, RealtimePolicy.effectiveIntervalSeconds(0L, false))

        // 后台取设置值与 60 秒的较大值
        assertEquals(RealtimePolicy.BACKGROUND_MIN_INTERVAL_SECONDS, RealtimePolicy.effectiveIntervalSeconds(1L, true))
        assertEquals(60L, RealtimePolicy.effectiveIntervalSeconds(30L, true))
        assertEquals(60L, RealtimePolicy.effectiveIntervalSeconds(60L, true))
        assertEquals(300L, RealtimePolicy.effectiveIntervalSeconds(300L, true))
        assertEquals(3600L, RealtimePolicy.effectiveIntervalSeconds(99999L, true))
    }

    @Test
    fun gearAndChargePortChangesTriggerLinkage() {
        val d = StatusInfo(gear = 3, chargePort = 1, hasData = true)
        val p = StatusInfo(gear = 0, chargePort = 2, hasData = true)
        assertTrue(RealtimePolicy.shouldRefreshTrips(d, p))
        assertFalse(RealtimePolicy.shouldRefreshTrips(p, d))
        assertFalse(RealtimePolicy.shouldRefreshTrips(null, p))
        assertTrue(RealtimePolicy.shouldRefreshCharges(d, p))
        assertFalse(RealtimePolicy.shouldRefreshCharges(p, d))
        // 普通行驶中状态变化不触发
        assertFalse(RealtimePolicy.shouldRefreshTrips(StatusInfo(gear = 3), StatusInfo(gear = 3)))
    }

    @Test
    fun statusMergeKeepsLowFrequencyIids() {
        val previous = Json.parseToJsonElement(
            """{"iids":[
                {"iid":"4.4.1","value":"80","timestamp":100},
                {"iid":"7.1.1","value":"1","timestamp":90},
                {"iid":"10.1.1","value":"2","timestamp":90}
            ]}"""
        ).jsonObject
        val update = Json.parseToJsonElement(
            """{"iids":[
                {"iid":"4.4.1","value":"79","timestamp":200},
                {"iid":"13.3.1","value":"0","timestamp":200}
            ]}"""
        ).jsonObject
        val merged = StatusMerge.merge(previous, update)
        val items = merged["iids"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("4.4.1", "7.1.1", "10.1.1", "13.3.1"), items.map { it["iid"]!!.jsonPrimitive.content })
        val battery = items.first { it["iid"]!!.jsonPrimitive.content == "4.4.1" }
        assertEquals("79", battery["value"]!!.jsonPrimitive.content)
        assertEquals("200", battery["timestamp"]!!.jsonPrimitive.content)
        // 旧记录中未出现在本次请求里的字段原样保留
        val ac = items.first { it["iid"]!!.jsonPrimitive.content == "7.1.1" }
        assertEquals("1", ac["value"]!!.jsonPrimitive.content)
        // 没有旧记录时直接返回更新内容
        val fresh = StatusMerge.merge(null, update)
        assertEquals(2, fresh["iids"]!!.jsonArray.size)
    }

    @Test
    fun abnormalMonitorWaitsForThresholdAndCancelsOnResolve() {
        val monitor = AbnormalMonitor()
        val settings = AlertSettings()
        val t0 = 1_000_000L
        val unlocked = StatusInfo(lock = 1, speed = 0.0, gear = 0, hasData = true)
        // 首次出现只记录开始时间，不立即提醒
        assertTrue(monitor.update(unlocked, t0, settings).toNotify.isEmpty())
        assertTrue(monitor.update(unlocked, t0 + 60_000L, settings).toNotify.isEmpty())
        // 持续超过 5 分钟后提醒一次
        val first = monitor.update(unlocked, t0 + 5 * 60_000L, settings)
        assertEquals(listOf(AlertCategory.LOCK), first.toNotify.map { it.category })
        assertTrue(first.toNotify.single().message.contains("5 分钟"))
        // 状态持续不重复提醒
        assertTrue(monitor.update(unlocked, t0 + 6 * 60_000L, settings).toNotify.isEmpty())
        // 恢复锁车后撤销通知
        val locked = unlocked.copy(lock = 2)
        val resolved = monitor.update(locked, t0 + 7 * 60_000L, settings)
        assertEquals(listOf(AlertCategory.LOCK), resolved.toCancel)
        // 再次出现重新计时
        assertTrue(monitor.update(unlocked, t0 + 8 * 60_000L, settings).toNotify.isEmpty())
    }

    @Test
    fun abnormalMonitorHandlesDoorWindowAndTireCategories() {
        val monitor = AbnormalMonitor()
        val t0 = 2_000_000L
        val settings = AlertSettings()
        val door = StatusInfo(frunk = 1, trunk = 1, hasData = true)
        monitor.update(door, t0, settings)
        val doorUpdate = monitor.update(door, t0 + 3 * 60_000L, settings)
        assertEquals(listOf(AlertCategory.DOOR), doorUpdate.toNotify.map { it.category })
        assertTrue(doorUpdate.toNotify.single().message.contains("前备箱"))
        assertTrue(doorUpdate.toNotify.single().message.contains("后备箱"))

        val window = StatusInfo(windowFl = 30.0, windowRr = 10.0, hasData = true)
        monitor.update(window, t0, settings)
        val windowUpdate = monitor.update(window, t0 + 5 * 60_000L, settings)
        assertEquals(listOf(AlertCategory.WINDOW), windowUpdate.toNotify.map { it.category })
        assertTrue(windowUpdate.toNotify.single().message.contains("主驾"))

        val tire = StatusInfo(tireFl = 200, tireRr = 250, hasData = true)
        monitor.update(tire, t0, settings)
        assertTrue(monitor.update(tire, t0 + 5_000L, settings).toNotify.isEmpty())
        val tireUpdate = monitor.update(tire, t0 + 10_000L, settings)
        assertEquals(listOf(AlertCategory.TIRE), tireUpdate.toNotify.map { it.category })
        assertTrue(tireUpdate.toNotify.single().message.contains("200 kPa"))
        assertFalse(tireUpdate.toNotify.single().message.contains("250"))
    }

    @Test
    fun abnormalMonitorRespectsSwitchesAndMissingPermission() {
        val monitor = AbnormalMonitor()
        val t0 = 3_000_000L
        val tire = StatusInfo(tireFl = 200, hasData = true)
        // 分类关闭时不提醒
        val disabled = AlertSettings(tire = false)
        monitor.update(tire, t0, disabled)
        assertTrue(monitor.update(tire, t0 + 60_000L, disabled).toNotify.isEmpty())
        // 开启分类后重新开始计时，持续超过阈值才提醒
        val enabled = AlertSettings(tire = true)
        assertTrue(monitor.update(tire, t0 + 61_000L, enabled).toNotify.isEmpty())
        assertEquals(
            listOf(AlertCategory.TIRE),
            monitor.update(tire, t0 + 71_000L, enabled).toNotify.map { it.category }
        )
        // 权限不可用时撤销已发通知但保留首次异常时间
        val noPerm = AlertSettings(canPost = false)
        val revoked = monitor.update(tire, t0 + 72_000L, noPerm)
        assertEquals(listOf(AlertCategory.TIRE), revoked.toCancel)
        assertTrue(monitor.update(tire, t0 + 73_000L, noPerm).toNotify.isEmpty())
        // 授权恢复后因异常仍持续且已超阈值，立即补发提醒
        assertEquals(
            listOf(AlertCategory.TIRE),
            monitor.update(tire, t0 + 74_000L, enabled).toNotify.map { it.category }
        )
        // 总开关关闭撤销全部
        val off = monitor.update(tire, t0 + 75_000L, AlertSettings(masterEnabled = false))
        assertEquals(listOf(AlertCategory.TIRE), off.toCancel)
    }
}
