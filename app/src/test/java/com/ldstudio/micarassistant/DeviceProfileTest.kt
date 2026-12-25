package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.DeviceProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceProfileTest {
    @Test
    fun fallsBackSafelyWithoutAndroidContext() {
        assertTrue(DeviceProfile.model.isNotBlank())
        assertTrue(DeviceProfile.osVersion.isNotBlank())
        assertTrue(DeviceProfile.buildDisplay.isNotBlank())
        assertTrue(DeviceProfile.appVersion.isNotBlank())
        assertTrue(DeviceProfile.appVersionCode.isNotBlank())
        val ua = DeviceProfile.passportUa
        assertTrue(ua.startsWith("Dalvik/2.1.0 (Linux; U; Android "))
        assertTrue(ua.contains("APP/car.mobile APPV/${DeviceProfile.appVersionCode}"))
        assertTrue(ua.contains("Build/${DeviceProfile.buildDisplay}"))
        assertTrue(ua.contains("MK/"))
        assertEquals("okhttp/3.14.9", DeviceProfile.HTTP_UA)
    }

    @Test
    fun matchesLocalDeviceName() {
        assertTrue(DeviceProfile.matchesDeviceName(DeviceProfile.marketName))
        assertTrue(DeviceProfile.matchesDeviceName(DeviceProfile.model.uppercase()))
        assertFalse(DeviceProfile.matchesDeviceName(""))
        assertFalse(DeviceProfile.matchesDeviceName("Unknown Device XYZ"))
    }

    @Test
    fun localDeviceIdIsStable() {
        val first = DeviceProfile.localDeviceId()
        val second = DeviceProfile.localDeviceId()
        assertTrue(first.startsWith("an_"))
        assertEquals(first, second)
    }
}
