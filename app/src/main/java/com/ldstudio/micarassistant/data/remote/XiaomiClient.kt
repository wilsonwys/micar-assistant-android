package com.ldstudio.micarassistant.data.remote

import com.ldstudio.micarassistant.core.Constants
import com.ldstudio.micarassistant.core.DeviceProfile
import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.core.arr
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
import java.security.MessageDigest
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
        "User-Agent" to DeviceProfile.passportUa,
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
        // 使用本机固定设备号，并在设备列表中优先匹配本机，与真实手机登录一致
        val deviceId = DeviceProfile.localDeviceId()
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
            Diag.log("QR", "qrInit ok timeout=$timeout hasQr=${qr.isNotBlank()} hasLoginUrl=${loginUrl.isNotBlank()}")
            Diag.log("DEVICE", DeviceProfile.summary())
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
        if (res.status != 200) {
            Diag.log("QR", "lp status=${res.status}")
            return QrPollResult(false)
        }
        val d = runCatching { parseJsonObject(res.body) }.getOrNull()
        if (d == null) {
            Diag.log("QR", "lp 非 JSON: ${res.body.take(80)}")
            return QrPollResult(false)
        }
        val location = d.str("location")
        if (location.isNullOrBlank()) return QrPollResult(false)
        Diag.log("QR", "已扫码，location=${location.substringBefore('?')} keys=${d.keys}")

        // 与参考实现一致：像会话一样把 lp 响应里的 Cookie 一并带到后续跳转
        val seedCookies = LinkedHashMap<String, String>(res.cookies)
        seedCookies["deviceId"] = deviceId
        val loc = getFollow(
            location,
            mapOf(
                "User-Agent" to DeviceProfile.passportUa,
                "Content-Type" to "application/x-www-form-urlencoded",
                "Accept" to "*/*"
            ),
            seedCookies
        )
        val finalCookies = loc.finalCookies
        val cookieBag = loc.cookies
        val bodyObj = runCatching { parseJsonObject(loc.body) }.getOrNull()
        fun bodyField(name: String): String =
            bodyObj?.str(name)?.takeIf { it.isNotBlank() }
                ?: bodyObj?.obj("data")?.str(name)?.takeIf { it.isNotBlank() }
                ?: ""

        val serviceToken = finalCookies["${Constants.SID}_serviceToken"]
            ?: finalCookies["serviceToken"]
            ?: cookieBag["${Constants.SID}_serviceToken"]
            ?: cookieBag["serviceToken"]
            ?: bodyField("serviceToken")
            ?: ""

        // 与网页版优先级一致：最终回调响应的 cUserId Cookie 优先，其次 lp 响应的 cUserId；
        // 其余来源（响应体 / 历史跳转 Cookie）作为 401 重试的备用候选，不做启发式猜测。
        val candidates = mutableListOf<String>()
        listOf(
            finalCookies["cUserId"],
            d.str("cUserId"),
            bodyField("xiaomiUserId"),
            bodyField("cUserId"),
            cookieBag["cUserId"]
        ).forEach { v ->
            if (!v.isNullOrBlank() && !candidates.contains(v)) candidates.add(v)
        }
        val cUserId = candidates.firstOrNull() ?: ""

        Diag.log(
            "QR",
            "sts status=${loc.status} cookies=[${Diag.summarize(cookieBag)}] final=[${Diag.summarize(finalCookies)}] " +
                "token=${Diag.brief(serviceToken)} cUserId候选=${candidates.map { Diag.brief(it) }} body=${loc.body.take(80)}"
        )

        val auth = XiaomiAuth(
            passToken = d.str("passToken") ?: cookieBag["passToken"] ?: bodyField("passToken") ?: "",
            userId = d.str("userId") ?: bodyField("userId") ?: "",
            ssecurity = d.str("ssecurity") ?: bodyField("ssecurity") ?: "",
            serviceToken = serviceToken,
            cUserId = cUserId,
            xiaomiUserId = cUserId,
            cUserIdAlt = candidates.drop(1),
            ph = finalCookies["${Constants.SID}_ph"] ?: cookieBag["${Constants.SID}_ph"] ?: "",
            slh = finalCookies["${Constants.SID}_slh"] ?: cookieBag["${Constants.SID}_slh"] ?: "",
            deviceId = deviceId,
            mobileId = UUID.randomUUID().toString()
        )
        if (serviceToken.isBlank()) throw XiaomiException("扫码成功但未拿到 serviceToken")
        if (cUserId.isBlank()) throw XiaomiException("扫码成功但未拿到 cUserId，请重新扫码")
        return QrPollResult(true, auth)
    }

    /** 续期客户端签名：Base64(SHA1("nonce=<nonce>&<ssecurity>"))，与手机 App 抓包一致 */
    internal fun computeClientSign(nonce: String, ssecurity: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest("nonce=$nonce&$ssecurity".toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(digest)
    }

    suspend fun refreshAuth(auth: XiaomiAuth): XiaomiAuth {
        val url = "${Constants.ACCOUNT_BASE}/serviceLogin".toHttpUrl().newBuilder()
            .addQueryParameter("_json", "true")
            .addQueryParameter("appName", Constants.APP_PACKAGE)
            .addQueryParameter("sid", Constants.SID)
            .addQueryParameter("_locale", "zh_CN")
            .build()
            .toString()
        // 续期绑定设备：优先使用设备列表里的手机 App 设备号，没有则回退登录会话设备号
        val refreshDeviceId = auth.phoneDeviceId.ifBlank { auth.deviceId }
        val cookie = "passToken=${auth.passToken}; userId=${auth.userId}; deviceId=$refreshDeviceId"
        val headers = mapOf(
            "User-Agent" to DeviceProfile.passportUa,
            "Content-Type" to "application/x-www-form-urlencoded",
            "Accept" to "*/*",
            "Cookie" to cookie
        )
        val first = getFollow(url, headers)
        val d = parseJsonObject(first.body)
        val code = d.long("code") ?: 0L
        var location = d.str("location")
        if (code != 0L || location.isNullOrBlank()) {
            Diag.log("AUTH", "serviceLogin code=$code location=空")
            throw XiaomiException("passToken 失效(code=$code)，需重新扫码")
        }
        // 手机 App 式续期会在 sts 地址上附加 clientSign
        val nonce = d.str("nonce") ?: ""
        val ssec = d.str("ssecurity") ?: auth.ssecurity
        if (nonce.isNotBlank() && ssec.isNotBlank()) {
            runCatching {
                location = location!!.toHttpUrl().newBuilder()
                    .addQueryParameter("clientSign", computeClientSign(nonce, ssec))
                    .build()
                    .toString()
            }
        }
        // 关键：跟随 location 时必须继续携带 passToken/userId/deviceId Cookie（与网页版一致），
        // 否则拿不到绑定该账号的 serviceToken，后续业务接口会全部 401。
        val loc = getFollow(location!!, headers)
        val c = loc.finalCookies.ifEmpty { loc.cookies }
        val newToken = c["${Constants.SID}_serviceToken"]
            ?: c["serviceToken"]
            ?: loc.cookies["${Constants.SID}_serviceToken"]
            ?: loc.cookies["serviceToken"]
            ?: auth.serviceToken
        val candidate = listOfNotNull(c["cUserId"], d.str("cUserId")).filter { it.isNotBlank() }
        val newCUserId = auth.cUserId.ifBlank { candidate.firstOrNull() ?: "" }
        Diag.log(
            "AUTH",
            "refresh deviceId=${Diag.brief(refreshDeviceId)} code=$code clientSign=${nonce.isNotBlank()} " +
                "token ${Diag.brief(auth.serviceToken)} -> ${Diag.brief(newToken)} cUserId=${Diag.brief(newCUserId)}"
        )
        return auth.copy(
            passToken = d.str("passToken") ?: c["passToken"] ?: loc.cookies["passToken"] ?: auth.passToken,
            serviceToken = newToken,
            ssecurity = d.str("ssecurity") ?: auth.ssecurity,
            cUserId = newCUserId,
            xiaomiUserId = auth.xiaomiUserId.ifBlank { newCUserId },
            cUserIdAlt = (auth.cUserIdAlt + candidate.filter { it != newCUserId }).distinct(),
            ph = c["${Constants.SID}_ph"] ?: loc.cookies["${Constants.SID}_ph"] ?: auth.ph,
            slh = c["${Constants.SID}_slh"] ?: loc.cookies["${Constants.SID}_slh"] ?: auth.slh
        )
    }

    /** 查询小米账号设备列表，取手机 App 的设备号（续期 token 绑定该设备） */
    suspend fun fetchPhoneDeviceId(auth: XiaomiAuth): String {
        if (auth.passToken.isBlank() || auth.userId.isBlank()) return ""
        return try {
            val url = "https://account.xiaomi.com/v3/device/user/list".toHttpUrl().newBuilder()
                .addQueryParameter("userId", auth.userId)
                .addQueryParameter("page", "1")
                .addQueryParameter("pageSize", "20")
                .addQueryParameter("_locale", "zh_CN")
                .build()
                .toString()
            val headers = mapOf(
                "User-Agent" to DeviceProfile.passportUa,
                "Accept" to "*/*",
                "Cookie" to "passToken=${auth.passToken}; userId=${auth.userId}; deviceId=${auth.deviceId}"
            )
            val res = getFollow(url, headers)
            val d = runCatching { parseJsonObject(res.body) }.getOrNull() ?: return ""
            val records = d.obj("data")?.arr("records") ?: d.arr("records") ?: return ""
            val entries = records.filterIsInstance<JsonObject>()
            val ids = entries.mapNotNull { it.str("deviceId")?.takeIf { s -> s.isNotBlank() } }
            // 优先选择设备列表中型号与本机匹配的设备（即本机已安装的小米汽车 App 设备号）
            val selfMatch = entries.firstOrNull { rec ->
                val id = rec.str("deviceId") ?: return@firstOrNull false
                if (id == auth.deviceId || !id.startsWith("an_")) return@firstOrNull false
                listOfNotNull(rec.str("modelName"), rec.str("model"), rec.str("deviceName"))
                    .any { DeviceProfile.matchesDeviceName(it) }
            }?.str("deviceId")
            val pick = selfMatch
                ?: ids.firstOrNull { it != auth.deviceId && it.startsWith("an_") }
                ?: ids.firstOrNull { it != auth.deviceId }
                ?: ""
            Diag.log(
                "AUTH",
                "deviceList status=${res.status} count=${ids.size} selfMatch=${Diag.brief(selfMatch)} pick=${Diag.brief(pick)}"
            )
            pick
        } catch (e: Exception) {
            Diag.log("AUTH", "deviceList 失败 ${e.message}")
            ""
        }
    }

    /** 注册设备会话（部分 ICCC 接口要求先 loginDevice） */
    suspend fun loginDevice(auth: XiaomiAuth): Boolean {
        return try {
            val resp = apiCall(
                "/clientbusiness/IcccUserDeviceService/loginDevice",
                buildJsonObject {
                    put(
                        "infoBoxGroups",
                        buildJsonArray {
                            listOf("interact", "notice", "car", "chosen").forEach { add(JsonPrimitive(it)) }
                        }
                    )
                    put("pushType", "")
                    put("regId", "")
                    put("supportDuration", 1)
                    put("deviceAppVersion", DeviceProfile.appVersion)
                    put("deviceModel", DeviceProfile.model)
                    put("deviceOsType", "android")
                    put("deviceOsVersion", DeviceProfile.buildDisplay)
                    put("deviceVendor", DeviceProfile.deviceVendor)
                },
                auth
            )
            val ok = (resp.long("code") ?: 0L) == 0L
            Diag.log("AUTH", "loginDevice code=${resp.str("code")} ok=$ok")
            ok
        } catch (e: Exception) {
            Diag.log("AUTH", "loginDevice 失败 ${e.message}")
            false
        }
    }

    suspend fun apiCall(path: String, body: JsonObject, auth: XiaomiAuth): JsonObject {
        val cUserId = auth.xiaomiUserId.ifBlank { auth.cUserId }
        if (auth.serviceToken.isBlank()) throw NotBoundException()
        if (cUserId.isBlank()) throw XiaomiException("缺少 cUserId，请重新扫码绑定设备")
        val mobileId = auth.mobileId.ifBlank { auth.phoneDeviceId.ifBlank { auth.deviceId } }
        val cookie = buildList {
            add("serviceToken=${auth.serviceToken}")
            add("cUserId=$cUserId")
            if (mobileId.isNotBlank()) add("mobileId=$mobileId")
            if (auth.ph.isNotBlank()) add("ph=${auth.ph}")
            if (auth.slh.isNotBlank()) add("slh=${auth.slh}")
            if (auth.ssecurity.isNotBlank()) add("ssecurity=${auth.ssecurity}")
        }.joinToString(";")
        val media = "application/json; charset=UTF-8".toMediaType()
        val req = Request.Builder()
            .url(Constants.ICCC_BASE + path)
            .post(body.toString().toRequestBody(media))
            .header("Content-Type", "application/json; charset=UTF-8")
            .header("User-Agent", DeviceProfile.HTTP_UA)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "zh-CN")
            .header("Cookie", cookie)
            // 与手机 App / 公开参考实现一致的业务请求头
            .header("request-source", "app")
            .header("mobileid", mobileId)
            .header("deviceostype", "android")
            .header("devicevendor", DeviceProfile.deviceVendor)
            .header("devicemodel", DeviceProfile.model)
            .header("deviceosversion", DeviceProfile.buildDisplay)
            .header("androidsdkversion", DeviceProfile.androidSdk)
            .header("deviceappversion", DeviceProfile.appVersion)
            .header("deviceappversionname", DeviceProfile.appVersion)
            .header("deviceappversioncode", DeviceProfile.appVersionCode)
            .header("devicereleasechannel", "1")
            .header("devicepackagetype", "1")
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.code == 401) {
                val snippet = resp.body?.string()?.take(240) ?: ""
                Diag.log(
                    "ICCC",
                    "HTTP 401 $path cUserId=${Diag.brief(cUserId)} token=${Diag.brief(auth.serviceToken)} " +
                        "mobileId=${Diag.brief(mobileId)} body=${Diag.sanitize(snippet)}"
                )
                throw AuthExpiredException("小米登录态失效（HTTP 401），请重新扫码")
            }
            if (!resp.isSuccessful) {
                val snippet = resp.body?.string()?.take(240) ?: ""
                Diag.log("ICCC", "HTTP ${resp.code} $path body=${Diag.sanitize(snippet)}")
                throw XiaomiException("ICCC $path HTTP ${resp.code}")
            }
            val text = resp.body?.string() ?: ""
            val d = runCatching { parseJsonObject(text) }.getOrNull()
                ?: throw XiaomiException("ICCC $path 返回非 JSON")
            if (d.long("code") == 401L) {
                Diag.log("ICCC", "code=401 $path body=${Diag.sanitize(text.take(240))}")
                throw AuthExpiredException()
            }
            if (path.endsWith("getUserCarListV3")) Diag.log("ICCC", "getUserCarListV3 OK code=${d.str("code")}")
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
