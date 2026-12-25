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
    val deviceRegistered: Boolean = false
)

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

class XiaomiException(message: String) : Exception(message)
class AuthExpiredException(message: String = "小米登录态失效，请重新扫码") : Exception(message)
class NotBoundException : Exception("未绑定小米账号，请先扫码登录")
