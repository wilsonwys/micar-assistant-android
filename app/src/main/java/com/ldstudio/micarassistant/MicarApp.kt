package com.ldstudio.micarassistant

import android.app.Application
import com.ldstudio.micarassistant.core.AppContainer
import com.ldstudio.micarassistant.data.sync.SyncScheduler
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MicarApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.appScope.launch {
            container.settings.settings
                .map { it.autoSyncEnabled to it.syncIntervalMinutes }
                .distinctUntilChanged()
                .collectLatest { (enabled, interval) ->
                    SyncScheduler.apply(this@MicarApp, enabled, interval)
                }
        }
    }
}
