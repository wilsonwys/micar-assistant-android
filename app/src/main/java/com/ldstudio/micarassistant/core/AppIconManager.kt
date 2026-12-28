package com.ldstudio.micarassistant.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.Process
import com.ldstudio.micarassistant.MainActivity
import kotlin.system.exitProcess

/**
 * 应用图标切换。
 *
 * 图标1 / 图标2 通过两个 activity-alias 切换，任一时刻仅启用一个 LAUNCHER 入口，
 * 切换后重启 App 使桌面与抽屉图标刷新。
 */
object AppIconManager {
    const val NEW = "new"
    const val OLD = "old"

    private const val ALIAS_NEW = ".MainActivityNew"
    private const val ALIAS_OLD = ".MainActivityOld"

    /** 旧版本保存的 custom 等未知值统一回退到图标1 */
    fun normalize(key: String?): String = when (key) {
        OLD -> OLD
        else -> NEW
    }

    /** 启动器别名：图标2 使用老图标入口，其余保持新图标入口 */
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
