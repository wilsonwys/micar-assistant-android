package com.ldstudio.micarassistant.core

import android.os.Build
import com.ldstudio.micarassistant.data.settings.UserSettings
import com.ldstudio.micarassistant.data.sync.SyncCursor
import com.ldstudio.micarassistant.domain.PrivacyMask
import net.lingala.zip4j.io.outputstream.ZipOutputStream
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.CompressionMethod
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 调试包导出：把调试信息、字段快照、诊断日志、异常堆栈、设置摘要与同步游标摘要
 * 再次脱敏后压缩为 ZIP，供遇到功能报错时导出或分享给开发者排查。
 */
object DebugArchive {
    const val FILE_PREFIX = "micar-debug-"

    private val PLATE_RE = Regex(
        "[京津沪渝冀豫云辽黑湘皖鲁新苏浙赣鄂桂甘晋蒙陕吉闽贵粤青藏川宁琼][A-HJ-NP-Z][·\\-\\s]?[A-HJ-NP-Z0-9]{5,6}"
    )
    private val PHONE_RE = Regex("(?<!\\d)1[3-9]\\d{9}(?!\\d)")
    private val ID_CARD_RE = Regex("(?<!\\d)\\d{17}[\\dXx](?!\\d)")
    private val TOKEN_KV_RE = Regex(
        "(?i)(serviceToken|passToken|cUserId|ssecurity|nonce|ticket|clientSign|token|authorization|cookie)=([^;&\\s,\"']+)"
    )
    private val BEARER_RE = Regex("(?i)(Bearer\\s+)([A-Za-z0-9\\-._~+/]+=*)")
    private val LONG_TOKEN_RE = Regex("[A-Za-z0-9_\\-+/=]{48,}")
    private val JSON_SENSITIVE_RE = Regex(
        "(?i)(\"[A-Za-z0-9_]*(?:plate|vin|address|addr|location|latitude|longitude|lat|lng|parking|phone|mobile|contact|cookie|token|authorization)[A-Za-z0-9_]*\"\\s*:\\s*)(\"(?:[^\"\\\\]|\\\\.)*\"|-?\\d+(?:\\.\\d+)?)"
    )
    private val LINE_SENSITIVE_RE = Regex(
        "(?im)^(\\s*(?:[A-Za-z0-9_]*(?:plate|vin|address|location|latitude|longitude|parking|phone|mobile)[A-Za-z0-9_]*|lat|lng)\\s*=\\s*).*$"
    )

