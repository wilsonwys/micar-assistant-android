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
import com.ldstudio.micarassistant.domain.UpdateInfo

/** 新版本提醒通知：独立渠道，点击回到应用并弹出更新框 */
object UpdateNotifier {
    const val CHANNEL_UPDATE = "app_updates"
    const val NOTIFICATION_ID = 7301
    const val EXTRA_OPEN_UPDATE = "open_update_dialog"
    const val EXTRA_UPDATE_VERSION = "update_version"
    const val EXTRA_UPDATE_NOTES = "update_notes"
    const val EXTRA_UPDATE_URL = "update_url"

    fun canPost(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_UPDATE,
            "更新提醒",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "检测到米车助手新版本时提醒"
            setShowBadge(true)
        }
        nm.createNotificationChannel(channel)
    }

    fun notifyUpdate(context: Context, info: UpdateInfo) {
        if (!canPost(context)) return
        ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_UPDATE, true)
            putExtra(EXTRA_UPDATE_VERSION, info.version)
            putExtra(EXTRA_UPDATE_NOTES, info.notes)
            putExtra(EXTRA_UPDATE_URL, info.htmlUrl)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pending = PendingIntent.getActivity(context, NOTIFICATION_ID, intent, flags)
        val notif = NotificationCompat.Builder(context, CHANNEL_UPDATE)
            .setSmallIcon(R.drawable.ic_stat_car)
            .setContentTitle("检测到新版本 v${info.version}")
            .setContentText("点击查看更新内容")
            .setStyle(NotificationCompat.BigTextStyle().bigText("点击查看更新内容"))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setSilent(true)
            .setContentIntent(pending)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notif) }
            .onFailure { Diag.log("UPDATE", "发送更新通知失败：${it.message}") }
    }

    fun cancelUpdate(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }

    /** 从通知点击的 Intent 中还原更新信息；不是更新通知返回 null */
    fun readInfo(intent: Intent?): UpdateInfo? {
        if (intent?.getBooleanExtra(EXTRA_OPEN_UPDATE, false) != true) return null
        val version = intent.getStringExtra(EXTRA_UPDATE_VERSION).orEmpty()
        if (version.isBlank()) return null
        return UpdateInfo(
            version = version,
            notes = intent.getStringExtra(EXTRA_UPDATE_NOTES).orEmpty(),
            htmlUrl = intent.getStringExtra(EXTRA_UPDATE_URL).orEmpty()
        )
    }
}
