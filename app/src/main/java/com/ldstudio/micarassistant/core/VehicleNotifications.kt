package com.ldstudio.micarassistant.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.ldstudio.micarassistant.MainActivity
import com.ldstudio.micarassistant.R
import com.ldstudio.micarassistant.domain.AlertCategory
import com.ldstudio.micarassistant.domain.VehicleAlert

/** 车辆异常通知与后台保活常驻通知的渠道、权限与发送封装 */
object VehicleNotifications {
    const val CHANNEL_ALERTS = "vehicle_alerts"
    const val CHANNEL_ALERTS_NORMAL = "vehicle_alerts_normal"
    const val CHANNEL_KEEP_ALIVE = "keep_alive"
    private const val ALERT_ID_BASE = 7201

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val alerts = NotificationChannel(
            CHANNEL_ALERTS,
            "车辆异常提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "未锁车、车门/车窗未关、胎压异常等提醒"
            enableVibration(true)
        }
        val normalAlerts = NotificationChannel(
            CHANNEL_ALERTS_NORMAL,
            "车辆异常提醒（普通）",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "未开启悬浮通知时使用，以普通通知显示"
            enableVibration(true)
        }
        val keepAlive = NotificationChannel(
            CHANNEL_KEEP_ALIVE,
            "后台保活",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "开启后台保活后常驻，用于持续获取车辆状态"
            setShowBadge(false)
        }
        nm.createNotificationChannel(alerts)
        nm.createNotificationChannel(normalAlerts)
        nm.createNotificationChannel(keepAlive)
    }

    fun canPost(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    /**
     * 是否具备悬浮通知条件：通知已开启，且悬浮渠道仍保持 HIGH 重要级别。
     * 用户在系统设置中关闭悬浮通知后渠道重要级别会降低，此时改用普通通知渠道。
     */
    fun headsUpAllowed(context: Context): Boolean {
        if (!canPost(context)) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return false
            val channel = nm.getNotificationChannel(CHANNEL_ALERTS) ?: return true
            return channel.importance >= NotificationManager.IMPORTANCE_HIGH
        }
        return true
    }

    fun notifyAlert(context: Context, alert: VehicleAlert) {
        if (!canPost(context)) return
        ensureChannels(context)
        val id = ALERT_ID_BASE + alert.category.ordinal
        val headsUp = headsUpAllowed(context)
        val channelId = if (headsUp) CHANNEL_ALERTS else CHANNEL_ALERTS_NORMAL
        val notif = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_car)
            .setContentTitle(alert.title)
            .setContentText(alert.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(alert.message))
            .setPriority(if (headsUp) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context, id))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, notif) }
            .onFailure { Diag.log("NOTIFY", "发送异常通知失败 ${alert.category.key}: ${it.message}") }
    }

    fun cancelAlert(context: Context, category: AlertCategory) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(ALERT_ID_BASE + category.ordinal)
        }
    }

    fun cancelAllAlerts(context: Context) {
        AlertCategory.values().forEach { cancelAlert(context, it) }
    }

    fun openAppIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getActivity(context, requestCode, intent, flags)
    }
}
