package com.ldstudio.micarassistant.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ldstudio.micarassistant.core.AppIconManager
import com.ldstudio.micarassistant.domain.ChargeFeeCodec
import com.ldstudio.micarassistant.domain.LayoutCodec
import com.ldstudio.micarassistant.domain.LayoutConfig
import com.ldstudio.micarassistant.domain.RealtimePolicy
import com.ldstudio.micarassistant.domain.TariffCodec
import com.ldstudio.micarassistant.domain.TariffConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

private val Context.micarDataStore: DataStore<Preferences> by preferencesDataStore(name = "micar_settings")

data class UserSettings(
    val theme: String = "system", // system / light / dark
    val mapEnabled: Boolean = true,
    val mapProvider: String = "tiles", // tiles / amap
    val amapKey: String = "",
    val amapPrivacyAgreed: Boolean = false,
    val replayEnabled: Boolean = true,
    val autoSyncEnabled: Boolean = true,
    val syncIntervalMinutes: Long = 60,
    /** 实时状态轮询：一次请求全部车况 iid，周期可低至 1 秒 */
    val realtimeEnabled: Boolean = true,
    val realtimeIntervalSeconds: Long = 60,
    /** 车辆异常通知：总开关与分类开关 */
    val notifyEnabled: Boolean = true,
    val notifyLock: Boolean = true,
    val notifyDoor: Boolean = true,
    val notifyWindow: Boolean = true,
    val notifyTire: Boolean = true,
    /** 后台保活前台服务开关 */
    val keepAliveEnabled: Boolean = false,
    val selectedVid: String = "",
    /** 显式指定/手动配置的登录设备号：空 = 复用上次设备号（首次才自动生成） */
    val loginDeviceId: String = "",
    /** 非扫码手动配置的 EUI：空 = 不发送 EUI */
    val loginEui: String = "",
    /** 最近一次实际使用的设备号：即使清除手动配置也保留，保证扫码不再随机换号 */
    val lastLoginDeviceId: String = "",
    /** 隐私模式：仅在界面显示层脱敏车牌、地址等信息，不改变本地数据与导出备份 */
    val privacyMode: Boolean = false,
    /** 分时电价配置：慢充 / 快充分别设置时段与电价（元/kWh，支持 4 位小数）；未配置时使用默认电价 */
    val tariff: TariffConfig = TariffConfig.default(),
    /** 单条充电记录的实际电费（key 见 ChargeCostCalculator.keyOf，value 为元） */
    val actualFees: Map<String, Double> = emptyMap(),
    /** 应用图标：new（图标1）/ old（图标2） */
    val appIcon: String = AppIconManager.NEW,
    /** 自定义布局：底栏模块、卡片组与卡片配置 */
    val layout: LayoutConfig = LayoutConfig.default()
)

/** 开始扫码时优先用显式配置，其次上次实际设备号，最后旧凭据（升级兼容）；全空才由客户端随机生成 */
internal fun pickPreferredDeviceId(
    configured: String,
    lastUsed: String,
    credential: String
): String = listOf(configured, lastUsed, credential)
    .firstOrNull { it.trim().isNotBlank() }
    ?.trim()
    .orEmpty()

/** 留空/点「沿用上次设备」时优先复用上次实际设备号，不改动显式配置 */
internal fun pickLastUsedDeviceId(
    configured: String,
    lastUsed: String,
    credential: String
): String = listOf(lastUsed, configured, credential)
    .firstOrNull { it.trim().isNotBlank() }
    ?.trim()
    .orEmpty()

