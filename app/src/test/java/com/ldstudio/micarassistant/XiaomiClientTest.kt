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
    fun picksLongUserIdInsteadOfShortUid() {
        assertEquals("V2_abc_long123456", client.pickLongId("12345678", "V2_abc_long123456"))
        assertEquals("abcdef123456", client.pickLongId("", "abcdef123456", "123"))
        assertEquals("12345678901", client.pickLongId(null, "", "12345678901", "123"))
        assertEquals("", client.pickLongId(null, "  "))
    }

    @Test
    fun parsesCookieHeaderForRedirects() {
        val cookies = client.parseCookieHeader("passToken=pt; userId=42; deviceId=an_1")
        assertEquals("pt", cookies["passToken"])
        assertEquals("42", cookies["userId"])
        assertEquals("an_1", cookies["deviceId"])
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
