package com.ldstudio.micarassistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * 扫码等待期间的前台服务：避免 App 切到后台（用小米汽车 App 扫码）时进程被冻结、
 * 长轮询连接断开，导致二维码被服务端判定为过期。
 */
class QrSessionService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "扫码登录", NotificationManager.IMPORTANCE_LOW)
            ch.description = "等待小米汽车 App 扫码登录时保持会话在线"
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_qr)
            .setContentTitle("米车助手正在等待扫码登录")
            .setContentText("请用小米汽车 App 扫码；切到后台也会保持登录会话")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "qr_login"
        private const val NOTIFICATION_ID = 7101

        /** 返回是否成功发起前台服务；失败原因写入诊断日志，便于在调试信息中排查机型限制 */
        fun start(ctx: Context): Boolean = runCatching {
            ContextCompat.startForegroundService(ctx, Intent(ctx, QrSessionService::class.java))
        }.onFailure {
            com.ldstudio.micarassistant.core.Diag.log(
                "QR",
                "保活服务启动失败 ${it.javaClass.simpleName}: ${it.message}"
            )
        }.isSuccess

        fun stop(ctx: Context) {
            runCatching { ctx.stopService(Intent(ctx, QrSessionService::class.java)) }
        }
    }
}
