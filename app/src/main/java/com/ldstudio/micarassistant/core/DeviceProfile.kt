package com.ldstudio.micarassistant.core

import android.content.Context
import android.os.Build
import android.provider.Settings
import java.util.Base64
import java.util.Locale
import java.util.UUID

/**
 * 本机设备画像：扫码登录与 ICCC 请求尽量使用当前手机的真实型号、系统版本、
 * 本机已安装的小米汽车 App 版本与固定的本机设备号，使请求特征与真实手机一致。
 * 无法读取或包含非法字符时回退到 [Constants] 中的默认值。
 */
object DeviceProfile {
    private const val PREFS = "device_profile"
    private const val KEY_DEVICE_ID = "local_device_id"
    private const val CAR_APP_PACKAGE = "com.mi.car.mobile"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var fallbackDeviceId: String = ""

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun clean(value: String?, fallback: String, maxLen: Int): String {
        val text = value?.replace(Regex("[\\r\\n\\t]"), " ")?.trim().orEmpty()
        if (text.isEmpty()) return fallback
        // HTTP header 只允许可见 ASCII，避免 OkHttp/服务端拒绝
        if (text.any { it.code < 0x20 || it.code > 0x7E }) return fallback
        return text.take(maxLen).ifBlank { fallback }
    }

    private fun systemProp(name: String): String? = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val get = cls.getMethod("get", String::class.java, String::class.java)
        (get.invoke(null, name, "") as? String)?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** 机型型号（如 Redmi K100 的 Build.MODEL） */
    val model: String by lazy { clean(Build.MODEL, Constants.DEVICE_MODEL, 48) }

    /** 厂商（小米/Redmi 设备按接口约定上报 Xiaomi） */
    val deviceVendor: String by lazy {
        val manufacturer = clean(Build.MANUFACTURER, "Xiaomi", 32)
        if (manufacturer.contains("xiaomi", true) || manufacturer.contains("redmi", true) ||
            manufacturer.contains("poco", true)
        ) manufacturer else "Xiaomi"
    }

    /** 系统版本，如 Android 16 */
    val osVersion: String by lazy { clean(Build.VERSION.RELEASE, "15", 16) }

    val androidSdk: String by lazy {
        val sdk = Build.VERSION.SDK_INT
        if (sdk > 0) sdk.toString() else Constants.ANDROID_SDK
    }

    /** 系统构建号，如 BP2A.250605.031.A3 */
    val buildDisplay: String by lazy { clean(Build.DISPLAY, Constants.DEVICE_OS_VERSION, 64) }

    private fun settingsDeviceName(): String? = runCatching {
        val ctx = appContext ?: return null
        Settings.Global.getString(ctx.contentResolver, Settings.Global.DEVICE_NAME)
            ?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** 营销名（如 Redmi K100），用于护照 UA 与设备列表匹配；取不到时退回型号 */
    val marketName: String by lazy {
        listOf("ro.product.marketname", "ro.product.odm.marketname", "ro.product.vendor.marketname")
            .mapNotNull { systemProp(it) }
            .plus(settingsDeviceName() ?: "")
            .map { clean(it, "", 64) }
            .firstOrNull { it.isNotBlank() }
            ?: model
    }

    private data class CarAppVersion(val name: String, val code: String)

    private fun readCarAppVersion(): CarAppVersion? {
        val ctx = appContext ?: return null
        return runCatching {
            @Suppress("DEPRECATION")
            val info = ctx.packageManager.getPackageInfo(CAR_APP_PACKAGE, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            val name = clean(info.versionName, Constants.APP_VERSION, 32)
            CarAppVersion(name, if (code > 0) code.toString() else Constants.APP_VERSION_CODE)
        }.getOrNull()
    }

    private val carApp: CarAppVersion? by lazy { readCarAppVersion() }

    /** 小米汽车 App 版本名：本机已安装则用本机版本，否则回退默认值 */
    val appVersion: String by lazy { carApp?.name ?: Constants.APP_VERSION }

    /** 小米汽车 App 版本号：本机已安装则用本机版本号，否则回退默认值 */
    val appVersionCode: String by lazy { carApp?.code ?: Constants.APP_VERSION_CODE }

    /** 登录/续期用 UA：跟随本机型号、Android 版本与构建号 */
    val passportUa: String by lazy {
        val mk = Base64.getEncoder().encodeToString(marketName.toByteArray(Charsets.UTF_8))
        val bra = Base64.getEncoder().encodeToString(deviceVendor.toByteArray(Charsets.UTF_8))
        "Dalvik/2.1.0 (Linux; U; Android $osVersion; $model Build/$buildDisplay) " +
            "APP/car.mobile APPV/$appVersionCode MK/$mk " +
            "SDKV/5.3.0 PassportSDK/5.3.0 XiaomiAccountSSO/5.3.0 " +
            "CPN/com.mi.car.mobile passport-ui/5.3.0 " +
            "DEVT/UGhvbmU= BRA/$bra DEVS/QW5kcm9pZA=="
    }

    /** 业务接口 UA：Android 端小米汽车 App 的 okhttp 客户端标识 */
    const val HTTP_UA = "okhttp/3.14.9"

    /** 本机固定设备号：首次生成后持久化，后续扫码与登录复用，避免每次生成新设备 */
    @Synchronized
    fun localDeviceId(): String {
        val ctx = appContext
        if (ctx != null) {
            val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val saved = sp.getString(KEY_DEVICE_ID, null)
            if (!saved.isNullOrBlank()) return saved
            val created = "an_" + UUID.randomUUID().toString().replace("-", "")
            sp.edit().putString(KEY_DEVICE_ID, created).apply()
            return created
        }
        if (fallbackDeviceId.isBlank()) {
            fallbackDeviceId = "an_" + UUID.randomUUID().toString().replace("-", "")
        }
        return fallbackDeviceId
    }

    /** 设备列表中识别本机设备的匹配键（营销名 / 型号） */
    private val matchKeys: List<String> by lazy {
        listOf(marketName, model)
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.length >= 3 }
            .distinct()
    }

    fun matchesDeviceName(name: String?): Boolean {
        val n = name?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (n.isEmpty()) return false
        return matchKeys.any { k -> n == k || n.contains(k) || k.contains(n) }
    }

    /** 诊断用设备摘要（不含敏感信息） */
    fun summary(): String =
        "model=$model os=Android $osVersion sdk=$androidSdk build=$buildDisplay " +
            "market=$marketName carApp=$appVersion($appVersionCode)"
}
