package com.ldstudio.micarassistant.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.ldstudio.micarassistant.MainActivity
import java.io.File
import kotlin.system.exitProcess

/**
 * 应用图标切换。
 *
 * 新图标 / 老图标通过两个 activity-alias 切换，任一时刻仅启用一个 LAUNCHER 入口，
 * 切换后重启 App 使桌面与抽屉图标刷新。
 *
 * 自定义图标受 Android 系统限制无法在运行时替换已安装 APK 的资源，因此把用户选择的
 * 图片居中裁切后保存为桌面快捷方式图标；抽屉入口仍沿用新图标，保证始终可打开应用。
 */
object AppIconManager {
    const val NEW = "new"
    const val OLD = "old"
    const val CUSTOM = "custom"
    const val CUSTOM_FILE = "custom_app_icon.png"
    const val CUSTOM_SHORTCUT_ID = "micar_custom_icon"
    const val CUSTOM_MAX_SIZE = 1024

    private const val ALIAS_NEW = ".MainActivityNew"
    private const val ALIAS_OLD = ".MainActivityOld"

    fun normalize(key: String?): String = when (key) {
        OLD -> OLD
        CUSTOM -> CUSTOM
        else -> NEW
    }

    /** 自定义图标对应桌面快捷方式，启动器别名保持新图标 */
    fun launcherAlias(key: String?): String = if (normalize(key) == OLD) ALIAS_OLD else ALIAS_NEW

    /** 两个启动器别名的启用状态，保证有且仅有一个为 true */
    fun enabledStates(key: String?): Map<String, Boolean> {
        val active = launcherAlias(key)
        return linkedMapOf(
            ALIAS_NEW to (active == ALIAS_NEW),
            ALIAS_OLD to (active == ALIAS_OLD)
        )
    }

    fun apply(context: Context, key: String?) {
        val pm = context.packageManager
        enabledStates(key).forEach { (alias, enabled) ->
            val component = ComponentName(context.packageName, context.packageName + alias)
            pm.setComponentEnabledSetting(
                component,
                if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }
    }

    fun customIconFile(context: Context): File = File(context.filesDir, CUSTOM_FILE)

    /** 居中裁切为正方形并按需缩放，避免拉伸变形 */
    fun centerSquareCrop(source: Bitmap, maxSize: Int = CUSTOM_MAX_SIZE): Bitmap {
        val side = minOf(source.width, source.height)
        val x = (source.width - side) / 2
        val y = (source.height - side) / 2
        val square = if (x == 0 && y == 0 && side == source.width && side == source.height) {
            source
        } else {
            Bitmap.createBitmap(source, x, y, side, side)
        }
        val target = minOf(side, maxSize)
        return if (square.width == target && square.height == target) {
            square
        } else {
            Bitmap.createScaledBitmap(square, target, target, true)
        }
    }

    /** 从系统图片选择器读取并裁切图标；解码失败返回 null */
    fun loadIconBitmap(context: Context, uri: Uri, maxSize: Int = CUSTOM_MAX_SIZE): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sample = maxOf(1, minOf(bounds.outWidth, bounds.outHeight) / maxSize)
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return null
        centerSquareCrop(decoded, maxSize)
    }.getOrNull()

    /** 创建带自定义图标的桌面快捷方式；桌面不支持固定快捷方式时返回 false */
    fun pinCustomIcon(context: Context, bitmap: Bitmap): Boolean {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val shortcut = ShortcutInfoCompat.Builder(context, CUSTOM_SHORTCUT_ID)
            .setShortLabel("米车助手")
            .setLongLabel("米车助手")
            .setIcon(IconCompat.createWithBitmap(bitmap))
            .setIntent(intent)
            .build()
        return ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    }

    /** 按当前启用的启动器入口重启应用，使图标切换生效 */
    fun restart(context: Context) {
        val app = context.applicationContext
        Handler(Looper.getMainLooper()).postDelayed({
            val launch = app.packageManager.getLaunchIntentForPackage(app.packageName)
                ?: Intent(app, MainActivity::class.java).apply {
                    action = Intent.ACTION_MAIN
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            app.startActivity(launch)
            Process.killProcess(Process.myPid())
            exitProcess(0)
        }, 350L)
    }
}
