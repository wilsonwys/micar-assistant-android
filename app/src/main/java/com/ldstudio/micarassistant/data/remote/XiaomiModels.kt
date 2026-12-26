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
    val detail: String = ""
) : XiaomiException(
    "接口返回错误 code=$code" + if (detail.isNotBlank()) "：$detail" else ""
)

/** 可安全重试的同步异常（已保留游标与待补队列，稍后继续） */
class SyncRetryableException(message: String) : Exception(message)

class AuthExpiredException(message: String = "小米登录态失效，请重新扫码") : Exception(message)
class NotBoundException : Exception("未绑定小米账号，请先扫码登录")
