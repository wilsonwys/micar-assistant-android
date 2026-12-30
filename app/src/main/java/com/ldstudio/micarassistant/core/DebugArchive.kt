package com.ldstudio.micarassistant.core

import android.os.Build
import com.ldstudio.micarassistant.data.settings.UserSettings
import com.ldstudio.micarassistant.data.sync.SYNC_PHASE_COUNT
import com.ldstudio.micarassistant.data.sync.SyncCursor
import com.ldstudio.micarassistant.data.sync.SyncUiState
import com.ldstudio.micarassistant.data.sync.duePendingTripIds
import com.ldstudio.micarassistant.data.sync.nextTripRetryAt
import com.ldstudio.micarassistant.data.sync.syncProgressOf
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
        appendLine("实时状态: ${s.realtimeEnabled} / 间隔: ${s.realtimeIntervalSeconds} 秒")
        appendLine("异常通知: ${s.notifyEnabled}（未锁车=${s.notifyLock} 门舱=${s.notifyDoor} 车窗=${s.notifyWindow} 胎压=${s.notifyTire}）")
        appendLine("后台保活: ${s.keepAliveEnabled}")
        appendLine("隐私模式: ${s.privacyMode}")
        appendLine("分时电价: ${s.tariff.summary()} / 实际电费记录: ${s.actualFees.size} 条")
        appendLine("选中车辆 vid: ${Diag.brief(s.selectedVid)}")
        appendLine("显式登录设备号: ${Diag.brief(s.loginDeviceId)}")
        appendLine("手动 EUI: ${if (s.loginEui.isBlank()) "未配置" else "已配置(${s.loginEui.length})"}")
        appendLine("上次登录设备号: ${Diag.brief(s.lastLoginDeviceId)}")
    }.trimEnd()

    /** 同步游标摘要：用于判断同步卡在哪个阶段、待补队列与退避重试状态 */
    fun cursorText(c: SyncCursor): String = buildString {
        appendLine("阶段: ${c.phase} / repairVersion=${c.repairVersion}")
        appendLine("车辆 vid: ${Diag.brief(c.vid)}")
        appendLine("已归档记录: ${c.records}")
        appendLine("月份: ${c.months.size} 个 / monthIdx=${c.monthIdx}")
        appendLine("充电月份: ${c.chargeMonths.size} 个 / chargeIdx=${c.chargeIdx} / 已完成=${c.doneChargeMonths.size}")
        appendLine("活跃日: ${c.activeDays.size} 个 / dayIdx=${c.dayIdx}")
        val progress = syncProgressOf(c)
        appendLine("阶段进度: 第 ${progress.phaseNumber}/$SYNC_PHASE_COUNT 阶段，整体约 ${(progress.overall * 100).toInt()}%")
        appendLine("待补行程: ${c.pendingTrips.size} 条 / 详情阶段总数 ${c.detailTotal}${if (c.pendingTrips.isEmpty()) "" else "（${c.pendingTrips.take(10).joinToString(", ") { Diag.brief(it) }}${if (c.pendingTrips.size > 10) "…" else ""}）"}")
        appendLine("行程失败计数: ${c.tripAttempts.size} 条")
        val nextRetry = nextTripRetryAt(c)?.takeIf { it > 0L }
        appendLine("退避重试: ${c.tripRetryAt.size} 条${if (nextRetry != null) "（最近 ${readableTime(nextRetry)}）" else ""}")
        if (c.skippedTrips.isNotEmpty()) {
            appendLine("旧版冷却跳过(待迁移): ${c.skippedTrips.size} 条")
        }
        appendLine("空日期缓存: ${c.emptyDays.size} 天${if (c.emptyDays.isEmpty()) "" else "（${c.emptyDays.take(10).joinToString(",")}${if (c.emptyDays.size > 10) "…" else ""}）"}")
        appendLine("lastRun: ${c.lastRun?.let { readableTime(it) } ?: "无"}")
        appendLine("lastOk: ${c.lastOk?.let { readableTime(it) } ?: "无"}")
        appendLine("lastDone: ${c.lastDone?.let { readableTime(it) } ?: "无"}")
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

    /** 自适应节流状态摘要（写入调试包，便于判断是否因限流而降速） */
    fun pacerText(p: PacerSnapshot, now: Long = System.currentTimeMillis()): String = buildString {
        appendLine("=== 自适应请求节流状态 ===")
        appendLine("当前批量阈值: 每 ${p.batchLimit} 次请求主动暂停（初始 ${Constants.API_BATCH_INITIAL}，下限 ${Constants.API_BATCH_MIN}）")
        appendLine("当前批次已用: ${p.requestsInBatch}/${p.batchLimit} 次")
        appendLine("暂停冷却时间: ${p.cooldownMs}ms（上限 ${Constants.API_BATCH_MAX_PAUSE_MS}ms）")
        appendLine("固定最小间隔: ${p.minGapMs}ms")
        appendLine("累计请求: ${p.totalRequests} 次 / 累计节流等待: ${p.totalWaitedMs}ms")
        appendLine("主动批次暂停: ${p.proactivePauses} 次 / 限流命中: ${p.rateLimitStrikes} 次")
        appendLine(
            "最近限流: ${if (p.lastRateLimitAt <= 0L) "无" else readableTime(p.lastRateLimitAt)}" +
                " / 当前剩余冷却: ${p.penaltyRemainingMs}ms"
        )
    }.trimEnd()

    /** 问题速览输入（由 MainViewModel 汇总，各字段均已脱敏/摘要化） */
    data class DiagnosisInput(
        val now: Long,
        val bound: Boolean,
        val hasLocalData: Boolean,
        val sync: SyncUiState,
        val cursor: SyncCursor?,
        val errorCount: Int,
        val lastErrorSummary: String,
        val hasCrash: Boolean,
        val requestSummary: String,
        val pacer: PacerSnapshot?,
        val logStats: String
    )

    /** 一页式问题速览：先看结论与线索，再按文件深入排查 */
    fun diagnosisText(input: DiagnosisInput): String = buildString {
        val s = input.sync
        val c = input.cursor
        val progress = if (s.running) s.progress else c?.let { syncProgressOf(it) } ?: s.progress
        val percent = (progress.overall * 100).toInt()
        appendLine("=== 问题速览（先看这里）===")
        appendLine("生成时间: ${readableTime(input.now)}")
        appendLine("应用版本: v${AppInfo.VERSION_NAME} (build ${AppInfo.VERSION_CODE})")
        appendLine("绑定状态: ${if (input.bound) "已绑定" else "未绑定（仅本地离线数据）"} / 本地已有数据: ${input.hasLocalData}")
        appendLine(
            "同步状态: ${if (s.running) "同步中" else "空闲"} / 阶段 ${s.phase.ifBlank { c?.phase ?: "未知" }} " +
                "（第 ${progress.phaseNumber}/${progress.phaseCount} 阶段，整体约 ${percent}%）"
        )
        appendLine("同步记录数: ${s.records} / 最近成功: ${s.lastOk?.let { readableTime(it) } ?: "无"} / 最近运行: ${s.lastRun?.let { readableTime(it) } ?: "无"}")
        if (s.running && s.startedAt > 0L) {
            val elapsedSec = ((input.now - s.startedAt).coerceAtLeast(0L)) / 1000L
            appendLine("本次已用: ${elapsedSec} 秒")
        }
        appendLine("同步最近错误: ${s.lastError ?: c?.lastError ?: "无"}")
        if (c != null) {
            appendLine(
                "游标进度: 月份 ${c.monthIdx}/${c.months.size}，充电 ${c.chargeIdx}/${c.chargeMonths.size}，" +
                    "行程列表 ${c.dayIdx}/${c.activeDays.size}，待补详情 ${c.pendingTrips.size} 条（详情总数 ${c.detailTotal}）"
            )
            appendLine("游标异常缓存: 失败计数 ${c.tripAttempts.size} 条 / 退避重试 ${c.tripRetryAt.size} 条 / 空日期缓存 ${c.emptyDays.size} 天 / repairVersion=${c.repairVersion}")
        }
        appendLine("接口请求: ${input.requestSummary}")
        input.pacer?.let { p ->
            appendLine(
                "自适应节流: 批量阈值 ${p.batchLimit} 次/批，冷却 ${p.cooldownMs}ms，限流命中 ${p.rateLimitStrikes} 次，" +
                    "主动批次暂停 ${p.proactivePauses} 次，当前剩余冷却 ${p.penaltyRemainingMs}ms"
            )
        }
        appendLine("本地日志: ${input.logStats.lines().firstOrNull { it.startsWith("当前文件") } ?: input.logStats.lines().firstOrNull().orEmpty()}")
        appendLine("最近异常: ${input.errorCount} 条${if (input.lastErrorSummary.isNotBlank()) "；最近：${input.lastErrorSummary}" else ""}")
        appendLine("上次崩溃记录: ${if (input.hasCrash) "有（见 last-crash.txt）" else "无"}")
        appendLine()
        appendLine("--- 排查线索 ---")
        val hints = mutableListOf<String>()
        val syncError = s.lastError?.takeIf { it.isNotBlank() } ?: c?.lastError?.takeIf { it.isNotBlank() }
        if (syncError != null) hints.add("同步最近报错：$syncError")
        if (c != null && c.pendingTrips.isNotEmpty()) {
            val due = duePendingTripIds(c, input.now)
            if (due.isNotEmpty()) {
                hints.add("还有 ${c.pendingTrips.size} 条行程待补详情/轨迹，下次同步会继续补拉")
            } else {
                val next = nextTripRetryAt(c)?.takeIf { it > 0L }
                hints.add(
                    "还有 ${c.pendingTrips.size} 条行程待补详情/轨迹" +
                        (next?.let { "，最近将在 ${readableTime(it)} 自动补拉" } ?: "")
                )
            }
        }
        if (c != null && c.skippedTrips.isNotEmpty()) {
            hints.add("有 ${c.skippedTrips.size} 条旧版冷却跳过行程，下次同步会自动并入待补队列")
        }
        if (c != null && c.repairVersion < 1) {
            hints.add("旧版同步游标尚未修复，下次同步会自动重置为完整巡检")
        }
        if (c != null && !s.running && c.phase != "cars") {
            hints.add("同步停留在 ${c.phase} 阶段，重新打开 App 或点击同步会自动续跑")
        }
        if (input.pacer != null && input.pacer.rateLimitStrikes > 0) {
            hints.add("本次进程触发接口限流/繁忙 ${input.pacer.rateLimitStrikes} 次，已自动降速等待重试；详见 request-trace.txt")
        }
        if (input.hasCrash) hints.add("检测到上次未捕获异常，堆栈已脱敏保存在 last-crash.txt")
        if (input.errorCount > 0) hints.add("最近记录了 ${input.errorCount} 条功能异常，完整堆栈见 errors.txt")
        if (hints.isEmpty()) {
            hints.add("未发现明显错误线索；如仍异常，请结合 diag-log.txt / logs/ 与 request-trace.txt 排查")
        }
        hints.forEach { appendLine("- $it") }
        appendLine()
        appendLine("注：所有文件已在打包前二次脱敏（token/cookie 仅保留长度、车牌保留前两位、手机号/坐标/地址等以 **** 代替）。")
    }.trimEnd()

    fun readme(time: String, fileNames: Collection<String>): String = buildString {
        appendLine("=== ${AppInfo.APP_NAME} 调试包 ===")
        appendLine("导出时间: $time")
        appendLine("版本: v${AppInfo.VERSION_NAME} (build ${AppInfo.VERSION_CODE})")
        appendLine()
        appendLine("包含文件:")
        fileNames.forEach { appendLine("- $it") }
        appendLine()
        appendLine("文件用途（建议先看 diagnosis.txt 与 request-trace.txt）：")
        appendLine("- diagnosis.txt：问题速览（同步阶段/进度、最近错误、限流次数、日志保留情况与排查线索）")
        appendLine("- debug-report.txt：登录态摘要、同步状态、最近诊断日志与异常摘要")
        appendLine("- environment.txt：应用版本、Android 与设备环境、时区")
        appendLine("- settings.txt：设置摘要（不含 token，高德 Key/设备号仅前缀与长度）")
        appendLine("- sync-status.txt：同步游标各阶段索引、待补队列、失败退避与空日期缓存")
        appendLine("- request-trace.txt：最近 120 次接口调用结果、耗时、节流等待与重试记录")
        appendLine("- data-snapshot.txt：本地字段快照（车辆状态 iid、总览统计与行程字段名）")
        appendLine("- diag-log.txt：最近内存诊断日志（最多 200 条）")
        appendLine("- logs/diag-*.log：本机持久化日志（仅保留最近 ${Constants.DIAG_RETENTION_DAYS} 天，单日与总量均有上限，导出取最近文件尾部）")
        appendLine("- errors.txt：最近 30 条异常类型与脱敏堆栈")
        appendLine("- last-crash.txt：上次未捕获异常堆栈（如有）")
        appendLine()
        appendLine("隐私说明：")
        appendLine("导出时已自动脱敏：token/cookie 等凭据仅保留长度或前缀，车牌仅保留省份与字母，")
        appendLine("手机号/身份证号已隐藏，地址、坐标、VIN、停车位、高德 Key 等敏感字段以 **** 代替。")
        appendLine("调试包只包含诊断信息，不包含完整原始数据、账号密码或可用的登录凭据。")
        appendLine("本地日志仅保存在应用私有目录，保留最近 ${Constants.DIAG_RETENTION_DAYS} 天（单日 ${Constants.DIAG_MAX_DAY_BYTES / 1024} KB、总量 ${Constants.DIAG_MAX_TOTAL_BYTES / 1024} KB 上限）。")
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