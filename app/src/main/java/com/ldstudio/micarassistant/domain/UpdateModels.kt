package com.ldstudio.micarassistant.domain

import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.core.bool
import com.ldstudio.micarassistant.core.str
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** 检测到的 GitHub 最新正式版信息 */
data class UpdateInfo(
    val version: String,
    val notes: String,
    val htmlUrl: String,
    /** 开发者调试触发的模拟预览：不写入忽略/延后状态，也不跳转外部页面 */
    val simulated: Boolean = false
)

/** 版本号比较：支持 v 前缀与 1.12.10 这类多段数字 */
object VersionCompare {
    fun normalize(value: String): String =
        value.trim().removePrefix("v").removePrefix("V").trim()

    private fun parts(value: String): List<Int> =
        normalize(value).split('.', '-', '+', ' ').map { seg ->
            seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        }

    fun isNewer(remote: String, current: String): Boolean {
        if (normalize(remote).isBlank() || normalize(current).isBlank()) return false
        val r = parts(remote)
        val c = parts(current)
        val n = maxOf(r.size, c.size)
        for (i in 0 until n) {
            val a = r.getOrElse(i) { 0 }
            val b = c.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }
}

/** 更新提醒策略：忽略仅针对该版本；下次提醒仅在当天抑制，次日检查后重新提醒 */
object UpdatePolicy {
    fun today(now: LocalDate = LocalDate.now(TimeUtil.zone)): String =
        now.format(DateTimeFormatter.ISO_LOCAL_DATE)

    fun shouldAutoPrompt(
        remoteVersion: String,
        ignoredVersion: String,
        snoozeVersion: String,
        snoozeDay: String,
        today: String
    ): Boolean {
        if (remoteVersion.isBlank()) return false
        if (remoteVersion == ignoredVersion) return false
        if (remoteVersion == snoozeVersion && snoozeDay == today) return false
        return true
    }
}

/** 解析 GitHub Releases API 的 latest 响应；草稿、预发布或非新版本返回 null */
object UpdateReleaseParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(text: String, currentVersion: String): UpdateInfo? {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        if (root.bool("draft") == true || root.bool("prerelease") == true) return null
        val version = VersionCompare.normalize(root.str("tag_name").orEmpty())
        if (version.isBlank() || !VersionCompare.isNewer(version, currentVersion)) return null
        return UpdateInfo(
            version = version,
            notes = root.str("body").orEmpty().trim(),
            htmlUrl = root.str("html_url").orEmpty().trim()
        )
    }
}
