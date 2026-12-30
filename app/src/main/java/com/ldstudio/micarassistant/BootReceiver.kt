package com.ldstudio.micarassistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** 开机后若用户开启了后台保活，则恢复保活前台服务 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = SettingsRepository(appContext).current()
                if (settings.keepAliveEnabled) {
                    KeepAliveService.start(appContext)
                    Diag.log("KEEP", "开机后恢复后台保活服务")
                }
            } catch (e: Exception) {
                Diag.log("KEEP", "开机恢复保活失败: ${e.message}")
            } finally {
                pending.finish()
            }
        }
    }
}
