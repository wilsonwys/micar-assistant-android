package com.ldstudio.micarassistant

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ldstudio.micarassistant.core.UpdateNotifier
import com.ldstudio.micarassistant.core.UpdateOpenRouter
import com.ldstudio.micarassistant.ui.MicarRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleUpdateIntent(intent)
        setContent {
            MicarRoot()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleUpdateIntent(intent)
    }

    /** 点击更新通知进入：把新版本信息交给界面弹出更新框（冷启动与后台唤起都走这里） */
    private fun handleUpdateIntent(intent: Intent?) {
        val info = UpdateNotifier.readInfo(intent) ?: return
        intent?.removeExtra(UpdateNotifier.EXTRA_OPEN_UPDATE)
        UpdateOpenRouter.requestOpen(info)
    }
}
