package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.core.Constants
import com.ldstudio.micarassistant.data.remote.ApiBusinessException
import com.ldstudio.micarassistant.data.remote.ApiProfile
import com.ldstudio.micarassistant.data.remote.RetryableApiException
import com.ldstudio.micarassistant.data.remote.XiaomiAuth
import com.ldstudio.micarassistant.data.remote.XiaomiClient
import com.ldstudio.micarassistant.data.remote.XiaomiException
import com.ldstudio.micarassistant.data.remote.apiBusinessError
import com.ldstudio.micarassistant.data.remote.httpStatusError
import com.ldstudio.micarassistant.data.settings.pickLastUsedDeviceId
import com.ldstudio.micarassistant.data.settings.pickPreferredDeviceId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun qrInitUrlMatchesWebDoubleEncodedQs() {
        val url = client.buildQrInitUrl(1798122277373L)
        // 原始 URL 中 qs 必须是 %253F...（网页版 URLSearchParams 二次编码后的结果）
        org.junit.Assert.assertTrue(url.contains("qs=%253Fsid%253Diccc_app_api%2526_json%253Dtrue"))
        org.junit.Assert.assertTrue(url.contains("callback=https%3A%2F%2Fmobile.iccc.xiaomiev.com%2Fmobile%2Fsts"))
        org.junit.Assert.assertTrue(url.contains("_qrsize=480"))
        org.junit.Assert.assertTrue(url.contains("sid=iccc_app_api"))
        org.junit.Assert.assertTrue(url.contains("_hasLogo=false"))
        org.junit.Assert.assertTrue(url.contains("_locale=zh_CN"))
        org.junit.Assert.assertTrue(url.contains("_dc=1798122277373"))
    }

    @Test
    fun parsesCookieHeaderForRedirects() {
        val cookies = client.parseCookieHeader("passToken=pt; userId=42; deviceId=an_1")
        assertEquals("pt", cookies["passToken"])
        assertEquals("42", cookies["userId"])
        assertEquals("an_1", cookies["deviceId"])
    }

    @Test
    fun clientSignMatchesSha1Base64() {
        val raw = "nonce=n123&sec456"
        val expected = Base64.getEncoder().encodeToString(
            java.security.MessageDigest.getInstance("SHA-1").digest(raw.toByteArray(Charsets.UTF_8))
        )
        assertEquals(expected, client.computeClientSign("n123", "sec456"))
    }

    @Test
    fun diagSanitizesTokens() {
        val line = com.ldstudio.micarassistant.core.Diag.sanitize(
            "Cookie: serviceToken=abcdefghijklmnop;cUserId=1234567890123456789 passToken=xyz123"
        )
        org.junit.Assert.assertFalse(line.contains("abcdefghijklmnop"))
        org.junit.Assert.assertFalse(line.contains("1234567890123456789"))
        org.junit.Assert.assertTrue(line.contains("serviceToken=<16>"))
        assertEquals("空", com.ldstudio.micarassistant.core.Diag.brief(""))
        assertEquals("abcd…(6)", com.ldstudio.micarassistant.core.Diag.brief("abcdef"))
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

    @Test
    fun webProfileUsesMinimalWebHeaders() {
        val auth = XiaomiAuth(
            serviceToken = "tok",
            cUserId = "cid_long",
            xiaomiUserId = "cid_long",
            deviceId = "an_1",
            mobileId = "mob"
        )
        val headers = client.buildApiHeaders(auth, ApiProfile.WEB)
        assertEquals(Constants.UA_HTTP, headers["User-Agent"])
        assertEquals("serviceToken=tok;cUserId=cid_long", headers["Cookie"])
        assertFalse(headers.containsKey("mobileid"))
        assertFalse(headers.containsKey("devicemodel"))
        assertFalse(headers.containsKey("request-source"))
    }

    @Test
    fun androidProfileHeadersAreSelfConsistent() {
        val auth = XiaomiAuth(
            serviceToken = "tok",
            cUserId = "cid",
            xiaomiUserId = "cid",
            deviceId = "an_1",
            mobileId = "mob",
            ph = "phv",
            slh = "slhv",
            ssecurity = "sec"
        )
        val headers = client.buildApiHeaders(auth, ApiProfile.ANDROID_APP)
        assertEquals(Constants.UA_ANDROID_HTTP, headers["User-Agent"])
        assertEquals("okhttp/3.14.9", Constants.UA_ANDROID_HTTP)
        assertEquals("android", headers["deviceostype"])
        assertEquals(Constants.DEVICE_MODEL, headers["devicemodel"])
        assertEquals(Constants.DEVICE_OS_VERSION, headers["deviceosversion"])
        // 登录 UA 与业务设备头必须是同一套 Android 设备信息
        assertTrue(Constants.UA_PASSPORT.contains("Android 15"))
        assertTrue(Constants.UA_PASSPORT.contains(Constants.DEVICE_MODEL))
        assertTrue(Constants.UA_PASSPORT.contains(Constants.DEVICE_OS_VERSION))
        assertEquals(
            "serviceToken=tok;cUserId=cid;mobileId=mob;ph=phv;slh=slhv;ssecurity=sec",
            headers["Cookie"]
        )
    }

    @Test
    fun picksLongCUserIdOverShortUid() {
        assertEquals("V2_long_abc", client.pickCUserId(listOf("1234567", "V2_long_abc")))
        assertEquals("V2_first", client.pickCUserId(listOf("V2_first", "V2_second")))
        assertEquals("123456789", client.pickCUserId(listOf("123456789", "123")))
        assertEquals("", client.pickCUserId(emptyList()))
    }

    @Test
    fun passportHeadersIncludeEuiOnlyWhenConfigured() {
        val plain = client.passportHeaders("an_test")
        assertFalse(plain.containsKey("EUI"))
        assertEquals("deviceId=an_test", plain["Cookie"])
        val manual = client.passportHeaders("an_real", "signed-eui")
        assertEquals("signed-eui", manual["EUI"])
        assertEquals(Constants.UA_PASSPORT, manual["User-Agent"])
    }

    @Test
    fun businessErrorIsDetectedInsteadOfTreatedAsEmptyData() {
        fun obj(text: String): JsonObject = Json.parseToJsonElement(text) as JsonObject

        assertNull(apiBusinessError("/trip/list", obj("""{"code":0,"data":[]}""")))
        assertNull(apiBusinessError("/trip/list", obj("""{"data":{}}""")))
        assertNull(apiBusinessError("/trip/list", obj("""{"code":200,"data":{"ok":1}}""")))
        assertNull(apiBusinessError("/trip/list", obj("""{"code":401,"message":"expired"}""")))

        val limited = apiBusinessError("/trip/list", obj("""{"code":429,"message":"请求过于频繁"}"""))
        assertNotNull(limited)
        assertEquals(429L, limited!!.code)
        assertEquals("/trip/list", limited.path)
        assertEquals("请求过于频繁", limited.detail)
        assertTrue(limited.message!!.contains("429"))

        val busy = apiBusinessError("/trip/detail", obj("""{"code":500,"msg":"系统繁忙"}"""))
        assertNotNull(busy)
        assertEquals(500L, busy!!.code)
        assertEquals("系统繁忙", busy.detail)

        // code=200 但无 data 仍是失败，避免空响应被吞
        val emptySuccess = apiBusinessError("/trip/detail", obj("""{"code":200,"data":null}"""))
        assertNotNull(emptySuccess)
        assertEquals(200L, emptySuccess!!.code)
        assertTrue(emptySuccess is ApiBusinessException)
    }

    @Test
    fun parsesRetryAfterHeaderAndFlagsRateLimitedBusinessError() {
        assertEquals(3000L, client.parseRetryAfterMs("3"))
        assertEquals(60_000L, client.parseRetryAfterMs("600"))
        assertEquals(null, client.parseRetryAfterMs(null))
        assertEquals(null, client.parseRetryAfterMs("abc"))
        assertEquals(null, client.parseRetryAfterMs("0"))
        val limited = ApiBusinessException("/trip/list", 429L, "请求过于频繁")
        assertTrue(limited.rateLimited)
        val plain = ApiBusinessException("/trip/list", 400L, "参数错误")
        assertFalse(plain.rateLimited)
    }

    @Test
    fun classifiesRetryableHttpErrors() {
        assertTrue(httpStatusError("/trip/list", 408) is RetryableApiException)
        assertTrue(httpStatusError("/trip/list", 500) is RetryableApiException)
        assertTrue(httpStatusError("/trip/list", 502) is RetryableApiException)
        assertTrue(httpStatusError("/trip/list", 504) is RetryableApiException)
        val badRequest = httpStatusError("/trip/list", 400)
        assertFalse(badRequest is RetryableApiException)
        assertTrue(badRequest is XiaomiException)
    }

    @Test
    fun parsesDeviceListRecords() {
        val body = """{"code":0,"data":{"records":[
            {"deviceId":"an_phone_a","deviceName":"小米手机","modelName":"25128PNA1C","isOnline":"1"},
            {"deviceId":"an_phone_b","name":"iPhone 16 Pro","online":"0"},
            {"deviceName":"无 ID 设备"}
        ]}}"""
        val opts = client.parseDeviceOptions(body)
        assertEquals(2, opts.size)
        assertEquals("an_phone_a", opts[0].deviceId)
        assertEquals("小米手机", opts[0].name)
        assertTrue(opts[0].online)
        assertEquals("iPhone 16 Pro", opts[1].name)
        assertFalse(opts[1].online)
    }

    @Test
    fun prefersConfiguredDeviceThenLastUsedThenCredential() {
        assertEquals("an_config", pickPreferredDeviceId(" an_config ", "an_last", "an_cred"))
        assertEquals("an_last", pickPreferredDeviceId("", "an_last", "an_cred"))
        assertEquals("an_cred", pickPreferredDeviceId(" ", "", "an_cred"))
        assertEquals("", pickPreferredDeviceId("", "  ", ""))
    }

    @Test
    fun blankDeviceIdFallsBackToLastUsedDevice() {
        assertEquals("an_last", pickLastUsedDeviceId("an_config", "an_last", "an_cred"))
        assertEquals("an_config", pickLastUsedDeviceId("an_config", "", "an_cred"))
        assertEquals("an_cred", pickLastUsedDeviceId("", " ", "an_cred"))
        assertEquals("", pickLastUsedDeviceId("", "", ""))
    }
}
