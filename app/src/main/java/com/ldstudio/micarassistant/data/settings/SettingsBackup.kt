package com.ldstudio.micarassistant.data.settings

import com.ldstudio.micarassistant.core.AppIconManager
import com.ldstudio.micarassistant.domain.ChargeFeeCodec
import com.ldstudio.micarassistant.domain.LayoutCodec
import com.ldstudio.micarassistant.domain.RealtimePolicy
import com.ldstudio.micarassistant.domain.TariffCodec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * 用户设置与备份 JSON 的编解码。
 *
 * 备份中的 settings 节点覆盖全部本地用户设置：外观、地图、同步、车辆选择、
 * 隐私模式、分时电价、单条充电实际电费、应用图标、自定义布局与登录设备配置。
 * 登录凭据始终仅保存在本机 Keystore，不进入备份。
 */
object SettingsBackup {
    const val KEY = "settings"
    private val THEMES = setOf("system", "light", "dark")
    private val MAP_PROVIDERS = setOf("tiles", "amap")

    fun encode(s: UserSettings): JsonObject = buildJsonObject {
        put("theme", s.theme)
        put("mapEnabled", s.mapEnabled)
        put("mapProvider", s.mapProvider)
        put("amapKey", s.amapKey)
        put("amapPrivacyAgreed", s.amapPrivacyAgreed)
        put("replayEnabled", s.replayEnabled)
        put("autoSyncEnabled", s.autoSyncEnabled)
        put("syncIntervalMinutes", s.syncIntervalMinutes)
        put("realtimeEnabled", s.realtimeEnabled)
        put("realtimeIntervalSeconds", s.realtimeIntervalSeconds)
        put("notifyEnabled", s.notifyEnabled)
        put("notifyLock", s.notifyLock)
        put("notifyDoor", s.notifyDoor)
        put("notifyWindow", s.notifyWindow)
        put("notifyTire", s.notifyTire)
        put("keepAliveEnabled", s.keepAliveEnabled)
        put("selectedVid", s.selectedVid)
        put("loginDeviceId", s.loginDeviceId)
        put("loginEui", s.loginEui)
        put("lastLoginDeviceId", s.lastLoginDeviceId)
        put("privacyMode", s.privacyMode)
        put("tariff", Json.parseToJsonElement(TariffCodec.encode(s.tariff)))
        put("actualFees", Json.parseToJsonElement(ChargeFeeCodec.encode(s.actualFees).ifBlank { "{}" }))
        put("appIcon", AppIconManager.normalize(s.appIcon))
        put("layout", Json.parseToJsonElement(LayoutCodec.encode(s.layout)))
    }

    /** 从备份根对象恢复设置；旧版或网页版备份没有 settings 节点时返回 null，不改动本地设置 */
    fun decode(root: JsonObject, fallback: UserSettings): UserSettings? {
        val o = root[KEY] as? JsonObject ?: return null
        val tariff = (o["tariff"] as? JsonObject)?.let {
            runCatching { TariffCodec.decode(it.toString()) }.getOrNull()
        } ?: fallback.tariff
        val fees = (o["actualFees"] as? JsonObject)?.let {
            runCatching { ChargeFeeCodec.decode(it.toString()) }.getOrNull()
        } ?: fallback.actualFees
        val layout = (o["layout"] as? JsonObject)?.let {
            LayoutCodec.decodeOrNull(it.toString())
        } ?: fallback.layout
        return fallback.copy(
            theme = o.string("theme")?.takeIf { it in THEMES } ?: fallback.theme,
            mapEnabled = o.bool("mapEnabled") ?: fallback.mapEnabled,
            mapProvider = o.string("mapProvider")?.takeIf { it in MAP_PROVIDERS } ?: fallback.mapProvider,
            amapKey = o.string("amapKey") ?: fallback.amapKey,
            amapPrivacyAgreed = o.bool("amapPrivacyAgreed") ?: fallback.amapPrivacyAgreed,
            replayEnabled = o.bool("replayEnabled") ?: fallback.replayEnabled,
            autoSyncEnabled = o.bool("autoSyncEnabled") ?: fallback.autoSyncEnabled,
            syncIntervalMinutes = o.long("syncIntervalMinutes")?.takeIf { it > 0 }
                ?.let { RealtimePolicy.normalizeSyncIntervalMinutes(it) } ?: fallback.syncIntervalMinutes,
            realtimeEnabled = o.bool("realtimeEnabled") ?: fallback.realtimeEnabled,
            realtimeIntervalSeconds = o.long("realtimeIntervalSeconds")?.takeIf { it > 0 }
                ?.let { RealtimePolicy.normalizeIntervalSeconds(it) } ?: fallback.realtimeIntervalSeconds,
            notifyEnabled = o.bool("notifyEnabled") ?: fallback.notifyEnabled,
            notifyLock = o.bool("notifyLock") ?: fallback.notifyLock,
            notifyDoor = o.bool("notifyDoor") ?: fallback.notifyDoor,
            notifyWindow = o.bool("notifyWindow") ?: fallback.notifyWindow,
            notifyTire = o.bool("notifyTire") ?: fallback.notifyTire,
            keepAliveEnabled = o.bool("keepAliveEnabled") ?: fallback.keepAliveEnabled,
            selectedVid = o.string("selectedVid") ?: fallback.selectedVid,
            loginDeviceId = o.string("loginDeviceId") ?: fallback.loginDeviceId,
            loginEui = o.string("loginEui") ?: fallback.loginEui,
            lastLoginDeviceId = o.string("lastLoginDeviceId") ?: fallback.lastLoginDeviceId,
            privacyMode = o.bool("privacyMode") ?: fallback.privacyMode,
            tariff = tariff,
            actualFees = fees,
            appIcon = o.string("appIcon")?.let { AppIconManager.normalize(it) } ?: fallback.appIcon,
            layout = layout
        )
    }

    private fun JsonObject.primitive(key: String): JsonPrimitive? {
        val e = this[key] ?: return null
        if (e is JsonNull) return null
        return e as? JsonPrimitive
    }

    private fun JsonObject.string(key: String): String? = primitive(key)?.content

    private fun JsonObject.bool(key: String): Boolean? = primitive(key)?.booleanOrNull

    private fun JsonObject.long(key: String): Long? {
        val p = primitive(key) ?: return null
        return p.longOrNull ?: p.doubleOrNull?.toLong() ?: p.content.toLongOrNull()
    }
}
