package com.ldstudio.micarassistant.core

import com.ldstudio.micarassistant.domain.UpdateInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** 通知点击 → 界面弹出更新框的一次性事件桥（Activity 写入，MicarRoot 消费） */
object UpdateOpenRouter {
    private val _pending = MutableStateFlow<UpdateInfo?>(null)
    val pending: StateFlow<UpdateInfo?> = _pending

    fun requestOpen(info: UpdateInfo) {
        _pending.value = info
    }

    fun consume() {
        _pending.value = null
    }
}
