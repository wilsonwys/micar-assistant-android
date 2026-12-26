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
            version = "1.0.29",
            commit = "689b106",
            date = "2026-12-26",
            changes = listOf(
                "修复扫码登录切到后台后二维码提前失效：保活服务改为点击生成二维码时（仍在前台）立即启动，不再等二维码请求返回后才启动；Android 13+ 按需申请通知权限",
                "扫码会话与轮询迁至进程级控制器，界面重建或从后台返回仍保留二维码、倒计时与待选设备状态",
                "二维码过期或失败后不再展示旧码，统一显示错误与「刷新二维码」入口；提示切到小米汽车 App 时不要从最近任务划掉本应用"
            )
        ),
        ChangelogEntry(
            version = "1.0.28",
            commit = "27acfdc",
            date = "2026-12-26",
            changes = listOf(
                "车况状态文案与配色统一：关闭统一显示「已关闭」，开启统一为「已开启」，绿色=正常/锁车/关闭、橙色=解锁/打开/开启",
                "车窗按打开百分比显示：0 为「已关闭」，其余为「已打开 N%」",
                "车况卡片重排为「电量续航与充电 → 门舱与锁闭 → 空调与座舱 → 胎压 → 远程与定时」；总览将驾驶方式移至行车速览之前",
                "信息网格奇数尾卡改为占满整行，避免右侧留空"
            )
        ),
        ChangelogEntry(
            version = "1.0.27",
            commit = "de2c257",
            date = "2026-12-26",
            changes = listOf(
                "车况状态文案对齐官方 val_map：车锁 1 已解锁 / 2 已锁车；档位 0 P档 / 1 R档 / 2 N档 / 3 D档",
                "前备箱、后备箱、充电口改为 1 已打开 / 2 已关闭，修正 2 被误显示为「正在关闭」及语义色相反的问题",
                "哨兵模式区分 0 关闭 / 1 开启 / 2 行车记录；前备箱、充电口打开时以告警色提示"
            )
        ),
        ChangelogEntry(
            version = "1.0.26",
            commit = "6055e06",
            date = "2026-12-26",
            changes = listOf(
                "修复地图首次显示为空白、需点重置才出现路线的问题：等地图布局完成后自动适配全部轨迹视野",
                "移除地图「定位」按钮及相关定位权限；默认视图即适配全部轨迹",
                "放大、缩小、重置视图、全屏/退出全屏改为图标按钮"
            )
        ),
        ChangelogEntry(
            version = "1.0.25",
            commit = "dc69791",
            date = "2026-12-26",
            changes = listOf(
                "全 App 信息层级重排：筛选统一置于统计之前，总览按「核心指标 → 行车速览 → 驾驶方式 → 车辆信息 → 图表」展示",
                "统计页拆分为「月度统计 / 行程之最」分段；行程/足迹共用统一分段标签；车况页充电口归入电量续航分组",
                "设置页将调试信息与原始记录浏览器归入同步设置；精简总览车辆信息与行车速览重复项，去除驾驶方式占比条重复数字"
            )
        ),
        ChangelogEntry(
            version = "1.0.24",
            commit = "2927352",
            date = "2026-12-26",
            changes = listOf(
                "车况请求集合补齐为 33 项：新增前备箱 2.7.1、后备箱 2.8.1、充电口 8.1.1、哨兵模式 10.1.1、后档加热 12.1.2、CLTC 4.4.18、定时充电 17.1.5~17.1.7",
                "定时充电开始/结束兼容 HH:mm 与 2200/800 格式统一显示；远程启动时间与车况时间戳兼容秒级/毫秒级时间戳",
                "「上次远程启动」更名为「远程启动时间」，车况页与截图全部状态一一对应"
            )
        ),
        ChangelogEntry(
            version = "1.0.23",
            commit = "a74b3ba",
            date = "2026-12-26",
            changes = listOf(
                "累计里程曲线重写手势：区分纵向滚动与横向操作，滑动图表时不再与页面滚动冲突",
                "去掉缩放/平移的动画追值改为即时跟手；双指以间距缩放并支持双指平移，抬起一指不误触点击",
                "优化绘制性能：限定可视区间绘制折线并复用画笔路径，放大后不再遍历全量点位"
            )
        ),
        ChangelogEntry(
            version = "1.0.22",
            commit = "122469c",
            date = "2026-12-26",
            changes = listOf(
                "平均电耗一行显示；累计里程曲线加横竖网格与双指缩放，图表移至总览底部",
                "统一数字配色规则；同步入口收敛为右上角刷新与设置页立即同步",
                "车况门舱锁闭优先，扩展前备箱/充电口/CLTC·WLTC 等 iid；总览新增绑定天数、日均里程与辅助驾驶/人驾对比",
                "统计页扩展能耗与评分行程之最；地图右下角新增缩放/重置/定位/全屏按钮；调试信息新增字段快照",
                "备份导出改为 ZIP 压缩，可输入解压密码进行 AES-256 加密（留空不加密）；导入加密 ZIP 时提示输入解压密码，兼容旧版 JSON",
                "设置与关于页新增「分享米车助手 APK」，以米车助手-v版本号.apk 通过系统分享面板发送安装包"
            )
        ),
        ChangelogEntry(
            version = "1.0.21",
            commit = "270773b",
            date = "2026-12-26",
            changes = listOf(
                "选中本机设备后统一 deviceId/mobileId，避免 Android 配置下设备身份不一致",
                "同步增加 4 分钟超时兜底与恢复登录态进度提示，避免一直停在「准备同步…」无反馈"
            )
        ),
        ChangelogEntry(
            version = "1.0.20",
            commit = "7c2d48a",
            date = "2026-12-26",
            changes = listOf(
                "设备号不再每次扫码随机：留空或点「沿用上次设备」复用上次设备号，仅首次无历史设备号时自动生成",
                "清除手动配置仍保留上次设备号；显式选择常用设备或手填 deviceId 继续优先保存复用"
            )
        ),
        ChangelogEntry(
            version = "1.0.19",
            commit = "2bb539c",
            date = "2026-12-26",
            changes = listOf(
                "扫码成功后优先列出账号常用设备供选择，可选当前登录小米汽车 App 的手机以同一设备身份绑定",
                "常用设备未带出时可手动填写 deviceId；两者留空则沿用之前的随机设备号规则",
                "设置页新增非扫码手动配置（需同时填写 deviceId 与 EUI，留空恢复默认）",
                "调试信息增加 EUI 是否已配置摘要"
            )
        ),
        ChangelogEntry(
            version = "1.0.18",
            commit = "ef4ca7a",
            date = "2026-12-25",
            changes = listOf(
                "底部导航按顺序调整为：总览、车况、行程、能效、充电",
                "以 v1.0.17 作为已验证可登录基线（业务请求默认网页版最小配置），继续排查与小米汽车 App 互相挤登录的问题"
            )
        ),
        ChangelogEntry(
            version = "1.0.17",
            commit = "9511e5d",
            date = "2026-12-25",
            changes = listOf(
                "行程卡片折叠行文案简化：「能耗构成」改为「能耗」，「驾驶评分」改为「评分」"
            )
        ),
        ChangelogEntry(
            version = "1.0.16",
            commit = "2ad5bd7",
            date = "2026-12-25",
            changes = listOf(
                "行程卡片直接展示最高车速、能耗与 NOA 里程，移除列表顶部的选中行程信息块",
                "能耗构成独立一行，右侧新增圆形展开按钮，点击展开或收起驾驶评分",
                "地图配色随外观主题切换：暗色主题下高德公开瓦片自动压暗，高德 SDK 使用夜间模式",
                "兼容多种 NOA 里程字段并在诊断日志记录行程详情原始字段，便于排查 NOA 里程恒为 0"
            )
        ),
        ChangelogEntry(
            version = "1.0.15",
            commit = "1c0349b",
            date = "2026-12-25",
            changes = listOf(
                "关于页更新日志移至页面最下方，默认收起，点击后展开查看",
                "登录与设置页新增调试信息入口：汇总版本、登录态摘要与诊断日志，支持一键复制或分享",
                "扫码界面新增保存二维码到相册；登录页与设置页扫码弹窗均支持打开登录链接或复制链接登录"
            )
        ),
        ChangelogEntry(
            version = "1.0.14",
            commit = "b2d7158",
            date = "2026-12-25",
            changes = listOf(
                "修复扫码后提示 401：业务请求默认对齐网页版最小请求，401 时自动切换 Android 完整设备头配置并注册设备",
                "修正请求 UA 与设备信息不一致的问题，登录与续期仍使用独立设备号，不占用小米汽车 App 设备号",
                "扫码绑定弹窗改为居中对称布局，二维码、提示文字与按钮对齐"
            )
        ),
        ChangelogEntry(
            version = "1.0.13",
            commit = "e5e5710",
            date = "2026-12-25",
            changes = listOf(
                "地图点击轨迹不再弹出空白框，点击起点/终点改为在地图内气泡显示地点名",
                "选中行程的补充信息合并到行程列表卡片顶部，不再单独占一张卡片",
                "更新日志列表限高并支持在卡片内上下滚动"
            )
        ),
        ChangelogEntry(
            version = "1.0.12",
            commit = "94dfe45",
            date = "2026-12-25",
            changes = listOf(
                "登录每次扫码使用独立设备号，续期不再使用小米汽车 App 设备号，修复同机登录把小米汽车 App 顶下线的问题",
                "登录与同步改用与网页版一致的固定设备信息和 UA，不再读取本机设备信息"
            )
        ),
        ChangelogEntry(
            version = "1.0.11",
            commit = "776d0c9",
            date = "2026-12-25",
            changes = listOf(
                "充电记录列表限高并在卡片内独立滚动",
                "统一列表、图表、地图与卡片的圆角、内边距、标题间距和配色样式"
            )
        ),
        ChangelogEntry(
            version = "1.0.10",
            commit = "b361ec5",
            date = "2026-12-25",
            changes = listOf(
                "手指在未全屏地图上拖动或缩放时，页面不再跟着上下滚动"
            )
        ),
        ChangelogEntry(
            version = "1.0.9",
            commit = "69145da",
            date = "2026-12-25",
            changes = listOf(
                "地图起点蓝点、终点红点调整为 8dp，更清晰易认"
            )
        ),
        ChangelogEntry(
            version = "1.0.8",
            commit = "77d880f",
            date = "2026-12-25",
            changes = listOf(
                "登录与同步改为使用本机设备信息：手机型号、Android 版本、系统构建号与本机小米汽车 App 版本",
                "登录设备号在本机固定复用，账号设备列表优先匹配本机设备",
                "地图起点蓝点、终点红点缩小为原来的约三分之一"
            )
        ),
        ChangelogEntry(
            version = "1.0.7",
            commit = "3a4652c",
            date = "2026-12-25",
            changes = listOf(
                "卡片内多项数据改为分行显示，不再用圆点连成一行",
                "登录态失效或退出登录后仍可查看本地历史数据，设置页可重新扫码绑定",
                "同步按钮在未登录时引导重新扫码，离线提示更清晰"
            )
        ),
        ChangelogEntry(
            version = "1.0.6",
            commit = "1168147",
            date = "2026-12-25",
            changes = listOf(
                "补齐网页版差异：常去地点展示全部地点，行程之最点击后自动定位当天行程",
                "地图支持全屏查看，点击起点/终点显示地点名称",
                "行程与足迹切换更清晰，卡片等高、间距与字号统一，精简总览与设置页",
                "回放按钮状态修正，暂停后可继续播放；原始记录长内容保护并支持一键复制",
                "适配全面屏与刘海屏安全区，修复页面可能被状态栏遮挡的问题"
            )
        ),
        ChangelogEntry(
            version = "1.0.5",
            commit = "1333608",
            date = "2026-12-25",
            changes = listOf(
                "行程列表、常去地点支持限高独立滚动",
                "足迹地图移至每日行程上方，进入页面即可显示",
                "修复切换行程后地图不显示，轨迹回放更清晰",
                "地图起点显示蓝点、终点显示红点",
                "优化卡片布局与字号，车型与车牌分行显示不折行"
            )
        ),
        ChangelogEntry(
            version = "1.0.4",
            commit = "7f87e35",
            date = "2026-12-25",
            changes = listOf(
                "里程曲线支持左右滑动查看每日累计里程",
                "月度柱状图支持左右滑动，可查看全部月份",
                "轨迹回放动画优化，回放更流畅清晰",
                "优化行程切换与列表滚动，修复卡顿崩溃",
                "足迹页每日行程列表限高并可独立滚动",
                "清空本地数据需输入确认文字"
            )
        ),
        ChangelogEntry(
            version = "1.0.3",
            commit = "938a0fe",
            date = "2026-12-24",
            changes = listOf(
                "扫码时切到小米汽车 App 不再提示二维码过期",
                "修复扫码后拉取数据失败",
                "优化登录与同步稳定性",
                "新增诊断日志，方便排查登录问题"
            )
        ),
        ChangelogEntry(
            version = "1.0.2",
            commit = "a562fa0",
            date = "2026-12-24",
            changes = listOf(
                "修复二维码扫码提示过期"
            )
        ),
        ChangelogEntry(
            version = "1.0.1",
            commit = "d91b19f",
            date = "2026-12-24",
            changes = listOf(
                "修复登录后拉取数据失败",
                "修复二维码提前过期"
            )
        ),
        ChangelogEntry(
            version = "1.0.0",
            commit = "80025e2",
            date = "2026-12-24",
            changes = listOf(
                "扫码登录，本地加密保存账号凭据",
                "同步车辆、行程、充电、月度统计与实时车况",
                "总览、行程轨迹、足迹、充电、能效、车况页面",
                "支持地图轨迹与回放、深色/浅色主题",
                "支持备份导入导出"
            )
        )
    )
}
