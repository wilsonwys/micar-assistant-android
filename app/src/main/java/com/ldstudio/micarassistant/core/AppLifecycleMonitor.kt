package com.ldstudio.micarassistant.core

import android.app.Application
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 应用级前后台状态检测：基于 ProcessLifecycleOwner，ON_START 视为前台、ON_STOP 视为切到后台。
 * 供实时状态轮询等长驻协程动态调整频率使用。
 */
object AppLifecycleMonitor {
    private val _inBackground = MutableStateFlow(false)
    val inBackground: StateFlow<Boolean> = _inBackground.asStateFlow()

    fun attach(application: Application) {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : LifecycleEventObserver {
            override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
                when (event) {
                    Lifecycle.Event.ON_START -> _inBackground.value = false
                    Lifecycle.Event.ON_STOP -> _inBackground.value = true
                    else -> Unit
                }
            }
        })
    }
}
