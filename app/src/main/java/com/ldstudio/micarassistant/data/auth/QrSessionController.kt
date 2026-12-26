package com.ldstudio.micarassistant.data.auth

import android.content.Context
import com.ldstudio.micarassistant.QrSessionService
import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.data.remote.QrInit
import com.ldstudio.micarassistant.data.remote.XiaomiAuth
import com.ldstudio.micarassistant.data.remote.XiaomiClient
import com.ldstudio.micarassistant.data.remote.XiaomiDeviceOption
import com.ldstudio.micarassistant.data.remote.XiaomiException
import com.ldstudio.micarassistant.data.secure.CredentialStore
import com.ldstudio.micarassistant.data.settings.SettingsRepository
import com.ldstudio.micarassistant.data.settings.UserSettings
import com.ldstudio.micarassistant.data.settings.pickPreferredDeviceId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

data class QrState(
    val active: Boolean = false,
    val loading: Boolean = false,
    val qrUrl: String = "",
    val loginUrl: String = "",
    val timeoutSec: Int = 300,
    val expiresAt: Long = 0L,
    val error: String? = null,
    val scanned: Boolean = false,
    /** 扫码成功后等待选择设备身份（优先常用设备列表，否则手动填 deviceId） */
    val awaitingDevice: Boolean = false,
    val deviceListLoading: Boolean = false,
    val deviceOptions: List<XiaomiDeviceOption> = emptyList(),
    val pendingAuth: XiaomiAuth? = null,
    val deviceSelectError: String? = null
)

/**
 * 扫码登录会话控制器：由 Application 级 CoroutineScope 持有，不随 Activity/ViewModel 销毁。
 * 用户切到小米汽车 App 扫码、界面被系统重建时，二维码状态与长轮询仍在进行，返回后可直接继续绑定。
 */
class QrSessionController(
    private val context: Context,
    private val client: XiaomiClient,
    private val settingsRepo: SettingsRepository,
    private val credentials: CredentialStore,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(QrState())
    val state: StateFlow<QrState> = _state.asStateFlow()

    private var job: Job? = null
    private val seq = AtomicLong(0)

    /**
     * 生成/刷新二维码。必须从界面点击（应用处于前台）时调用：
     * 先启动前台保活服务，再发起 qrInit 网络请求。
     */
    fun start() {
        // 若等 qrInit 返回后才启动服务，用户可能已切到小米汽车 App，
        // Android 12+ 会拒绝后台 startForegroundService，保活失效导致二维码被判过期。
        val keepAlive = QrSessionService.start(context)
        Diag.log("QR", "startQr keepAlive=$keepAlive")
        val id = seq.incrementAndGet()
        job?.cancel()
        _state.value = QrState(active = true, loading = true)
        job = scope.launch {
            fun current(): Boolean = seq.get() == id
            fun fail(message: String) {
                if (!current()) return
                QrSessionService.stop(context)
                Diag.log("QR", "扫码失败 $message")
                _state.update { it.copy(active = false, loading = false, error = message) }
            }

            val cfg = runCatching { settingsRepo.current() }.getOrDefault(UserSettings())
            val previousDeviceId = pickPreferredDeviceId(
                cfg.loginDeviceId,
                cfg.lastLoginDeviceId,
                credentials.load()?.deviceId.orEmpty()
            )
            val q: QrInit = try {
                client.qrInit(previousDeviceId.ifBlank { null }, cfg.loginEui)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diag.error("QR", "获取二维码失败", e)
                fail(e.message ?: "获取二维码失败")
                return@launch
            }
            if (!current()) return@launch
            runCatching { settingsRepo.setLastLoginDeviceId(q.deviceId) }
            Diag.log("AUTH", "qr device=${Diag.brief(q.deviceId)} reused=${previousDeviceId.isNotBlank()}")
            val expiresAt = System.currentTimeMillis() + q.timeout.coerceAtLeast(1) * 1000L
            _state.update {
                QrState(
                    active = true,
                    loading = false,
                    qrUrl = q.qr,
                    loginUrl = q.loginUrl,
                    timeoutSec = q.timeout,
                    expiresAt = expiresAt
                )
            }
            try {
                while (isActive && current() && System.currentTimeMillis() < expiresAt) {
                    val r = try {
                        client.qrPoll(q.lp, q.deviceId, cfg.loginEui)
                    } catch (e: IOException) {
                        // 长轮询超时/网络抖动：继续等，二维码在有效期内仍可被扫描
                        if (!isActive || !current()) return@launch
                        delay(1200)
                        continue
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: XiaomiException) {
                        Diag.error("QR", "扫码轮询失败", e)
                        fail(e.message ?: "轮询失败")
                        return@launch
                    }
                    if (!isActive || !current()) return@launch
                    if (r.scanned && r.auth != null) {
                        QrSessionService.stop(context)
                        Diag.log("QR", "扫码确认，获取登录凭据")
                        // 优先查询账号常用设备，让用户选择与小米汽车 App 一致的设备身份；
                        // 列表为空或失败时由界面提供手动填写 deviceId，留空则沿用上次设备号
                        val options = try {
                            client.fetchDeviceList(r.auth)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Diag.error("AUTH", "获取常用设备列表失败", e)
                            emptyList()
                        }
                        if (!current()) return@launch
                        _state.value = QrState(
                            awaitingDevice = true,
                            deviceOptions = options,
                            pendingAuth = r.auth
                        )
                        return@launch
                    }
                    delay(1200)
                }
                if (isActive && current()) {
                    QrSessionService.stop(context)
                    Diag.log("QR", "二维码在 ${q.timeout} 秒后过期")
                    _state.update {
                        it.copy(active = false, loading = false, error = "二维码已过期，请刷新")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diag.error("QR", "扫码轮询异常", e)
                fail(e.message ?: "轮询失败")
            }
        }
    }

    /** 取消/完成扫码后清理会话并停止保活服务 */
    fun clear() {
        seq.incrementAndGet()
        job?.cancel()
        job = null
        QrSessionService.stop(context)
        _state.value = QrState()
    }
}
