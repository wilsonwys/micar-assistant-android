package com.ldstudio.micarassistant.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 应用内即时提示路由：新提示直接替换当前提示，不使用系统 Toast 队列，
 * 因此连续提示会实时顶掉前一条，不会排队等待。
 */
object ToastRouter {
    data class Message(val text: String, val seq: Long)

    private var nextSeq = 0L
    private val _current = MutableStateFlow<Message?>(null)
    val current: StateFlow<Message?> = _current.asStateFlow()

    fun show(text: String) {
        if (text.isBlank()) return
        _current.value = Message(text = text, seq = ++nextSeq)
    }

    fun clear(seq: Long) {
        if (_current.value?.seq == seq) _current.value = null
    }
}