    fun stamp(now: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now))

    fun readableTime(now: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(now))

    fun fileName(stamp: String = stamp()): String = "$FILE_PREFIX$stamp.zip"

    /**
     * 导出前的二次脱敏：token 仅保留长度、长随机串折叠；
     * 车牌保留前 2 位、手机号/身份证号隐藏、地址/坐标/密钥/VIN 等字段替换为 ****。
     * 保留换行结构，便于阅读堆栈与快照。
     */
    fun scrub(raw: String): String {
        var s = raw.replace(TOKEN_KV_RE) { m -> "${m.groupValues[1]}=<${m.groupValues[2].length}>" }
        s = s.replace(BEARER_RE) { m -> "${m.groupValues[1]}<${m.groupValues[2].length}>" }
        s = s.replace(LONG_TOKEN_RE) { m -> "<${m.value.length}字符>" }
        s = s.replace(PLATE_RE) { m -> m.value.take(2) + PrivacyMask.PLATE_SUFFIX }
        s = s.replace(PHONE_RE) { "1** **** ****" }
        s = s.replace(ID_CARD_RE) { "<身份证号>" }
        s = s.replace(JSON_SENSITIVE_RE) { m -> m.groupValues[1] + "\"****\"" }
        s = s.replace(LINE_SENSITIVE_RE) { m -> m.groupValues[1] + "****" }
        return s
    }

    /** 设置摘要：不包含 token；设备号与高德 Key 只保留前缀与长度 */
    fun settingsText(s: UserSettings): String = buildString {
        appendLine("主题: ${s.theme}")
        appendLine("显示地图: ${s.mapEnabled} / 地图服务: ${s.mapProvider}")
        appendLine("高德 Key: ${if (s.amapKey.isBlank()) "未配置" else "已配置(${s.amapKey.length}) 前缀=${s.amapKey.take(4)}…"}")
        appendLine("高德隐私合规: ${s.amapPrivacyAgreed}")
        appendLine("轨迹回放: ${s.replayEnabled}")
        appendLine("自动同步: ${s.autoSyncEnabled} / 间隔: ${s.syncIntervalMinutes} 分钟")
        appendLine("隐私模式: ${s.privacyMode}")
        appendLine("选中车辆 vid: ${Diag.brief(s.selectedVid)}")
        appendLine("显式登录设备号: ${Diag.brief(s.loginDeviceId)}")
        appendLine("手动 EUI: ${if (s.loginEui.isBlank()) "未配置" else "已配置(${s.loginEui.length})"}")
        appendLine("上次登录设备号: ${Diag.brief(s.lastLoginDeviceId)}")
    }.trimEnd()

    /** 同步游标摘要：用于判断同步卡在哪个阶段、待补队列与冷却状态 */
    fun cursorText(c: SyncCursor): String = buildString {
        appendLine("阶段: ${c.phase} / repairVersion=${c.repairVersion}")
        appendLine("车辆 vid: ${Diag.brief(c.vid)}")
        appendLine("已归档记录: ${c.records}")
        appendLine("月份: ${c.months.size} 个 / monthIdx=${c.monthIdx}")
        appendLine("充电月份: ${c.chargeMonths.size} 个 / chargeIdx=${c.chargeIdx} / 已完成=${c.doneChargeMonths.size}")
        appendLine("活跃日: ${c.activeDays.size} 个 / dayIdx=${c.dayIdx}")
        appendLine("待补行程: ${c.pendingTrips.size} 条${if (c.pendingTrips.isEmpty()) "" else "（${c.pendingTrips.take(10).joinToString(", ") { Diag.brief(it) }}${if (c.pendingTrips.size > 10) "…" else ""}）"}")
        appendLine("行程失败计数: ${c.tripAttempts.size} 条")
        appendLine("冷却跳过: ${c.skippedTrips.size} 条")
        appendLine("空日期缓存: ${c.emptyDays.size} 天${if (c.emptyDays.isEmpty()) "" else "（${c.emptyDays.take(10).joinToString(",")}${if (c.emptyDays.size > 10) "…" else ""}）"}")
        appendLine("lastRun: ${c.lastRun?.let { readableTime(it) } ?: "无"}")
        appendLine("lastOk: ${c.lastOk?.let { readableTime(it) } ?: "无"}")
        appendLine("lastError: ${c.lastError ?: "无"}")
    }.trimEnd()

    /** 运行环境摘要（不含账号或设备唯一标识） */
    fun environmentText(now: Long = System.currentTimeMillis()): String = buildString {
        appendLine("导出时间: ${readableTime(now)}")
        appendLine("时区: ${TimeZone.getDefault().id}")
        appendLine("语言: ${Locale.getDefault().toLanguageTag()}")
        appendLine("App: ${AppInfo.APP_NAME} v${AppInfo.VERSION_NAME} (build ${AppInfo.VERSION_CODE})")
        appendLine("包名: ${AppInfo.PACKAGE_NAME}")
        appendLine("设备: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("构建号: ${Build.DISPLAY}")
        appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
    }.trimEnd()

    fun readme(time: String, fileNames: Collection<String>): String = buildString {
        appendLine("=== ${AppInfo.APP_NAME} 调试包 ===")
        appendLine("导出时间: $time")
        appendLine("版本: v${AppInfo.VERSION_NAME} (build ${AppInfo.VERSION_CODE})")
        appendLine()
        appendLine("包含文件:")
        fileNames.forEach { appendLine("- $it") }
        appendLine()
        appendLine("隐私说明：")
        appendLine("导出时已自动脱敏：token/cookie 等凭据仅保留长度或前缀，车牌仅保留省份与字母，")
        appendLine("手机号/身份证号已隐藏，地址、坐标、VIN、停车位、高德 Key 等敏感字段以 **** 代替。")
        appendLine("调试包只包含诊断信息，不包含完整原始数据、账号密码或可用的登录凭据。")
        appendLine("如仍包含您不希望分享的内容，请人工检查后再发送给开发者。")
    }.trimEnd()

    /** 压缩为未加密 ZIP（内容已脱敏）；每个条目使用 UTF-8 文件名 */
    fun pack(files: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            files.forEach { (name, content) ->
                val params = ZipParameters().apply {
                    fileNameInZip = name
                    compressionMethod = CompressionMethod.DEFLATE
                }
                zos.putNextEntry(params)
                zos.write(scrub(content).toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }
}