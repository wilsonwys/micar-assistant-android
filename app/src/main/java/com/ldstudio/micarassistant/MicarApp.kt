package com.ldstudio.micarassistant

import android.app.Application
import com.ldstudio.micarassistant.core.AppContainer
import com.ldstudio.micarassistant.core.CrashStore
import com.ldstudio.micarassistant.core.Diag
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
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { CrashStore.record(applicationContext, thread, error) }
            if (previousHandler != null) {
                previousHandler.uncaughtException(thread, error)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
        if (CrashStore.read(this) != null) {
            Diag.log("APP", "检测到上次未捕获异常记录，可在调试包 last-crash.txt 查看")
        }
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
