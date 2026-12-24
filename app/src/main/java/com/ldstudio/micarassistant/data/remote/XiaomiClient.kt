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
        /** 整个跳转链路累计的 Cookie，用于后续请求携带 */
        val cookies: Map<String, String>,
        /** 仅最后一次响应的 Set-Cookie，与网页版 fetch 自动跟随后的 headers 行为一致 */
        val finalCookies: Map<String, String>
    )

    private val lpClient: OkHttpClient by lazy {
        client.newBuilder()
            .readTimeout(55, TimeUnit.SECONDS)
            .callTimeout(58, TimeUnit.SECONDS)
            .build()
    }

    internal fun parseCookieHeader(raw: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (part in raw.split(';')) {
            val idx = part.indexOf('=')
            if (idx > 0) out[part.substring(0, idx).trim()] = part.substring(idx + 1).trim()
        }
        return out
    }

    /** 优先选择长 ID（字母数字混合或较长），避免把 passToken 里的短数字 uid 当作 cUserId */
    internal fun pickLongId(vararg candidates: String?): String {
        val list = candidates.mapNotNull { it?.trim() }.filter { it.isNotEmpty() }
        if (list.isEmpty()) return ""
        return list.firstOrNull { it.any { ch -> !ch.isDigit() } }
            ?: list.maxByOrNull { it.length }
            ?: ""
    }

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
        initialCookies: Map<String, String> = emptyMap(),
        httpClient: OkHttpClient = client
    ): HttpResult {
        val cookies = LinkedHashMap<String, String>()
        initialCookies.forEach { (k, v) -> cookies[k] = v }
        headers["Cookie"]?.let { cookies.putAll(parseCookieHeader(it)) }
        val baseHeaders = headers.filterKeys { it != "Cookie" }
        var current = url
        var hops = 0
        while (hops < 8) {
            val hb = baseHeaders.toMutableMap()
            if (cookies.isNotEmpty()) {
                hb["Cookie"] = cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
            }
            val req = Request.Builder().url(current).get().apply {
                hb.forEach { (k, v) -> header(k, v) }
            }.build()
            var hopCookies: Map<String, String> = emptyMap()
            httpClient.newCall(req).execute().use { resp ->
                hopCookies = parseSetCookies(resp.headers("Set-Cookie"))
                cookies.putAll(hopCookies)
                val loc = resp.header("Location")
                if (resp.code in 300..399 && !loc.isNullOrBlank()) {
                    current = current.toHttpUrl().resolve(loc)?.toString()
                        ?: throw XiaomiException("登录跳转地址无效")
                    hops++
                    return@use
                }
                return HttpResult(resp.code, resp.body?.string() ?: "", cookies, hopCookies)
            }
            // 只有发生重定向才会走到这里
        }
        throw XiaomiException("登录跳转过多次")
    }

    private fun passportHeaders(deviceId: String): Map<String, String> = mapOf(
        "User-Agent" to Constants.UA_PASSPORT,
        "Content-Type" to "application/x-www-form-urlencoded",
        "Accept" to "*/*",
        "Cookie" to "deviceId=$deviceId"
    )

    /**
     * 与网页版 qrInit 完全一致的 URL：
     * 网页版把已编码的 `%3Fsid%3D...%26_json%3Dtrue` 交给 URLSearchParams 再编码一次，
     * 最终发出 `qs=%253Fsid%253D...%2526_json%253Dtrue`。毫秒时间戳 _dc 由调用方传入。
     */
    internal fun buildQrInitUrl(dc: Long): String =
        "https://account.xiaomi.com/longPolling/loginUrl".toHttpUrl().newBuilder()
            .addQueryParameter("_qrsize", "480")
            .addQueryParameter("qs", "%3Fsid%3D${Constants.SID}%26_json%3Dtrue")
            .addQueryParameter("callback", Constants.CALLBACK)
            .addQueryParameter("_hasLogo", "false")
            .addQueryParameter("sid", Constants.SID)
            .addQueryParameter("serviceParam", "")
            .addQueryParameter("_locale", "zh_CN")
            .addQueryParameter("_dc", dc.toString())
            .build()
            .toString()

    suspend fun qrInit(): QrInit {
        val deviceId = "an_" + UUID.randomUUID().toString().replace("-", "")
        val url = buildQrInitUrl(System.currentTimeMillis())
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
        // 长轮询会被服务端挂起约 1 分钟，用独立的短超时客户端，超时后由上层继续轮询
        val res = getFollow(
            lpUrl,
            passportHeaders(deviceId),
            mapOf("deviceId" to deviceId),
            httpClient = lpClient
        )
        if (res.status != 200) return QrPollResult(false)
        val d = runCatching { parseJsonObject(res.body) }.getOrNull() ?: return QrPollResult(false)
        val location = d.str("location")
        if (location.isNullOrBlank()) return QrPollResult(false)

        val loc = getFollow(
            location,
            mapOf(
                "User-Agent" to Constants.UA_PASSPORT,
                "Content-Type" to "application/x-www-form-urlencoded",
                "Accept" to "*/*"
            ),
            mapOf("deviceId" to deviceId)
        )
        // 优先最终回调响应的 Cookie；cUserId 取最长/非纯数字的长 ID，避免误用短 uid
        val finalCookies = loc.finalCookies
        val serviceToken = finalCookies["${Constants.SID}_serviceToken"]
            ?: finalCookies["serviceToken"]
            ?: loc.cookies["${Constants.SID}_serviceToken"]
            ?: loc.cookies["serviceToken"]
            ?: ""
        val cUserId = pickLongId(
            d.str("cUserId"),
            finalCookies["cUserId"],
            loc.cookies["cUserId"]
        )
        val auth = XiaomiAuth(
            passToken = d.str("passToken") ?: loc.cookies["passToken"] ?: "",
            userId = d.str("userId") ?: "",
            ssecurity = d.str("ssecurity") ?: "",
            serviceToken = serviceToken,
            cUserId = cUserId,
            xiaomiUserId = cUserId,
            ph = finalCookies["${Constants.SID}_ph"] ?: loc.cookies["${Constants.SID}_ph"] ?: "",
            slh = finalCookies["${Constants.SID}_slh"] ?: loc.cookies["${Constants.SID}_slh"] ?: "",
            deviceId = deviceId,
            mobileId = UUID.randomUUID().toString()
        )
        if (serviceToken.isBlank()) throw XiaomiException("扫码成功但未拿到 serviceToken")
        if (cUserId.isBlank()) throw XiaomiException("扫码成功但未拿到 cUserId，请重新扫码")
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
        val cookie = "passToken=${auth.passToken}; userId=${auth.userId}; deviceId=${auth.deviceId}"
        val headers = mapOf(
            "User-Agent" to Constants.UA_PASSPORT,
            "Accept" to "*/*",
            "Cookie" to cookie
        )
        val first = getFollow(url, headers)
        val d = parseJsonObject(first.body)
        val code = d.long("code") ?: 0L
        val location = d.str("location")
        if (code != 0L || location.isNullOrBlank()) {
            throw XiaomiException("passToken 失效(code=$code)，需重新扫码")
        }
        // 关键：跟随 location 时必须继续携带 passToken/userId/deviceId Cookie（与网页版一致），
        // 否则拿不到绑定该账号的 serviceToken，后续业务接口会全部 401。
        val loc = getFollow(location, headers)
        val c = loc.finalCookies.ifEmpty { loc.cookies }
        val newCUserId = pickLongId(auth.cUserId, c["cUserId"], d.str("cUserId"))
        return auth.copy(
            passToken = d.str("passToken") ?: c["passToken"] ?: loc.cookies["passToken"] ?: auth.passToken,
            serviceToken = c["${Constants.SID}_serviceToken"]
                ?: c["serviceToken"]
                ?: loc.cookies["${Constants.SID}_serviceToken"]
                ?: loc.cookies["serviceToken"]
                ?: auth.serviceToken,
            ssecurity = d.str("ssecurity") ?: auth.ssecurity,
            cUserId = newCUserId,
            xiaomiUserId = auth.xiaomiUserId.ifBlank { newCUserId },
            ph = c["${Constants.SID}_ph"] ?: loc.cookies["${Constants.SID}_ph"] ?: auth.ph,
            slh = c["${Constants.SID}_slh"] ?: loc.cookies["${Constants.SID}_slh"] ?: auth.slh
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
            .header("Accept", "*/*")
            .header("Cookie", "serviceToken=${auth.serviceToken};cUserId=$cUserId")
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw AuthExpiredException("小米登录态失效（HTTP 401），请重新扫码")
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
