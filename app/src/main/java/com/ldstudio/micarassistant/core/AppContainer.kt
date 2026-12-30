package com.ldstudio.micarassistant.core

import android.content.Context
import com.ldstudio.micarassistant.data.auth.QrSessionController
import com.ldstudio.micarassistant.data.local.MicarDatabase
import com.ldstudio.micarassistant.data.realtime.RealtimeStatusPoller
import com.ldstudio.micarassistant.data.remote.XiaomiClient
import com.ldstudio.micarassistant.data.repo.DataRepository
import com.ldstudio.micarassistant.data.secure.CredentialStore
import com.ldstudio.micarassistant.data.settings.SettingsRepository
import com.ldstudio.micarassistant.data.sync.SyncEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: MicarDatabase = MicarDatabase.build(appContext)
    val settings: SettingsRepository = SettingsRepository(appContext)
    val credentials: CredentialStore = CredentialStore(appContext)
    val client: XiaomiClient = XiaomiClient()
    val syncEngine: SyncEngine = SyncEngine(database, client, credentials)
    val repository: DataRepository = DataRepository(database, client, syncEngine)
    val realtimePoller: RealtimeStatusPoller = RealtimeStatusPoller(
        appContext, client, syncEngine, repository, settings
    )
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** 扫码登录会话跟随进程存续，切后台/界面重建不会中断轮询 */
    val qrSession: QrSessionController = QrSessionController(appContext, client, settings, credentials, appScope)
}
