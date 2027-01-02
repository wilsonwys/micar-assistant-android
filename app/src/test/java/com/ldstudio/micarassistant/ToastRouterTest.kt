package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.ToastRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToastRouterTest {
    @Test
    fun newerMessageImmediatelyReplacesPrevious() {
        ToastRouter.show("再点 2 次打开开发者调试")
        val first = ToastRouter.current.value!!
        ToastRouter.show("已添加模拟车辆 2")
        val second = ToastRouter.current.value!!
        assertEquals("已添加模拟车辆 2", second.text)
        assertNotEquals(first.seq, second.seq)
        ToastRouter.clear(first.seq)
        assertEquals("已添加模拟车辆 2", ToastRouter.current.value?.text)
        ToastRouter.clear(second.seq)
        assertNull(ToastRouter.current.value)
    }
}
