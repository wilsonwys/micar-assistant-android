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
import java.io.File

class MicarApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // 启用按天持久化的本地诊断日志（默认仅保留最近 3 天，单日与总量都有上限）
        Diag.initLogFiles(File(filesDir, "diag/logs"))
        Diag.log("APP", "启动 v${com.ldstudio.micarassistant.core.AppInfo.VERSION_NAME} (${com.ldstudio.micarassistant.core.AppInfo.VERSION_CODE})，本地日志保留最近 ${com.ldstudio.micarassistant.core.Constants.DIAG_RETENTION_DAYS} 天")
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
