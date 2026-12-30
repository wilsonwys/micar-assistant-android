package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.AppIconManager
import com.ldstudio.micarassistant.data.settings.SettingsBackup
import com.ldstudio.micarassistant.data.settings.UserSettings
import com.ldstudio.micarassistant.domain.LayoutConfig
import com.ldstudio.micarassistant.domain.LayoutOps
import com.ldstudio.micarassistant.domain.TariffConfig
import com.ldstudio.micarassistant.domain.TariffSlot
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsBackupTest {
    @Test
    fun roundTripRestoresAllUserSettings() {
        var customLayout = LayoutOps.addCustomModule(LayoutConfig.default(), "我的面板", "star", "custom_bak")
        customLayout = LayoutOps.addCard(customLayout, "custom_bak", "custom_bak_g1", "dash.battery", "c1")
        customLayout = LayoutOps.setModuleVisible(customLayout, "trips", false)
        customLayout = LayoutOps.moveModule(customLayout, "charging", -1)
        val original = UserSettings(
            theme = "dark",
            mapEnabled = false,
            mapProvider = "amap",
            amapKey = "amap-test-key",
            amapPrivacyAgreed = true,
            replayEnabled = false,
            autoSyncEnabled = false,
            syncIntervalMinutes = 180,
            realtimeEnabled = false,
            realtimeIntervalSeconds = 5,
            notifyEnabled = true,
            notifyLock = false,
            notifyDoor = true,
            notifyWindow = false,
            notifyTire = true,
            keepAliveEnabled = true,
            selectedVid = "vid-123",
            loginDeviceId = "device-1",
            loginEui = "eui-1",
            lastLoginDeviceId = "device-1",
            privacyMode = true,
            tariff = TariffConfig(
                slow = listOf(TariffSlot(480, 1320, 0.6153), TariffSlot(1320, 480, 0.3353)),
                dc = listOf(TariffSlot(0, 1440, 1.0))
            ),
            actualFees = mapOf("cid_1" to 12.34, "cid_2" to 56.78),
            appIcon = AppIconManager.OLD,
            layout = customLayout
        )
        val root = buildJsonObject { put(SettingsBackup.KEY, SettingsBackup.encode(original)) }
        assertEquals(original, SettingsBackup.decode(root, UserSettings()))
    }

    @Test
    fun legacyOrWebBackupWithoutSettingsKeepsLocalSettings() {
        val root = Json.parseToJsonElement("""{"records":[],"exportedAt":"2026-01-01T00:00:00Z"}""").jsonObject
        assertNull(SettingsBackup.decode(root, UserSettings()))
        val malformed = Json.parseToJsonElement("""{"settings":[]}""").jsonObject
        assertNull(SettingsBackup.decode(malformed, UserSettings()))
    }

    @Test
    fun invalidFieldsFallBackToLocalValues() {
        val fallback = UserSettings(
            theme = "light",
            mapEnabled = true,
            mapProvider = "tiles",
            syncIntervalMinutes = 60,
            appIcon = AppIconManager.NEW
        )
        val root = Json.parseToJsonElement(
            """{
              "settings": {
                "theme": "neon",
                "mapEnabled": "yes",
                "mapProvider": "unknown",
                "syncIntervalMinutes": -5,
                "realtimeEnabled": "yes",
                "realtimeIntervalSeconds": 0,
                "notifyEnabled": "bad",
                "notifyLock": "bad",
                "notifyDoor": "bad",
                "notifyWindow": "bad",
                "notifyTire": "bad",
                "keepAliveEnabled": "bad",
                "tariff": [],
                "actualFees": "bad",
                "appIcon": "custom",
                "layout": "bad"
              }
            }"""
        ).jsonObject
        val decoded = SettingsBackup.decode(root, fallback)!!
        assertEquals("light", decoded.theme)
        assertEquals(true, decoded.mapEnabled)
        assertEquals("tiles", decoded.mapProvider)
        assertEquals(60L, decoded.syncIntervalMinutes)
        assertEquals(fallback.realtimeEnabled, decoded.realtimeEnabled)
        assertEquals(fallback.realtimeIntervalSeconds, decoded.realtimeIntervalSeconds)
        assertEquals(fallback.notifyEnabled, decoded.notifyEnabled)
        assertEquals(fallback.notifyLock, decoded.notifyLock)
        assertEquals(fallback.keepAliveEnabled, decoded.keepAliveEnabled)
        assertEquals(fallback.tariff, decoded.tariff)
        assertEquals(fallback.actualFees, decoded.actualFees)
        assertEquals(AppIconManager.NEW, decoded.appIcon)
        assertEquals(fallback.layout, decoded.layout)
    }

    @Test
    fun explicitEmptyTariffAndFeesArePreserved() {
        val original = UserSettings(
            tariff = TariffConfig(emptyList(), emptyList()),
            actualFees = emptyMap()
        )
        val root = buildJsonObject { put(SettingsBackup.KEY, SettingsBackup.encode(original)) }
        val decoded = SettingsBackup.decode(root, UserSettings())!!
        assertEquals(emptyList<TariffSlot>(), decoded.tariff.slow)
        assertEquals(emptyList<TariffSlot>(), decoded.tariff.dc)
        assertEquals(emptyMap<String, Double>(), decoded.actualFees)
    }
}
