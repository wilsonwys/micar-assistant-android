package com.ldstudio.micarassistant.data.remote

import com.ldstudio.micarassistant.core.Constants
import com.ldstudio.micarassistant.core.long
import com.ldstudio.micarassistant.core.obj
import com.ldstudio.micarassistant.core.str
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit

class XiaomiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(70, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .callTimeout(85, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private data class HttpResult(
        val status: Int,
        val body: String,
        val cookies: Map<String, String>
    )

    fun parseXiaomiText(text: String): String =
        text.replace(Regex("^\\s*&&&START&&&"), "").replace("&&&START&&&", "")

    private fun parseJsonObject(text: String): JsonObject {
        val clean = parseXiaomiText(text).trim()
        return json.parseToJsonElement(clean) as? JsonObject
            ?: throw XiaomiException("小米接口返回格式异常")
    }

    internal fun parseSetCookies(headers: List<String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (raw in headers) {
            // 合并的 Set-Cookie 头按逗号拆分，但排除 Expires=Wed, 21 Oct ... 中的逗号
            val parts = raw.split(Regex(",(?=[^;,]+=)"))
            for (part in parts) {
                val first = part.substringBefore(';').trim()
                val idx = first.indexOf('=')
                if (idx > 0) {
                    out[first.substring(0, idx).trim()] = first.substring(idx + 1).trim()
                }
            }
        }
        return out
    }

    private fun getFollow(
        url: String,
        headers: Map<String, String>,
        initialCookies: Map<String, String> = emptyMap()
    ): HttpResult {
        val cookies = LinkedHashMap(initialCookies)
        var current = url
        var hops = 0
        while (hops < 8) {
            val hb = headers.toMutableMap()
            if (cookies.isNotEmpty()) {
                hb["Cookie"] = cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
            }
            val req = Request.Builder().url(current).get().apply {
                hb.forEach { (k, v) -> header(k, v) }
            }.build()
            client.newCall(req).execute().use { resp ->
                cookies.putAll(parseSetCookies(resp.headers("Set-Cookie")))
                val loc = resp.header("Location")
                if (resp.code in 300..399 && !loc.isNullOrBlank()) {
                    current = current.toHttpUrl().resolve(loc)?.toString()
                        ?: throw XiaomiException("登录跳转地址无效")
                    hops++
                    return@use
                }
                return HttpResult(resp.code, resp.body?.string() ?: "", cookies)
            }
            // 只有发生重定向才会走到这里
        }
        throw XiaomiException("登录跳转过多次")
    }

    private fun passportHeaders(deviceId: String): Map<String, String> = mapOf(
        "User-Agent" to Constants.UA_PASSPORT,
        "Content-Type" to "application/x-www-form-urlencoded",
        "Cookie" to "deviceId=$deviceId"
    )

    suspend fun qrInit(): QrInit {
        val deviceId = "an_" + UUID.randomUUID().toString().replace("-", "")
        val url = "https://account.xiaomi.com/longPolling/loginUrl".toHttpUrl().newBuilder()
            .addQueryParameter("_qrsize", "480")
            .addQueryParameter("qs", "?sid=${Constants.SID}&_json=true")
            .addQueryParameter("callback", Constants.CALLBACK)
            .addQueryParameter("_hasLogo", "false")
            .addQueryParameter("sid", Constants.SID)
            .addQueryParameter("serviceParam", "")
            .addQueryParameter("_locale", "zh_CN")
            .addQueryParameter("_dc", System.currentTimeMillis().toString())
            .build()
            .toString()
        val req = Request.Builder().url(url).get().apply {
            passportHeaders(deviceId).forEach { (k, v) -> header(k, v) }
        }.build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw XiaomiException("获取二维码失败 HTTP ${resp.code}")
            val d = parseJsonObject(resp.body?.string() ?: "")
            val lp = d.str("lp") ?: throw XiaomiException("未返回长轮询地址")
            val qr = d.str("qr") ?: ""
            val loginUrl = d.str("loginUrl") ?: ""
            val timeout = d.long("timeout")?.toInt() ?: 300
            return QrInit(qr = qr, loginUrl = loginUrl, lp = lp, timeout = timeout, deviceId = deviceId)
        }
    }

    suspend fun qrPoll(lpUrl: String, deviceId: String): QrPollResult {
        val res = getFollow(lpUrl, passportHeaders(deviceId), mapOf("deviceId" to deviceId))
        if (res.status != 200) return QrPollResult(false)
        val d = runCatching { parseJsonObject(res.body) }.getOrNull() ?: return QrPollResult(false)
        val location = d.str("location")
        if (location.isNullOrBlank()) return QrPollResult(false)

        val loc = getFollow(
            location,
            mapOf(
                "User-Agent" to Constants.UA_PASSPORT,
                "Content-Type" to "application/x-www-form-urlencoded"
            ),
            mapOf("deviceId" to deviceId)
        )
        val cookies = loc.cookies
        val serviceToken = cookies["${Constants.SID}_serviceToken"] ?: cookies["serviceToken"] ?: ""
        val cUserId = cookies["cUserId"] ?: d.str("cUserId") ?: ""
        val auth = XiaomiAuth(
            passToken = d.str("passToken") ?: cookies["passToken"] ?: "",
            userId = d.str("userId") ?: "",
            ssecurity = d.str("ssecurity") ?: "",
            serviceToken = serviceToken,
            cUserId = cUserId,
            xiaomiUserId = cUserId,
            ph = cookies["${Constants.SID}_ph"] ?: "",
            slh = cookies["${Constants.SID}_slh"] ?: "",
            deviceId = deviceId,
            mobileId = UUID.randomUUID().toString()
        )
        if (serviceToken.isBlank()) throw XiaomiException("扫码成功但未拿到 serviceToken")
        return QrPollResult(true, auth)
    }

    suspend fun refreshAuth(auth: XiaomiAuth): XiaomiAuth {
        val url = "${Constants.ACCOUNT_BASE}/serviceLogin".toHttpUrl().newBuilder()
            .addQueryParameter("_json", "true")
            .addQueryParameter("appName", Constants.APP_PACKAGE)
            .addQueryParameter("sid", Constants.SID)
            .addQueryParameter("_locale", "zh_CN")
            .build()
            .toString()
        val headers = mapOf(
            "User-Agent" to Constants.UA_PASSPORT,
            "Cookie" to "passToken=${auth.passToken}; userId=${auth.userId}; deviceId=${auth.deviceId}"
        )
        val first = getFollow(url, headers)
        val d = parseJsonObject(first.body)
        val code = d.long("code") ?: 0L
        val location = d.str("location")
        if (code != 0L || location.isNullOrBlank()) {
            throw XiaomiException("passToken 失效(code=$code)，需重新扫码")
        }
        val loc = getFollow(location, mapOf("User-Agent" to Constants.UA_PASSPORT))
        val c = loc.cookies
        val newCUserId = auth.cUserId.ifBlank { c["cUserId"] ?: d.str("cUserId") ?: "" }
        return auth.copy(
            passToken = d.str("passToken") ?: c["passToken"] ?: auth.passToken,
            serviceToken = c["${Constants.SID}_serviceToken"] ?: c["serviceToken"] ?: auth.serviceToken,
            ssecurity = d.str("ssecurity") ?: auth.ssecurity,
            cUserId = newCUserId,
            xiaomiUserId = auth.xiaomiUserId.ifBlank { newCUserId },
            ph = c["${Constants.SID}_ph"] ?: auth.ph,
            slh = c["${Constants.SID}_slh"] ?: auth.slh
        )
    }

    suspend fun apiCall(path: String, body: JsonObject, auth: XiaomiAuth): JsonObject {
        val cUserId = auth.xiaomiUserId.ifBlank { auth.cUserId }
        if (auth.serviceToken.isBlank()) throw NotBoundException()
        if (cUserId.isBlank()) throw XiaomiException("缺少 cUserId，请重新扫码绑定设备")
        val media = "application/json; charset=UTF-8".toMediaType()
        val req = Request.Builder()
            .url(Constants.ICCC_BASE + path)
            .post(body.toString().toRequestBody(media))
            .header("Content-Type", "application/json; charset=UTF-8")
            .header("User-Agent", Constants.UA_HTTP)
            .header("Cookie", "serviceToken=${auth.serviceToken};cUserId=$cUserId")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw XiaomiException("ICCC $path HTTP ${resp.code}")
            val text = resp.body?.string() ?: ""
            val d = runCatching { parseJsonObject(text) }.getOrNull()
                ?: throw XiaomiException("ICCC $path 返回非 JSON")
            if (d.long("code") == 401L) throw AuthExpiredException()
            return d
        }
    }

    suspend fun getCarList(auth: XiaomiAuth): JsonObject = apiCall(
        "/clientbusiness/IcccUserAuthService/getUserCarListV3",
        buildJsonObject {
            put("viewList", buildJsonArray { Constants.CAR_VIEW_LIST.forEach { add(JsonPrimitive(it)) } })
        },
        auth
    )

    suspend fun getTripMonths(auth: XiaomiAuth, vid: String): JsonObject = apiCall(
        "/trip/queryTripMonths", buildJsonObject { put("vid", vid) }, auth
    )

    suspend fun getMonthStats(auth: XiaomiAuth, vid: String, month: String): JsonObject = apiCall(
        "/trip/queryMonthStats", buildJsonObject { put("vid", vid); put("month", month) }, auth
    )

    suspend fun getDataPage(auth: XiaomiAuth, vid: String): JsonObject = apiCall(
        "/trip/dataPage", buildJsonObject { put("vid", vid) }, auth
    )

    suspend fun getTripList(auth: XiaomiAuth, vid: String, beginDate: String): JsonObject = apiCall(
        "/trip/list",
        buildJsonObject {
            put("vid", vid)
            put("direction", 1)
            if (beginDate.isNotBlank()) put("beginDate", beginDate)
        },
        auth
    )

    suspend fun getTripDetail(auth: XiaomiAuth, vid: String, tripId: String): JsonObject = apiCall(
        "/trip/detail", buildJsonObject { put("vid", vid); put("tripId", tripId) }, auth
    )

    suspend fun getTripTrack(auth: XiaomiAuth, vid: String, tripId: String): JsonObject = apiCall(
        "/trip/track", buildJsonObject { put("vid", vid); put("tripId", tripId) }, auth
    )

    suspend fun getChargeMonths(auth: XiaomiAuth, vid: String): JsonObject = apiCall(
        "/data-stats/charging/queryMonths", buildJsonObject { put("vid", vid) }, auth
    )

    suspend fun getChargeList(auth: XiaomiAuth, vid: String, beginMonth: String): JsonObject = apiCall(
        "/data-stats/charging/chargeList",
        buildJsonObject {
            put("vid", vid)
            put("direction", 1)
            if (beginMonth.isNotBlank()) put("beginMonth", beginMonth)
        },
        auth
    )

    suspend fun getParkingSpot(auth: XiaomiAuth, vid: String): JsonObject = apiCall(
        "/datasync/widget/parking-spot/query", buildJsonObject { put("vid", vid) }, auth
    )

    suspend fun getRefreshResults(auth: XiaomiAuth, vid: String): JsonObject = apiCall(
        "/clientbusiness/IcccCarControlService/refreshResults",
        buildJsonObject {
            put("vid", vid)
            put("iids", buildJsonArray { Constants.REFRESH_IIDS.forEach { add(JsonPrimitive(it)) } })
        },
        auth
    )

    fun decodeVid(car: JsonObject): String {
        val direct = car.str("vid")
        if (!direct.isNullOrBlank()) return direct
        val encoded = car.str("encodeVin") ?: return ""
        if (encoded.isBlank()) return ""
        return runCatching {
            val bytes = Base64.getDecoder().decode(encoded)
            String(bytes, Charsets.UTF_8)
        }.recoverCatching {
            val bytes = Base64.getUrlDecoder().decode(encoded)
            String(bytes, Charsets.UTF_8)
        }.getOrDefault("")
    }

    fun parseElement(text: String): JsonElement = json.parseToJsonElement(text)
}
