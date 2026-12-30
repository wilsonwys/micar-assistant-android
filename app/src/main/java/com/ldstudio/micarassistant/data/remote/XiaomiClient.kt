package com.ldstudio.micarassistant.data.remote

import com.ldstudio.micarassistant.core.AdaptiveRequestPacer
import com.ldstudio.micarassistant.core.ApiTrace
import com.ldstudio.micarassistant.core.Constants
import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.core.PacerWait
import com.ldstudio.micarassistant.core.arr
import com.ldstudio.micarassistant.core.long
import com.ldstudio.micarassistant.core.obj
import com.ldstudio.micarassistant.core.str
import kotlinx.coroutines.CancellationException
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
        .build(),
    /** 自适应节流：每累计一批请求主动暂停，遇限流收紧批量阈值并等待后重试 */
    val pacer: AdaptiveRequestPacer = AdaptiveRequestPacer()
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private suspend fun paceApiCall(): PacerWait {
        val wait = pacer.beforeRequest()
        if (wait.waitedMs >= 500L && wait.reason != null) {
            Diag.log(
                "ICCC",
                "请求节流 等待 ${wait.waitedMs}ms（${wait.reason}） 批量阈值=${wait.batchLimit} 冷却=${wait.cooldownMs}ms"
            )
        }
        return wait
    }

    internal fun parseRetryAfterMs(raw: String?): Long? {
        val secs = raw?.trim()?.toLongOrNull() ?: return null
        if (secs <= 0L) return null
        return (secs * 1000L).coerceAtMost(60_000L)
    }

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

    /** 从按优先级排列的候选里取长 cUserId；保留候选顺序，短数字 uid 只在没有其他候选时兜底 */
    internal fun pickCUserId(candidates: List<String>): String = pickLongId(*candidates.toTypedArray())

    internal fun profileOf(auth: XiaomiAuth): ApiProfile =
        ApiProfile.fromKey(auth.apiProfile) ?: ApiProfile.WEB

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

    /** Passport 请求头；EUI 非空时附加（非扫码手动配置需要，留空则不发送） */
    internal fun passportHeaders(deviceId: String, eui: String = ""): Map<String, String> = buildMap {
        put("User-Agent", Constants.UA_PASSPORT)
        put("Content-Type", "application/x-www-form-urlencoded")
        put("Accept", "*/*")
        put("Cookie", "deviceId=$deviceId")
        if (eui.isNotBlank()) put("EUI", eui)
    }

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

    suspend fun qrInit(deviceId: String? = null, eui: String = ""): QrInit {
        // 有上次/已配置设备号时直接复用，避免每次扫码换号挤掉小米汽车 App；
        // 仅在没有历史设备号时随机生成一次，由调用方持久化供后续复用
        val resolvedDeviceId = deviceId?.trim().takeUnless { it.isNullOrBlank() }
            ?: ("an_" + UUID.randomUUID().toString().replace("-", ""))
        val url = buildQrInitUrl(System.currentTimeMillis())
        val req = Request.Builder().url(url).get().apply {
            passportHeaders(resolvedDeviceId, eui).forEach { (k, v) -> header(k, v) }
        }.build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw XiaomiException("获取二维码失败 HTTP ${resp.code}")
            val d = parseJsonObject(resp.body?.string() ?: "")
            val lp = d.str("lp") ?: throw XiaomiException("未返回长轮询地址")
            val qr = d.str("qr") ?: ""
            val loginUrl = d.str("loginUrl") ?: ""
            val timeout = d.long("timeout")?.toInt() ?: 300
            Diag.log("QR", "qrInit ok timeout=$timeout hasQr=${qr.isNotBlank()} hasLoginUrl=${loginUrl.isNotBlank()} device=${Diag.brief(resolvedDeviceId)} eui=${eui.isNotBlank()}")
            return QrInit(qr = qr, loginUrl = loginUrl, lp = lp, timeout = timeout, deviceId = resolvedDeviceId)
        }
    }

    suspend fun qrPoll(lpUrl: String, deviceId: String, eui: String = ""): QrPollResult {
        // 长轮询会被服务端挂起约 1 分钟，用独立的短超时客户端，超时后由上层继续轮询
        val res = getFollow(
            lpUrl,
            passportHeaders(deviceId, eui),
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
                "User-Agent" to Constants.UA_PASSPORT,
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
        // 但必须取账号绑定的长 ID（含非数字字符或更长），短数字 uid 会导致业务接口全部 401。
        // 其余来源（响应体 / 历史跳转 Cookie）作为 401 重试的备用候选。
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
        val cUserId = pickCUserId(candidates)

        Diag.log(
            "QR",
            "sts status=${loc.status} cookies=[${Diag.summarize(cookieBag)}] final=[${Diag.summarize(finalCookies)}] " +
                "tokenLen=${serviceToken.length} cUserIdLen=${cUserId.length} " +
                "cUserId候选=${candidates.map { Diag.brief(it) }} body=${loc.body.take(80)}"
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
            // 与 deviceId 保持一致：Android App 配置下同时用于 Cookie 与 mobileid 头，避免设备身份分裂
            mobileId = deviceId,
            eui = eui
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

    suspend fun refreshAuth(auth: XiaomiAuth, withClientSign: Boolean = true): XiaomiAuth {
        val url = "${Constants.ACCOUNT_BASE}/serviceLogin".toHttpUrl().newBuilder()
            .addQueryParameter("_json", "true")
            .addQueryParameter("appName", Constants.APP_PACKAGE)
            .addQueryParameter("sid", Constants.SID)
            .addQueryParameter("_locale", "zh_CN")
            .build()
            .toString()
        // 与网页版一致：续期只使用本次扫码生成的独立设备号。
        // 不能用账号设备列表里小米汽车 App 的设备号续期，否则同设备同账号会话会被替换，把小米汽车 App 顶下线。
        val refreshDeviceId = auth.deviceId
        val cookie = "passToken=${auth.passToken}; userId=${auth.userId}; deviceId=$refreshDeviceId"
        val headers = buildMap {
            putAll(passportHeaders(refreshDeviceId, auth.eui))
            put("Cookie", cookie)
        }
        val first = getFollow(url, headers)
        val d = parseJsonObject(first.body)
        val code = d.long("code") ?: 0L
        var location = d.str("location")
        if (code != 0L || location.isNullOrBlank()) {
            Diag.log("AUTH", "serviceLogin code=$code location=空")
            throw XiaomiException("passToken 失效(code=$code)，需重新扫码")
        }
        // 手机 App 式续期会在 sts 地址上附加 clientSign；网页版续期不带 clientSign。
        // 两套请求配置各自配套：Android 配置带 clientSign，网页配置不带。
        val nonce = d.str("nonce") ?: ""
        val ssec = d.str("ssecurity") ?: auth.ssecurity
        if (withClientSign && nonce.isNotBlank() && ssec.isNotBlank()) {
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
            "refresh deviceId=${Diag.brief(refreshDeviceId)} code=$code clientSign=${withClientSign && nonce.isNotBlank()} " +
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

    /**
     * 查询小米账号常用设备列表（扫码成功、拿到 passToken 后调用）。
     * 用于在扫码后让用户选择「当前登录小米汽车 App 的那台手机」，以同一 deviceId 完成绑定。
     */
    suspend fun fetchDeviceList(auth: XiaomiAuth): List<XiaomiDeviceOption> {
        if (auth.passToken.isBlank() || auth.userId.isBlank()) return emptyList()
        val url = "https://account.xiaomi.com/v3/device/user/list".toHttpUrl().newBuilder()
            .addQueryParameter("userId", auth.userId)
            .addQueryParameter("page", "1")
            .addQueryParameter("pageSize", "50")
            .addQueryParameter("_locale", "zh_CN")
            .build()
            .toString()
        val headers = buildMap {
            putAll(passportHeaders(auth.deviceId, auth.eui))
            put("Cookie", "passToken=${auth.passToken}; userId=${auth.userId}; deviceId=${auth.deviceId}")
        }
        return try {
            val res = getFollow(url, headers)
            val options = parseDeviceOptions(res.body)
            Diag.log("AUTH", "deviceList status=${res.status} count=${options.size}")
            options
        } catch (e: Exception) {
            Diag.log("AUTH", "deviceList 失败 ${e.message}")
            emptyList()
        }
    }

    internal fun parseDeviceOptions(body: String): List<XiaomiDeviceOption> {
        val d = runCatching { parseJsonObject(body) }.getOrNull() ?: return emptyList()
        val records = d.obj("data")?.arr("records") ?: d.arr("records") ?: return emptyList()
        return records.filterIsInstance<JsonObject>().mapNotNull { rec ->
            val id = rec.str("deviceId")?.trim().orEmpty()
            if (id.isBlank()) return@mapNotNull null
            val name = listOfNotNull(
                rec.str("deviceName"), rec.str("name"), rec.str("alias"),
                rec.str("modelName"), rec.str("model")
            ).firstOrNull { it.isNotBlank() } ?: "未知设备"
            val model = listOfNotNull(rec.str("modelName"), rec.str("model")).firstOrNull { it.isNotBlank() } ?: ""
            val online = rec.str("isOnline") == "1" || rec.str("online") == "1" ||
                rec.str("status") == "1" || rec.str("active") == "1"
            XiaomiDeviceOption(deviceId = id, name = name, model = model, online = online)
        }.distinctBy { it.deviceId }
    }

    /** 以选中的设备身份重新换取 serviceToken，确保登录、续期与业务会话使用同一个 deviceId/mobileId */
    suspend fun bindDeviceIdentity(auth: XiaomiAuth, targetDeviceId: String): XiaomiAuth {
        val finalDeviceId = targetDeviceId.ifBlank { auth.deviceId }
        if (finalDeviceId.isBlank()) return auth
        if (finalDeviceId == auth.deviceId && finalDeviceId == auth.mobileId) return auth
        val switched = auth.copy(deviceId = finalDeviceId, mobileId = finalDeviceId)
        // 设备号未变但 mobileId 不一致时，仅对齐身份即可，无需额外续期
        if (finalDeviceId == auth.deviceId) {
            Diag.log("AUTH", "bindDeviceIdentity 对齐 mobileId=${Diag.brief(finalDeviceId)}")
            return switched
        }
        val refreshed = refreshAuth(switched, withClientSign = false)
        Diag.log(
            "AUTH",
            "bindDeviceIdentity device=${Diag.brief(finalDeviceId)} " +
                "token ${Diag.brief(auth.serviceToken)} -> ${Diag.brief(refreshed.serviceToken)}"
        )
        return refreshed.copy(deviceId = finalDeviceId, mobileId = finalDeviceId)
    }

    /**
     * 构造业务请求头。两套配置必须各自内部一致：
     * - [ApiProfile.WEB]：与网页版完全一致，Runner/iOS UA + 仅 serviceToken/cUserId，不带设备头；
     * - [ApiProfile.ANDROID_APP]：okhttp Android UA + Android 设备头（型号/系统/版本与登录 UA 同一套）。
     * 混用 iOS UA 与 Android 设备头会被 ICCC 网关判定为异常请求并返回 401。
     */
    internal fun buildApiHeaders(auth: XiaomiAuth, profile: ApiProfile): Map<String, String> {
        val cUserId = auth.xiaomiUserId.ifBlank { auth.cUserId }
        val mobileId = auth.mobileId.ifBlank { auth.deviceId }
        return when (profile) {
            ApiProfile.WEB -> linkedMapOf(
                "Content-Type" to "application/json; charset=UTF-8",
                "User-Agent" to Constants.UA_HTTP,
                "Cookie" to "serviceToken=${auth.serviceToken};cUserId=$cUserId"
            )
            ApiProfile.ANDROID_APP -> {
                val cookie = buildList {
                    add("serviceToken=${auth.serviceToken}")
                    add("cUserId=$cUserId")
                    if (mobileId.isNotBlank()) add("mobileId=$mobileId")
                    if (auth.ph.isNotBlank()) add("ph=${auth.ph}")
                    if (auth.slh.isNotBlank()) add("slh=${auth.slh}")
                    if (auth.ssecurity.isNotBlank()) add("ssecurity=${auth.ssecurity}")
                }.joinToString(";")
                linkedMapOf(
                    "Content-Type" to "application/json; charset=UTF-8",
                    "User-Agent" to Constants.UA_ANDROID_HTTP,
                    "Accept" to "application/json, text/plain, */*",
                    "Accept-Language" to "zh-CN",
                    "Cookie" to cookie,
                    "request-source" to "app",
                    "mobileid" to mobileId,
                    "deviceostype" to "android",
                    "devicevendor" to "Xiaomi",
                    "devicemodel" to Constants.DEVICE_MODEL,
                    "deviceosversion" to Constants.DEVICE_OS_VERSION,
                    "androidsdkversion" to Constants.ANDROID_SDK,
                    "deviceappversion" to Constants.APP_VERSION,
                    "deviceappversionname" to Constants.APP_VERSION,
                    "deviceappversioncode" to Constants.APP_VERSION_CODE,
                    "devicereleasechannel" to "1",
                    "devicepackagetype" to "1"
                )
            }
        }
    }

    suspend fun apiCall(path: String, body: JsonObject, auth: XiaomiAuth): JsonObject {
        val pace = paceApiCall()
        val startedNs = System.nanoTime()
        fun durationMs(): Long = (System.nanoTime() - startedNs) / 1_000_000L

        val cUserId = auth.xiaomiUserId.ifBlank { auth.cUserId }
        if (auth.serviceToken.isBlank()) throw NotBoundException()
        if (cUserId.isBlank()) throw XiaomiException("缺少 cUserId，请重新扫码绑定设备")
        val profile = profileOf(auth)
        val mobileId = auth.mobileId.ifBlank { auth.deviceId }
        val media = "application/json; charset=UTF-8".toMediaType()
        val headers = buildApiHeaders(auth, profile)
        val req = Request.Builder()
            .url(Constants.ICCC_BASE + path)
            .post(body.toString().toRequestBody(media))
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .build()
        try {
            return client.newCall(req).execute().use { resp ->
                if (resp.code == 401) {
                    val snippet = resp.body?.string()?.take(240) ?: ""
                    Diag.log(
                        "ICCC",
                        "HTTP 401 $path profile=${profile.key} cUserId=${Diag.brief(cUserId)} " +
                            "token=${Diag.brief(auth.serviceToken)} tokenLen=${auth.serviceToken.length} " +
                            "mobileId=${Diag.brief(mobileId)} body=${Diag.sanitize(snippet)}"
                    )
                    ApiTrace.record(path, ApiTrace.OUTCOME_AUTH, durationMs(), pace.waitedMs, "HTTP 401")
                    throw AuthExpiredException("小米登录态失效（HTTP 401），请重新扫码")
                }
                if (!resp.isSuccessful) {
                    val snippet = resp.body?.string()?.take(240) ?: ""
                    if (resp.code == 429 || resp.code == 503 || isRateLimitSignal(resp.code.toLong(), snippet)) {
                        val retryAfter = parseRetryAfterMs(resp.header("Retry-After"))
                        val waitMs = pacer.onRateLimited(retryAfter)
                        val msg = "HTTP ${resp.code} 接口限流/繁忙，已降速并等待 ${waitMs}ms 后重试"
                        Diag.log("ICCC", "$msg $path profile=${profile.key} 批量阈值=${pacer.snapshot().batchLimit} body=${Diag.sanitize(snippet)}")
                        ApiTrace.record(path, ApiTrace.OUTCOME_RATE_LIMIT, durationMs(), pace.waitedMs, "$msg ${Diag.sanitize(snippet)}")
                        throw RateLimitException(path, msg, retryAfter)
                    }
                    Diag.log("ICCC", "HTTP ${resp.code} $path profile=${profile.key} body=${Diag.sanitize(snippet)}")
                    ApiTrace.record(
                        path,
                        ApiTrace.OUTCOME_HTTP_ERROR,
                        durationMs(),
                        pace.waitedMs,
                        "HTTP ${resp.code} ${Diag.sanitize(snippet)}"
                    )
                    throw httpStatusError(path, resp.code)
                }
                val text = resp.body?.string() ?: ""
                val d = runCatching { parseJsonObject(text) }.getOrNull()
                    ?: run {
                        ApiTrace.record(path, ApiTrace.OUTCOME_ERROR, durationMs(), pace.waitedMs, "返回非 JSON")
                        throw XiaomiException("ICCC $path 返回非 JSON")
                    }
                if (d.long("code") == 401L) {
                    Diag.log("ICCC", "code=401 $path profile=${profile.key} body=${Diag.sanitize(text.take(240))}")
                    ApiTrace.record(path, ApiTrace.OUTCOME_AUTH, durationMs(), pace.waitedMs, "code=401")
                    throw AuthExpiredException()
                }
                val bizError = apiBusinessError(path, d)
                if (bizError != null) {
                    if (bizError.rateLimited) {
                        val waitMs = pacer.onRateLimited()
                        val detail = "业务限流 code=${bizError.code} 降速并等待 ${waitMs}ms：${Diag.sanitize(bizError.detail)}"
                        Diag.log(
                            "ICCC",
                            "接口限流/繁忙 $path profile=${profile.key} $detail 批量阈值=${pacer.snapshot().batchLimit} " +
                                "body=${Diag.sanitize(text.take(200))}"
                        )
                        ApiTrace.record(path, ApiTrace.OUTCOME_RATE_LIMIT, durationMs(), pace.waitedMs, detail)
                    } else {
                        Diag.log(
                            "ICCC",
                            "业务错误 $path profile=${profile.key} code=${bizError.code} " +
                                "msg=${Diag.sanitize(bizError.detail)} body=${Diag.sanitize(text.take(200))}"
                        )
                        ApiTrace.record(
                            path,
                            ApiTrace.OUTCOME_BIZ_ERROR,
                            durationMs(),
                            pace.waitedMs,
                            "code=${bizError.code} ${Diag.sanitize(bizError.detail)}"
                        )
                    }
                    throw bizError
                }
                pacer.onSuccess()
                if (path.endsWith("getUserCarListV3")) {
                    Diag.log("ICCC", "getUserCarListV3 OK profile=${profile.key} code=${d.str("code")}")
                }
                ApiTrace.record(
                    path,
                    ApiTrace.OUTCOME_OK,
                    durationMs(),
                    pace.waitedMs,
                    "code=${d.str("code") ?: "0"} bytes=${text.length}"
                )
                d
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: AuthExpiredException) {
            throw e
        } catch (e: RateLimitException) {
            throw e
        } catch (e: RetryableApiException) {
            throw e
        } catch (e: ApiBusinessException) {
            throw e
        } catch (e: NotBoundException) {
            throw e
        } catch (e: Exception) {
            Diag.log("ICCC", "请求异常 $path profile=${profile.key} ${Diag.sanitize(e.message ?: e.javaClass.simpleName)}")
            ApiTrace.record(
                path,
                ApiTrace.OUTCOME_ERROR,
                durationMs(),
                pace.waitedMs,
                "${e.javaClass.simpleName}: ${e.message ?: ""}"
            )
            throw e
        }
    }

    /**
     * 注册本会话设备（Android App 配置下部分 ICCC 接口要求先注册）。
     * 只使用本次扫码生成的独立 mobileId/deviceId，不读取也不使用小米汽车 App 的设备号，避免互相顶登录。
     */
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
                    put("deviceAppVersion", Constants.APP_VERSION)
                    put("deviceModel", Constants.DEVICE_MODEL)
                    put("deviceOsType", "android")
                    put("deviceOsVersion", Constants.DEVICE_OS_VERSION)
                    put("deviceVendor", "Xiaomi")
                },
                auth.copy(apiProfile = ApiProfile.ANDROID_APP.key)
            )
            val ok = (resp.long("code") ?: 0L) == 0L
            Diag.log("AUTH", "loginDevice code=${resp.str("code")} ok=$ok")
            ok
        } catch (e: Exception) {
            Diag.log("AUTH", "loginDevice 失败 ${e.message}")
            false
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

    suspend fun getRefreshResults(
        auth: XiaomiAuth,
        vid: String,
        iids: List<String> = Constants.REFRESH_IIDS
    ): JsonObject = apiCall(
        "/clientbusiness/IcccCarControlService/refreshResults",
        buildJsonObject {
            put("vid", vid)
            put("iids", buildJsonArray { iids.forEach { add(JsonPrimitive(it)) } })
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

/**
 * 识别 HTTP 200 但业务失败（code 非 0）的响应，避免被上层当成“空数据”静默吞掉。
 * 兼容少数接口以 code=200 且携带 data 表示成功；401 单独由调用方转登录态失效。
 */
internal fun apiBusinessError(path: String, body: JsonObject): ApiBusinessException? {
    val code = body.long("code") ?: return null
    if (code == 0L || code == 401L) return null
    val dataEl = body["data"]
    val hasData = dataEl != null && dataEl !is kotlinx.serialization.json.JsonNull
    if (code == 200L && hasData) return null
    val msg = body.str("message") ?: body.str("msg") ?: body.str("errMsg") ?: ""
    return ApiBusinessException(path, code, msg)
}
