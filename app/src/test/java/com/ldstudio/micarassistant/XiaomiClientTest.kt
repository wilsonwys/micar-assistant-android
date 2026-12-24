package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.data.remote.XiaomiClient
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Base64

class XiaomiClientTest {
    private val client = XiaomiClient()

    @Test
    fun stripsStartPrefix() {
        assertEquals("{\"a\":1}", client.parseXiaomiText("&&&START&&&{\"a\":1}"))
        assertEquals("{\"a\":1}", client.parseXiaomiText("  &&&START&&&{\"a\":1}"))
    }

    @Test
    fun parsesCombinedAndMultipleSetCookieHeaders() {
        val cookies = client.parseSetCookies(
            listOf(
                "serviceToken=abc; Path=/; HttpOnly, cUserId=long123; Path=/",
                "passToken=xyz; Expires=Wed, 21 Oct 2026 07:28:00 GMT; Path=/"
            )
        )
        assertEquals("abc", cookies["serviceToken"])
        assertEquals("long123", cookies["cUserId"])
        assertEquals("xyz", cookies["passToken"])
    }

    @Test
    fun decodesVidFromEncodeVin() {
        val vid = "XMVID1234567890"
        val encoded = Base64.getEncoder().encodeToString(vid.toByteArray())
        val car = buildJsonObject {
            put("encodeVin", encoded)
            put("carPlate", "京A00000")
        }
        assertEquals(vid, client.decodeVid(car))
    }
}
