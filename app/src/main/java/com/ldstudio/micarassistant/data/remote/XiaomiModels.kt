package com.ldstudio.micarassistant.data.remote

import kotlinx.serialization.Serializable

@Serializable
data class XiaomiAuth(
    val passToken: String = "",
    val userId: String = "",
    val ssecurity: String = "",
    val serviceToken: String = "",
    val cUserId: String = "",
    val xiaomiUserId: String = "",
    val ph: String = "",
    val slh: String = "",
    val deviceId: String = "",
    val mobileId: String = "",
    /** 备用 cUserId 候选（lp 响应 / 最终回调 Cookie / 响应体），401 时逐个尝试 */
    val cUserIdAlt: List<String> = emptyList(),
    /** 历史字段（早期版本保存的小米汽车 App 设备号），仅兼容旧凭据，当前不再使用 */
    val phoneDeviceId: String = "",
    /** 历史字段（是否调用过 loginDevice），仅兼容旧凭据，当前不再使用 */
    val deviceRegistered: Boolean = false,
    /** 业务请求配置：空 / web = 网页版最小请求；android = Android App 完整设备头（自动回退成功后记录） */
    val apiProfile: String = "",
    /** 非扫码手动配置时的 EUI 请求头（抓包获得；空则不发送） */
    val eui: String = ""
)

/** 账号常用设备列表中的一条记录（用于扫码后选择与小米汽车 App 一致的设备身份） */
data class XiaomiDeviceOption(
    val deviceId: String,
    val name: String,
    val model: String = "",
    val online: Boolean = false
)

/** ICCC 业务请求配置：两套配置各自内部一致，不能混用 UA 与设备头 */
enum class ApiProfile(val key: String) {
    /** 网页版配置：Runner/iOS UA + 仅 serviceToken/cUserId Cookie，不带任何设备头 */
    WEB("web"),
    /** Android App 配置：okhttp UA + Android 设备头 + 完整 Cookie */
    ANDROID_APP("android");

    companion object {
        fun fromKey(key: String?): ApiProfile? = entries.firstOrNull { it.key == key }
    }
}

data class QrInit(
    val qr: String,
    val loginUrl: String,
    val lp: String,
    val timeout: Int,
    val deviceId: String
)

data class QrPollResult(
    val scanned: Boolean,
    val auth: XiaomiAuth? = null
)

open class XiaomiException(message: String) : Exception(message)

/** 业务响应 code 非 0（HTTP 仍为 200）。常见于限流、系统繁忙或参数/权限错误 */
class ApiBusinessException(
    val path: String,
    val code: Long,
    val detail: String = "",
    /** 是否为限流/系统繁忙类可等待重试错误（由 code/文案识别） */
    val rateLimited: Boolean = isRateLimitSignal(code, detail)
) : XiaomiException(
    "接口返回错误 code=$code" + if (detail.isNotBlank()) "：$detail" else ""
)

/** 接口限流/频率限制（HTTP 429/503 或业务限流），等待冷却后再重试 */
class RateLimitException(
    val path: String,
    message: String,
    val retryAfterMs: Long? = null
) : XiaomiException(message)

/** 可安全重试的同步异常（已保留游标与待补队列，稍后继续） */
class SyncRetryableException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** 接口服务端临时异常（HTTP 5xx / 408），可交给重试与后台退避续跑 */
class RetryableApiException(message: String) : XiaomiException(message)

/** 将非成功 HTTP 状态映射为异常：408 与 5xx 可重试，其余按普通接口异常处理 */
internal fun httpStatusError(path: String, code: Int): XiaomiException =
    if (code == 408 || code in 500..599) {
        RetryableApiException("ICCC $path HTTP $code")
    } else {
        XiaomiException("ICCC $path HTTP $code")
    }

/**
 * 判断是否为限流/系统繁忙信号：HTTP 429/503，业务 code 429，或文案包含限流、频繁、稍后再试、繁忙等关键词。
 * 注意：只有明确属于可等待重试的语义才判为限流，普通参数/权限错误仍按业务错误处理。
 */
fun isRateLimitSignal(code: Long?, message: String?): Boolean {
    if (code == 429L || code == 503L) return true
    val text = message?.trim().orEmpty()
    if (text.isEmpty()) return false
    return Regex(
        "(?i)限流|限频|频繁|请求过多|稍后再试|稍后重试|稍后尝试|系统繁忙|服务繁忙|系统拥堵|too many|rate.?limit|try again later|busy"
    ).containsMatchIn(text)
}

class AuthExpiredException(message: String = "小米登录态失效，请重新扫码") : Exception(message)
class NotBoundException : Exception("未绑定小米账号，请先扫码登录")
