package com.ldstudio.micarassistant

import android.app.Application
import com.ldstudio.micarassistant.core.AppContainer
import com.ldstudio.micarassistant.core.AppLifecycleMonitor
import com.ldstudio.micarassistant.core.CrashStore
import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.core.VehicleNotifications
import com.ldstudio.micarassistant.data.sync.SyncScheduler
import kotlinx.coroutines.flow.combine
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
        VehicleNotifications.ensureChannels(this)
        AppLifecycleMonitor.attach(this)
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
        // 实时状态轮询：与全量同步解耦，按用户设置周期请求全部车况 iid；
        // 切到后台后按设置值与 60 秒的较大值轮询，回到前台恢复设置值
        container.appScope.launch {
            combine(
                container.settings.settings
                    .map { it.realtimeEnabled to it.realtimeIntervalSeconds },
                AppLifecycleMonitor.inBackground
            ) { setting, background -> Triple(setting.first, setting.second, background) }
                .distinctUntilChanged()
                .collectLatest { (enabled, interval, background) ->
                    container.realtimePoller.runLoop(enabled, interval, background)
                }
        }
        // 用户开启后台保活时尽量在进程启动后恢复前台服务；后台启动受限时记录日志，等待下次进入界面再启动
        container.appScope.launch {
            runCatching {
                val s = container.settings.current()
                if (s.keepAliveEnabled && container.syncEngine.hasAuth()) {
                    KeepAliveService.start(this@MicarApp)
                }
            }
        }
    }
}
