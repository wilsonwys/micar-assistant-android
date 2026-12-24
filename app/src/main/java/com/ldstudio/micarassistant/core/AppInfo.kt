package com.ldstudio.micarassistant.core

import com.ldstudio.micarassistant.BuildConfig

data class ChangelogEntry(
    val version: String,
    val commit: String,
    val date: String,
    val changes: List<String>
)

object AppInfo {
    const val APP_NAME = "米车助手"
    const val VERSION_NAME = BuildConfig.VERSION_NAME
    const val VERSION_CODE = BuildConfig.VERSION_CODE
    const val PACKAGE_NAME = "com.ldstudio.micarassistant"

    const val INTRO = "米车助手是一款面向小米汽车车主的本地数据台账应用。通过小米账号扫码登录后，App 直接连接小米汽车接口，把车辆、行程、充电、月度统计与实时车况按原始格式归档到手机本地，并在本地完成统计与展示。"

    const val FEATURE_SUMMARY = "主要功能：扫码绑定、自动/手动同步、总览 KPI 与累计里程曲线、行程与轨迹地图、足迹与常去地点、充电记录、能效与行程之最、24 项实时车况、原始记录浏览、备份导入导出。"

    const val PRIVACY = "所有数据与登录凭据只保存在本机：凭据使用 Android Keystore AES-GCM 加密，数据库位于应用私有目录，系统备份已关闭；App 不含统计 SDK、广告 SDK 或云端账号体系。卸载 App 会同时清除本地数据，请提前导出备份。"

    const val DISCLAIMER = "本应用为非官方个人工具，与小米公司无任何关联或背书。小米汽车接口非公开协议，存在接口变更、账号风控或失效的风险；使用产生的任何后果由使用者自行承担。当前版本仅做数据读取与展示，不包含任何控车或写操作。"

    val changelog: List<ChangelogEntry> = listOf(
        ChangelogEntry(
            version = "1.0.3",
            commit = "938a0fe",
            date = "2026-12-24",
            changes = listOf(
                "扫码等待期间前台保活，切到小米汽车 App 扫码不再提示二维码过期",
                "业务请求补齐设备信息与 Cookie，对齐手机 App 请求方式",
                "登录后 401 自动恢复：设备注册、设备号续期、clientSign 与备用 cUserId 重试",
                "新增脱敏诊断日志，可在登录页查看和复制"
            )
        ),
        ChangelogEntry(
            version = "1.0.2",
            commit = "a562fa0",
            date = "2026-12-24",
            changes = listOf(
                "扫码登录参数 qs 与网页版完全对齐，修复扫码提示已过期",
                "请求头补齐 Accept，与网页版请求保持一致"
            )
        ),
        ChangelogEntry(
            version = "1.0.1",
            commit = "d91b19f",
            date = "2026-12-24",
            changes = listOf(
                "修复登录态续期时丢失凭据 Cookie 导致的 401",
                "修复长轮询超时导致二维码会话提前中断",
                "cUserId 优先使用长 ID，HTTP 401 时提示重新扫码"
            )
        ),
        ChangelogEntry(
            version = "1.0.0",
            commit = "80025e2",
            date = "2026-12-24",
            changes = listOf(
                "首个正式版本：扫码登录与本地加密存储",
                "九阶段增量同步、定时同步与手动同步",
                "总览、行程、足迹、充电、能效、车况与原始记录",
                "轨迹地图（高德公开瓦片 / 高德官方 SDK + Key）",
                "备份 JSON 导入导出、深色/浅色主题"
            )
        )
    )
}
