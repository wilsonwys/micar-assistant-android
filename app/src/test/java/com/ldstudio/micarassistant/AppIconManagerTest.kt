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
        assertEquals(AppIconManager.NEW, AppIconManager.normalize("custom"))
        assertEquals(AppIconManager.NEW, AppIconManager.normalize(AppIconManager.NEW))
        assertEquals(AppIconManager.OLD, AppIconManager.normalize(AppIconManager.OLD))
    }

    @Test
    fun aliasStatesKeepExactlyOneLauncherEntry() {
        val newStates = AppIconManager.enabledStates(AppIconManager.NEW)
        assertTrue(newStates[".MainActivityNew"] == true)
        assertFalse(newStates[".MainActivityOld"] == true)

        val oldStates = AppIconManager.enabledStates(AppIconManager.OLD)
        assertFalse(oldStates[".MainActivityNew"] == true)
        assertTrue(oldStates[".MainActivityOld"] == true)
        assertEquals(1, newStates.values.count { it })
        assertEquals(1, oldStates.values.count { it })

        // 旧版本保存的 custom 已移除，回退到图标1
        assertEquals(newStates, AppIconManager.enabledStates("custom"))
    }
}