/** 更新提醒的本地状态：最近检查日期、已忽略版本、已延后到次日的版本与日期 */
data class UpdatePromptState(
    val lastCheckDay: String = "",
    val ignoredVersion: String = "",
    val snoozeVersion: String = "",
    val snoozeDay: String = ""
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val theme = stringPreferencesKey("theme")
        val mapEnabled = booleanPreferencesKey("map_enabled")
        val mapProvider = stringPreferencesKey("map_provider")
        val amapKey = stringPreferencesKey("amap_key")
        val amapPrivacyAgreed = booleanPreferencesKey("amap_privacy_agreed")
        val replayEnabled = booleanPreferencesKey("replay_enabled")
        val autoSyncEnabled = booleanPreferencesKey("auto_sync_enabled")
        val syncIntervalMinutes = longPreferencesKey("sync_interval_minutes")
        val realtimeEnabled = booleanPreferencesKey("realtime_enabled")
        val realtimeIntervalSeconds = longPreferencesKey("realtime_interval_seconds")
        val notifyEnabled = booleanPreferencesKey("notify_enabled")
        val notifyLock = booleanPreferencesKey("notify_lock")
        val notifyDoor = booleanPreferencesKey("notify_door")
        val notifyWindow = booleanPreferencesKey("notify_window")
        val notifyTire = booleanPreferencesKey("notify_tire")
        val keepAliveEnabled = booleanPreferencesKey("keep_alive_enabled")
        val selectedVid = stringPreferencesKey("selected_vid")
        val loginDeviceId = stringPreferencesKey("login_device_id")
        val loginEui = stringPreferencesKey("login_eui")
        val lastLoginDeviceId = stringPreferencesKey("last_login_device_id")
        val privacyMode = booleanPreferencesKey("privacy_mode")
        val tariff = stringPreferencesKey("tariff_config")
        val actualFees = stringPreferencesKey("charge_actual_fees")
        val appIcon = stringPreferencesKey("app_icon")
        val layout = stringPreferencesKey("layout_config")
        val updateLastCheckDay = stringPreferencesKey("update_last_check_day")
        val updateIgnoredVersion = stringPreferencesKey("update_ignored_version")
        val updateSnoozeVersion = stringPreferencesKey("update_snooze_version")
        val updateSnoozeDay = stringPreferencesKey("update_snooze_day")
    }

    val settings: Flow<UserSettings> = context.micarDataStore.data.map { p ->
        UserSettings(
            theme = p[Keys.theme] ?: "system",
            mapEnabled = p[Keys.mapEnabled] ?: true,
            mapProvider = p[Keys.mapProvider] ?: "tiles",
            amapKey = p[Keys.amapKey] ?: "",
            amapPrivacyAgreed = p[Keys.amapPrivacyAgreed] ?: false,
            replayEnabled = p[Keys.replayEnabled] ?: true,
            autoSyncEnabled = p[Keys.autoSyncEnabled] ?: true,
            syncIntervalMinutes = RealtimePolicy.normalizeSyncIntervalMinutes(p[Keys.syncIntervalMinutes] ?: 60L),
            realtimeEnabled = p[Keys.realtimeEnabled] ?: true,
            realtimeIntervalSeconds = RealtimePolicy.normalizeIntervalSeconds(p[Keys.realtimeIntervalSeconds] ?: 60L),
            notifyEnabled = p[Keys.notifyEnabled] ?: true,
            notifyLock = p[Keys.notifyLock] ?: true,
            notifyDoor = p[Keys.notifyDoor] ?: true,
            notifyWindow = p[Keys.notifyWindow] ?: true,
            notifyTire = p[Keys.notifyTire] ?: true,
            keepAliveEnabled = p[Keys.keepAliveEnabled] ?: false,
            selectedVid = p[Keys.selectedVid] ?: "",
            loginDeviceId = p[Keys.loginDeviceId] ?: "",
            loginEui = p[Keys.loginEui] ?: "",
            lastLoginDeviceId = p[Keys.lastLoginDeviceId] ?: "",
            privacyMode = p[Keys.privacyMode] ?: false,
            tariff = TariffCodec.decode(p[Keys.tariff]),
            actualFees = ChargeFeeCodec.decode(p[Keys.actualFees]),
            appIcon = AppIconManager.normalize(p[Keys.appIcon]),
            layout = LayoutCodec.decode(p[Keys.layout])
        )
    }

    suspend fun current(): UserSettings = settings.first()

    suspend fun setTheme(value: String) = context.micarDataStore.edit { it[Keys.theme] = value }
    suspend fun setMapEnabled(value: Boolean) = context.micarDataStore.edit { it[Keys.mapEnabled] = value }
    suspend fun setMapProvider(value: String) = context.micarDataStore.edit { it[Keys.mapProvider] = value }
    suspend fun setAmapKey(value: String) = context.micarDataStore.edit { it[Keys.amapKey] = value }
    suspend fun setAmapPrivacyAgreed(value: Boolean) = context.micarDataStore.edit { it[Keys.amapPrivacyAgreed] = value }
    suspend fun setReplayEnabled(value: Boolean) = context.micarDataStore.edit { it[Keys.replayEnabled] = value }
    suspend fun setAutoSyncEnabled(value: Boolean) = context.micarDataStore.edit { it[Keys.autoSyncEnabled] = value }
    suspend fun setSyncIntervalMinutes(value: Long) = context.micarDataStore.edit {
        it[Keys.syncIntervalMinutes] = RealtimePolicy.normalizeSyncIntervalMinutes(value)
    }
    suspend fun setRealtimeEnabled(value: Boolean) = context.micarDataStore.edit { it[Keys.realtimeEnabled] = value }
    suspend fun setRealtimeIntervalSeconds(value: Long) = context.micarDataStore.edit {
        it[Keys.realtimeIntervalSeconds] = RealtimePolicy.normalizeIntervalSeconds(value)
    }
    suspend fun setNotifyEnabled(value: Boolean) = context.micarDataStore.edit { it[Keys.notifyEnabled] = value }
    suspend fun setNotifyLock(value: Boolean) = context.micarDataStore.edit { it[Keys.notifyLock] = value }
    suspend fun setNotifyDoor(value: Boolean) = context.micarDataStore.edit { it[Keys.notifyDoor] = value }
    suspend fun setNotifyWindow(value: Boolean) = context.micarDataStore.edit { it[Keys.notifyWindow] = value }
    suspend fun setNotifyTire(value: Boolean) = context.micarDataStore.edit { it[Keys.notifyTire] = value }
    suspend fun setKeepAliveEnabled(value: Boolean) = context.micarDataStore.edit { it[Keys.keepAliveEnabled] = value }
    suspend fun setSelectedVid(value: String) = context.micarDataStore.edit { it[Keys.selectedVid] = value }
    suspend fun setLoginDeviceId(value: String) = context.micarDataStore.edit { it[Keys.loginDeviceId] = value }
    suspend fun setLoginEui(value: String) = context.micarDataStore.edit { it[Keys.loginEui] = value }
    suspend fun setLoginIdentity(deviceId: String, eui: String) = context.micarDataStore.edit {
        it[Keys.loginDeviceId] = deviceId
        it[Keys.loginEui] = eui
    }
    suspend fun setLastLoginDeviceId(value: String) = context.micarDataStore.edit {
        it[Keys.lastLoginDeviceId] = value
    }
    suspend fun setPrivacyMode(value: Boolean) = context.micarDataStore.edit {
        it[Keys.privacyMode] = value
    }
    suspend fun setTariff(config: TariffConfig) = context.micarDataStore.edit {
        it[Keys.tariff] = TariffCodec.encode(config)
    }
    suspend fun setActualFees(fees: Map<String, Double>) = context.micarDataStore.edit {
        it[Keys.actualFees] = ChargeFeeCodec.encode(fees)
    }
    suspend fun setAppIcon(value: String) = context.micarDataStore.edit {
        it[Keys.appIcon] = AppIconManager.normalize(value)
    }
    suspend fun setLayout(config: LayoutConfig) = context.micarDataStore.edit {
        it[Keys.layout] = LayoutCodec.encode(config)
    }

    suspend fun updatePromptState(): UpdatePromptState {
        val p = context.micarDataStore.data.first()
        return UpdatePromptState(
            lastCheckDay = p[Keys.updateLastCheckDay].orEmpty(),
            ignoredVersion = p[Keys.updateIgnoredVersion].orEmpty(),
            snoozeVersion = p[Keys.updateSnoozeVersion].orEmpty(),
            snoozeDay = p[Keys.updateSnoozeDay].orEmpty()
        )
    }

    suspend fun setUpdateLastCheckDay(day: String) = context.micarDataStore.edit {
        it[Keys.updateLastCheckDay] = day
    }

    suspend fun setUpdateIgnoredVersion(version: String) = context.micarDataStore.edit {
        it[Keys.updateIgnoredVersion] = version
    }

    suspend fun setUpdateSnooze(version: String, day: String) = context.micarDataStore.edit {
        it[Keys.updateSnoozeVersion] = version
        it[Keys.updateSnoozeDay] = day
    }

    /** 导出全部本地用户设置为备份 JSON 的 settings 节点 */
    suspend fun exportBackupJson(): JsonObject = SettingsBackup.encode(current())

    /** 从备份 JSON 文本恢复本地设置；没有 settings 节点或解析失败时返回 false */
    suspend fun importBackupJson(text: String): Boolean {
        val root = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return false
        if (BackupSanitizer.isSanitized(root)) return false
        val next = SettingsBackup.decode(root, current()) ?: return false
        context.micarDataStore.edit { p ->
            p[Keys.theme] = next.theme
            p[Keys.mapEnabled] = next.mapEnabled
            p[Keys.mapProvider] = next.mapProvider
            p[Keys.amapKey] = next.amapKey
            p[Keys.amapPrivacyAgreed] = next.amapPrivacyAgreed
            p[Keys.replayEnabled] = next.replayEnabled
            p[Keys.autoSyncEnabled] = next.autoSyncEnabled
            p[Keys.syncIntervalMinutes] = next.syncIntervalMinutes
            p[Keys.realtimeEnabled] = next.realtimeEnabled
            p[Keys.realtimeIntervalSeconds] = next.realtimeIntervalSeconds
            p[Keys.notifyEnabled] = next.notifyEnabled
            p[Keys.notifyLock] = next.notifyLock
            p[Keys.notifyDoor] = next.notifyDoor
            p[Keys.notifyWindow] = next.notifyWindow
            p[Keys.notifyTire] = next.notifyTire
            p[Keys.keepAliveEnabled] = next.keepAliveEnabled
            p[Keys.selectedVid] = next.selectedVid
            p[Keys.loginDeviceId] = next.loginDeviceId
            p[Keys.loginEui] = next.loginEui
            p[Keys.lastLoginDeviceId] = next.lastLoginDeviceId
            p[Keys.privacyMode] = next.privacyMode
            p[Keys.tariff] = TariffCodec.encode(next.tariff)
            p[Keys.actualFees] = ChargeFeeCodec.encode(next.actualFees)
            p[Keys.appIcon] = AppIconManager.normalize(next.appIcon)
            p[Keys.layout] = LayoutCodec.encode(next.layout)
        }
        return true
    }
}
