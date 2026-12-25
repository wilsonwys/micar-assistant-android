package com.ldstudio.micarassistant.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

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
    val selectedVid: String = "",
    /** 登录设备号：空 = 每次扫码随机生成；非空 = 扫码/续期复用该设备身份（避免挤掉小米汽车 App） */
    val loginDeviceId: String = "",
    /** 非扫码手动配置的 EUI：空 = 不发送 EUI，按原有扫码规则 */
    val loginEui: String = ""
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
        val selectedVid = stringPreferencesKey("selected_vid")
        val loginDeviceId = stringPreferencesKey("login_device_id")
        val loginEui = stringPreferencesKey("login_eui")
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
            syncIntervalMinutes = p[Keys.syncIntervalMinutes] ?: 60L,
            selectedVid = p[Keys.selectedVid] ?: "",
            loginDeviceId = p[Keys.loginDeviceId] ?: "",
            loginEui = p[Keys.loginEui] ?: ""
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
    suspend fun setSyncIntervalMinutes(value: Long) = context.micarDataStore.edit { it[Keys.syncIntervalMinutes] = value }
    suspend fun setSelectedVid(value: String) = context.micarDataStore.edit { it[Keys.selectedVid] = value }
    suspend fun setLoginDeviceId(value: String) = context.micarDataStore.edit { it[Keys.loginDeviceId] = value }
    suspend fun setLoginEui(value: String) = context.micarDataStore.edit { it[Keys.loginEui] = value }
    suspend fun setLoginIdentity(deviceId: String, eui: String) = context.micarDataStore.edit {
        it[Keys.loginDeviceId] = deviceId
        it[Keys.loginEui] = eui
    }
}
