package com.ldstudio.micarassistant

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.core.VehicleNotifications

/**
 * 后台保活前台服务：常驻通知保持进程优先级，让实时状态轮询与异常提醒在切后台后仍能继续。
 * 仅当用户在设置中开启「后台保活」时启动；系统仍可能受省电策略影响，可配合电池优化白名单与自启动权限。
 */
class KeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        VehicleNotifications.ensureChannels(this)
        val notif = NotificationCompat.Builder(this, VehicleNotifications.CHANNEL_KEEP_ALIVE)
            .setSmallIcon(R.drawable.ic_stat_car)
            .setContentTitle("米车助手后台运行中")
            .setContentText("正在获取车辆实时状态并检查异常提醒")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(VehicleNotifications.openAppIntent(this, NOTIFICATION_ID))
            .build()
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notif)
            }
        }.onFailure {
            Diag.log("KEEP", "前台保活服务启动失败 ${it.javaClass.simpleName}: ${it.message}")
        }.isSuccess
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 7200

        fun start(context: Context): Boolean = runCatching {
            ContextCompat.startForegroundService(context, Intent(context, KeepAliveService::class.java))
        }.onFailure {
            Diag.log("KEEP", "保活服务启动失败 ${it.javaClass.simpleName}: ${it.message}")
        }.isSuccess

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, KeepAliveService::class.java)) }
        }

        fun sync(context: Context, enabled: Boolean) {
            if (enabled) start(context) else stop(context)
        }
    }
}
