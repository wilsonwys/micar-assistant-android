package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.AppIconManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppIconManagerTest {
    @Test
    fun normalizeFallsBackToNewIcon() {
        assertEquals(AppIconManager.NEW, AppIconManager.normalize(null))
        assertEquals(AppIconManager.NEW, AppIconManager.normalize(""))
        assertEquals(AppIconManager.NEW, AppIconManager.normalize("unknown"))
        assertEquals(AppIconManager.NEW, AppIconManager.normalize(AppIconManager.NEW))
        assertEquals(AppIconManager.OLD, AppIconManager.normalize(AppIconManager.OLD))
        assertEquals(AppIconManager.CUSTOM, AppIconManager.normalize(AppIconManager.CUSTOM))
    }

    @Test
    fun aliasStatesKeepExactlyOneLauncherEntry() {
        val newStates = AppIconManager.enabledStates(AppIconManager.NEW)
        assertTrue(newStates[".MainActivityNew"] == true)
        assertFalse(newStates[".MainActivityOld"] == true)

        val oldStates = AppIconManager.enabledStates(AppIconManager.OLD)
        assertFalse(oldStates[".MainActivityNew"] == true)
        assertTrue(oldStates[".MainActivityOld"] == true)

        // 自定义图标是桌面快捷方式，抽屉启动入口保持新图标
        val customStates = AppIconManager.enabledStates(AppIconManager.CUSTOM)
        assertEquals(newStates, customStates)
        assertEquals(1, customStates.values.count { it })
        assertEquals(1, oldStates.values.count { it })
    }
}
