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
    const val RELEASES_URL = "https://github.com/wilsonwys/micar-assistant-android/releases"
    const val UPDATE_API_URL = "https://api.github.com/repos/wilsonwys/micar-assistant-android/releases/latest"

    const val INTRO = "面向小米汽车车主的本地数据台账：扫码登录后直连小米接口，把车辆、行程、充电与车况归档到本机，离线可查。"

    const val FEATURE_SUMMARY = "主要功能：扫码绑定与同步、实时状态轮询与异常通知、后台保活、总览与里程曲线、自定义卡片布局与默认布局、行程轨迹与足迹地图、充电分时电价与电费估算、能效统计、实时车况、备份导入导出（可选脱敏分析版）与脱敏调试包。"

    const val PRIVACY = "数据与凭据仅存本机，凭据用 Android Keystore AES-GCM 加密，系统备份已关闭；无广告、统计 SDK 或云端账号。顶栏眼睛按钮一键脱敏车牌与地址，调试包导出前自动二次脱敏；日志仅留最近 3 天。手动备份包含本地记录与全部设置（电价、实际电费、布局等，不含登录凭据），导出时可选择脱敏分析版（隐藏车牌、VIN、地址、坐标等且不可导入恢复）；卸载会清除数据，请先导出备份。"

    const val DISCLAIMER = "非官方个人工具，与小米公司无关；接口非公开，可能变更或失效，风险自负。当前仅读取数据，不含控车操作。"

    val changelog: List<ChangelogEntry> = listOf(
        ChangelogEntry(
            version = "1.13.4",
            commit = "2cfd143",
            date = "2027-01-03",
            changes = listOf(
                "应用内通知条改用当前 APP 车辆轮廓图标，删除旧版绿色图标资源；宽度按文字实际长度自适应，图标与文字居中",
                "通知条增加与背景反差的外框（深色模式浅框、浅色模式深框），不再与画布混在一起"
            )
        ),
        ChangelogEntry(
            version = "1.13.3",
            commit = "a0fe36a",
            date = "2027-01-03",
            changes = listOf(
                "应用内提示条改为与卡片一致的深浅色样式，固定位于底部导航上方、带应用小图标且单行显示",
                "精简 App 内历史更新日志为每版两三句；调整打包顺序，确保最新版本显示真实 commit 而非 PENDING"
            )
        ),
        ChangelogEntry(
            version = "1.13.2",
            commit = "feb0f0c",
            date = "2027-01-03",
            changes = listOf(
                "开发者调试界面新增「模拟更新弹框」，可预览更新框但不改动真实提醒状态",
                "全应用提示改为即时替换式应用内提示条，新提示直接顶掉前一条"
            )
        ),
        ChangelogEntry(
            version = "1.13.1",
            commit = "061e629",
            date = "2027-01-03",
            changes = listOf(
                "「检查更新」移到设置页分享按钮下方，关于页不再重复显示",
                "移除应用图标切换功能并固定当前图标；后台通知改为「米车助手 · 持续为您监测爱车状态」"
            )
        ),
        ChangelogEntry(
            version = "1.13.0",
            commit = "b644f0c",
            date = "2027-01-03",
            changes = listOf(
                "新增 GitHub Release 更新提醒：跨天首次前台检查并推送通知，点击打开更新框",
                "更新框支持忽略本次更新、下次提醒与跳转下载页，设置页提供手动检查更新"
            )
        ),
        ChangelogEntry(
            version = "1.12.1",
            commit = "a006029",
            date = "2027-01-03",
            changes = listOf(
                "模拟车辆不再参与同步与轮询，也不会被同步清理，只能在调试界面删除",
                "顶栏胶囊动画改为右侧固定、仅左侧宽度缓动，消除跳动"
            )
        ),
        ChangelogEntry(
            version = "1.12.0",
            commit = "9003558",
            date = "2027-01-03",
            changes = listOf(
                "各模块页左上角标题改为当前车辆名，恢复总览编辑按钮",
                "顶栏右侧操作收为透明长条胶囊，默认仅展开箭头与设置，点击展开编辑/同步/隐私/主题"
            )
        ),
        ChangelogEntry(
            version = "1.11.0",
            commit = "3c300db",
            date = "2027-01-02",
            changes = listOf(
                "总览大框换成压缩实拍图并融入顶栏，滚动时自动吸附（上滑 20% 收起、下拉 50% 展开）",
                "关于页版本号连点 5 次进入开发者调试界面，可增删模拟车与查看日志"
            )
        ),
        ChangelogEntry(
            version = "1.10.0",
            commit = "a651d22",
            date = "2027-01-02",
            changes = listOf(
                "支持一人多车：多车数据按 vid 隔离，总览顶部可切换车辆",
                "修复多车同步错车与解绑后同步不上，新增顶部车辆大框"
            )
        ),
        ChangelogEntry(
            version = "1.9.4",
            commit = "32cc221",
            date = "2026-12-31",
            changes = listOf(
                "行程筛选新增 5–500km 距离阈值滑块，支持长途/短途切换",
                "修复足迹地图长途轨迹偏红：改为完整轨迹算速后再抽稀着色"
            )
        ),
        ChangelogEntry(
            version = "1.9.3",
            commit = "6fd0377",
            date = "2026-12-31",
            changes = listOf(
                "行程页先显示最近 60 条行程，其余后台分批加载，打开更快",
                "足迹轨迹改为按需加载，同步后仅增量刷新变化数据"
            )
        ),
        ChangelogEntry(
            version = "1.9.2",
            commit = "1a17b28",
            date = "2026-12-31",
            changes = listOf(
                "恢复「续航(WLTC)」卡片名称与数据，动态续航保持正确显示"
            )
        ),
        ChangelogEntry(
            version = "1.9.1",
            commit = "936345c",
            date = "2026-12-31",
            changes = listOf(
                "修复「近30天能耗」数值错误，改为展示超越车友百分比圆环",
                "修复「动态续航」误读 CLTC，改为读取实时动态续航"
            )
        ),
        ChangelogEntry(
            version = "1.9.0",
            commit = "bf77be6",
            date = "2026-12-31",
            changes = listOf(
                "底部导航改为贴底通栏，选中项仅高亮图标与文字",
                "「驾驶方式」改为占比条，新增「近30天能耗」卡片"
            )
        ),
        ChangelogEntry(
            version = "1.8.0",
            commit = "afdc747",
            date = "2026-12-31",
            changes = listOf(
                "界面视觉升级：渐变背景、微渐变卡片与细描边，文字收小、排版更紧凑",
                "顶栏改大标题圆形按钮，底部导航改悬浮胶囊"
            )
        ),
        ChangelogEntry(
            version = "1.7.0",
            commit = "5bdf549",
            date = "2026-12-31",
            changes = listOf(
                "「车况」合并进「总览」，底部模块调整为总览、行程、统计、充电",
                "右上角新增深浅色主题切换按钮"
            )
        ),
        ChangelogEntry(
            version = "1.6.2",
            commit = "9636488",
            date = "2026-12-31",
            changes = listOf(
                "实时状态「最近刷新」精确到秒，其余时间格式不变",
                "收紧版本规则：小修小补提升 patch，新增功能提升 minor"
            )
        ),
        ChangelogEntry(
            version = "1.6.1",
            commit = "fe98d61",
            date = "2026-12-31",
            changes = listOf(
                "优化卡片时间显示与长数值自适应字号，2/3 行卡片改为垂直居中"
            )
        ),
        ChangelogEntry(
            version = "1.6.0",
            commit = "b17e5e9",
            date = "2026-12-31",
            changes = listOf(
                "备份导出新增脱敏分析版，覆盖车牌、VIN、地址、坐标等敏感信息",
                "脱敏备份带标记且拒绝导入恢复，避免覆盖真实数据"
            )
        ),
        ChangelogEntry(
            version = "1.5.0",
            commit = "36f3971",
            date = "2026-12-31",
            changes = listOf(
                "悬浮通知按权限自动降级，设置页新增权限状态入口",
                "小卡片配色收敛为中性主色 + 绿/琥珀/红语义色，主数值统一放大"
            )
        ),
        ChangelogEntry(
            version = "1.4.2",
            commit = "5db992b",
            date = "2026-12-31",
            changes = listOf(
                "修复长行程轨迹整条橙色：改为先在完整轨迹算速再抽稀着色"
            )
        ),
        ChangelogEntry(
            version = "1.4.1",
            commit = "284950c",
            date = "2026-12-31",
            changes = listOf(
                "轨迹最顺畅路段改为亮绿并移除色带下方文字注释"
            )
        ),
        ChangelogEntry(
            version = "1.4.0",
            commit = "0636d5e",
            date = "2026-12-31",
            changes = listOf(
                "实时轮询按前后台调整间隔，后台至少 60 秒以降低耗电",
                "设置页「实时状态」新增生效周期说明"
            )
        ),
        ChangelogEntry(
            version = "1.3.0",
            commit = "9a67279",
            date = "2026-12-31",
            changes = listOf(
                "行程轨迹按最高速度归一化着色，修复慢速行程误显绿色",
                "95 分位基准封顶 120 km/h，图例补充着色说明"
            )
        ),
        ChangelogEntry(
            version = "1.2.0",
            commit = "8ab0577",
            date = "2026-12-31",
            changes = listOf(
                "按用户备份更新默认布局（61 张自适应卡片）与底栏模块顺序",
                "已有用户布局不受影响，可通过重置或重新导入查看"
            )
        ),
        ChangelogEntry(
            version = "1.1.1",
            commit = "d071285",
            date = "2026-12-31",
            changes = listOf(
                "修复自定义刷新间隔看不到设置值，周期标题与输入框实时回显"
            )
        ),
        ChangelogEntry(
            version = "1.1.0",
            commit = "1ad3034",
            date = "2026-12-31",
            changes = listOf(
                "实时轮询改为请求全部车况 iid，所有实时状态卡片同步刷新",
                "添加卡片选择器按数据来源重新分类，明确 minor/patch 版本规则"
            )
        ),
        ChangelogEntry(
            version = "1.0.64",
            commit = "d0b5ea6",
            date = "2026-12-30",
            changes = listOf(
                "修复全宽 KPI 卡片多行对齐，自适应高度按两行卡片显示"
            )
        ),
        ChangelogEntry(
            version = "1.0.63",
            commit = "a28d75c",
            date = "2026-12-30",
            changes = listOf(
                "自动同步新增 2/12/24 小时与自定义周期，新增实时状态高频轮询",
                "新增车辆异常提醒与后台保活开关，支持忽略电池优化"
            )
        ),
        ChangelogEntry(
            version = "1.0.62",
            commit = "5c00635",
            date = "2026-12-30",
            changes = listOf(
                "轨迹速度着色改为绝对阈值六档渐变，兼顾城市与高速"
            )
        ),
        ChangelogEntry(
            version = "1.0.61",
            commit = "63b6bb1",
            date = "2026-12-30",
            changes = listOf(
                "合并重复卡片并迁移旧布局；卡片宽高新增「自适应」并设为默认"
            )
        ),
        ChangelogEntry(
            version = "1.0.60",
            commit = "be008cf",
            date = "2026-12-30",
            changes = listOf(
                "布局编辑支持取消与快照恢复，卡片可调整宽高与低/高隐藏第三行"
            )
        ),
        ChangelogEntry(
            version = "1.0.59",
            commit = "7534d6e",
            date = "2026-12-30",
            changes = listOf(
                "修复着色轨迹线过细，回放控制收进地图控制栏并支持全屏回放"
            )
        ),
        ChangelogEntry(
            version = "1.0.58",
            commit = "ce845f9",
            date = "2026-12-30",
            changes = listOf(
                "轨迹按行驶速度分段渐变着色，新增回放速度气泡与时间解析"
            )
        ),
        ChangelogEntry(
            version = "1.0.57",
            commit = "1eabdb1",
            date = "2026-12-30",
            changes = listOf(
                "地图双击与上滑手势优化；停车位置改实时定位并新增 7 张挖掘卡片",
                "原始记录浏览器新增 iid 探测入口"
            )
        ),
        ChangelogEntry(
            version = "1.0.56",
            commit = "a97a65a",
            date = "2026-12-30",
            changes = listOf(
                "深色地图滤镜改为反转亮度、保留色相，水域绿地与 POI 色彩更自然"
            )
        ),
        ChangelogEntry(
            version = "1.0.55",
            commit = "ad9570d",
            date = "2026-12-30",
            changes = listOf(
                "修复深色地图瓦片模糊，改回绘制时颜色矩阵并采用蓝黑配色"
            )
        ),
        ChangelogEntry(
            version = "1.0.54",
            commit = "0774de5",
            date = "2026-12-30",
            changes = listOf(
                "深色主题对齐小米汽车 App 中性近黑与蓝色强调，地图瓦片同步重着色"
            )
        ),
        ChangelogEntry(
            version = "1.0.53",
            commit = "8464cca",
            date = "2026-12-30",
            changes = listOf(
                "修复定位与停车位置偏移约 500m，统一转换到 GCJ-02",
                "「我的位置」新增朝向扇形与防跳动，车辆标记改为导航箭头"
            )
        ),
        ChangelogEntry(
            version = "1.0.52",
            commit = "db690d6",
            date = "2026-12-30",
            changes = listOf(
                "修复停车地图小卡片不显示车辆点，新增「我的位置」与定位按钮",
                "默认布局按备份更新，添加卡片选择器改两列预览，支持删除自定义模块"
            )
        ),
        ChangelogEntry(
            version = "1.0.51",
            commit = "84e79ed",
            date = "2026-12-30",
            changes = listOf(
                "新增停车时间、停车地图小卡片与全屏地图，车型车牌拆为独立卡片"
            )
        ),
        ChangelogEntry(
            version = "1.0.50",
            commit = "827e704",
            date = "2026-12-30",
            changes = listOf(
                "编辑模式支持卡片跨组拖动与卡片组跨模块移动，保留自定义名称"
            )
        ),
        ChangelogEntry(
            version = "1.0.49",
            commit = "2776faf",
            date = "2026-12-30",
            changes = listOf(
                "新增 27 张行车/充电/月度小卡片，可在编辑模式自由加入卡片组"
            )
        ),
        ChangelogEntry(
            version = "1.0.48",
            commit = "2ce9e5e",
            date = "2026-12-30",
            changes = listOf(
                "编辑模式支持长按拖拽排序与小卡片重命名，修复加号重复问题"
            )
        ),
        ChangelogEntry(
            version = "1.0.47",
            commit = "e28d5bc",
            date = "2026-12-30",
            changes = listOf(
                "修复隔多日未打开行程补不全：逐日补探并延长空日期缓存有效期",
                "开启自动同步时，打开 App 若超时立即后台增量补同步"
            )
        ),
        ChangelogEntry(
            version = "1.0.46",
            commit = "676dacd",
            date = "2026-12-30",
            changes = listOf(
                "修复行程漏拉与失败丢弃，改为待补队列按退避重试并后台自动补拉"
            )
        ),
        ChangelogEntry(
            version = "1.0.45",
            commit = "af67f94",
            date = "2026-12-29",
            changes = listOf(
                "新增 R2 自定义布局，可自由组合总览/车况/统计卡片与底栏模块"
            )
        ),
        ChangelogEntry(
            version = "1.0.44",
            commit = "4f857a2",
            date = "2026-12-28",
            changes = listOf(
                "充电页月度柱状图同时显示充电度数与电费"
            )
        ),
        ChangelogEntry(
            version = "1.0.43",
            commit = "a1392f7",
            date = "2026-12-28",
            changes = listOf(
                "月度统计卡片改三列均分；备份纳入全部本地用户设置"
            )
        ),
        ChangelogEntry(
            version = "1.0.42",
            commit = "1f02d6d",
            date = "2026-12-28",
            changes = listOf(
                "应用图标设置精简为两个图框，月度统计卡片改为三列网格对齐"
            )
        ),
        ChangelogEntry(
            version = "1.0.41",
            commit = "e9699d0",
            date = "2026-12-28",
            changes = listOf(
                "修复点设置崩溃，月度统计改为紧凑两行布局"
            )
        ),
        ChangelogEntry(
            version = "1.0.40",
            commit = "9a32a66",
            date = "2026-12-28",
            changes = listOf(
                "电价统一补齐 4 位小数，精简小字说明，驾驶方式标签分列两端"
            )
        ),
        ChangelogEntry(
            version = "1.0.39",
            commit = "094e61a",
            date = "2026-12-28",
            changes = listOf(
                "启用流线光带版新图标，设置页新增图标切换与自定义图片入口"
            )
        ),
        ChangelogEntry(
            version = "1.0.38",
            commit = "71789c0",
            date = "2026-12-28",
            changes = listOf(
                "优化输入法避让；分时电价支持 4 位小数与新增默认电价"
            )
        ),
        ChangelogEntry(
            version = "1.0.37",
            commit = "cf7d7da",
            date = "2026-12-28",
            changes = listOf(
                "电价设置入口移至充电页右上角，时段支持跨天"
            )
        ),
        ChangelogEntry(
            version = "1.0.36",
            commit = "6c0132f",
            date = "2026-12-28",
            changes = listOf(
                "充电模块新增分时电价与电费估算，支持单条记录设置实际电费"
            )
        ),
        ChangelogEntry(
            version = "1.0.35",
            commit = "3e7a0d6",
            date = "2026-12-27",
            changes = listOf(
                "指标小卡片统一归入标题模块，足迹地图新增路线/区域点亮切换"
            )
        ),
        ChangelogEntry(
            version = "1.0.34",
            commit = "d749c65",
            date = "2026-12-27",
            changes = listOf(
                "诊断日志按天滚动仅留 3 天；接口自适应限流与同步进度展示增强"
            )
        ),
        ChangelogEntry(
            version = "1.0.33",
            commit = "be8dd9d",
            date = "2026-12-27",
            changes = listOf(
                "统一失败路径异常记录，新增脱敏调试包 ZIP 导出与分享"
            )
        ),
        ChangelogEntry(
            version = "1.0.32",
            commit = "e31149f",
            date = "2026-12-27",
            changes = listOf(
                "旧游标自动修复与断点续跑增强，补全充电月份与月度活跃日"
            )
        ),
        ChangelogEntry(
            version = "1.0.31",
            commit = "f6e2cf6",
            date = "2026-12-27",
            changes = listOf(
                "识别 HTTP 200 业务错误并指数退避重试，主动探测近 45 天补行程"
            )
        ),
        ChangelogEntry(
            version = "1.0.30",
            commit = "a802499",
            date = "2026-12-26",
            changes = listOf(
                "顶栏新增一键隐私脱敏，覆盖车牌、地址、行程起终点与地图气泡"
            )
        ),
        ChangelogEntry(
            version = "1.0.29",
            commit = "689b106",
            date = "2026-12-26",
            changes = listOf(
                "修复扫码切后台二维码提前失效，会话与轮询迁至进程级控制器"
            )
        ),
        ChangelogEntry(
            version = "1.0.28",
            commit = "27acfdc",
            date = "2026-12-26",
            changes = listOf(
                "车况状态文案与配色统一，车窗显示打开百分比，卡片重排"
            )
        ),
        ChangelogEntry(
            version = "1.0.27",
            commit = "de2c257",
            date = "2026-12-26",
            changes = listOf(
                "车况状态文案对齐官方 val_map，修正前后备箱与充电口语义色"
            )
        ),
        ChangelogEntry(
            version = "1.0.26",
            commit = "6055e06",
            date = "2026-12-26",
            changes = listOf(
                "修复地图首次空白，移除定位按钮，缩放与全屏改图标按钮"
            )
        ),
        ChangelogEntry(
            version = "1.0.25",
            commit = "dc69791",
            date = "2026-12-26",
            changes = listOf(
                "全 App 信息层级重排，统计页拆分月度统计与行程之最"
            )
        ),
        ChangelogEntry(
            version = "1.0.24",
            commit = "2927352",
            date = "2026-12-26",
            changes = listOf(
                "车况请求补齐 33 项，定时充电与远程启动时间兼容多种格式"
            )
        ),
        ChangelogEntry(
            version = "1.0.23",
            commit = "a74b3ba",
            date = "2026-12-26",
            changes = listOf(
                "重写累计里程曲线手势，区分滚动与双指缩放并优化绘制性能"
            )
        ),
        ChangelogEntry(
            version = "1.0.22",
            commit = "122469c",
            date = "2026-12-26",
            changes = listOf(
                "图表与地图控件完善；备份改 ZIP 可加密，新增「分享米车助手 APK」"
            )
        ),
        ChangelogEntry(
            version = "1.0.21",
            commit = "270773b",
            date = "2026-12-26",
            changes = listOf(
                "选中设备后统一 deviceId，同步增加 4 分钟超时兜底"
            )
        ),
        ChangelogEntry(
            version = "1.0.20",
            commit = "7c2d48a",
            date = "2026-12-26",
            changes = listOf(
                "设备号固定复用，清除手动配置仍保留上次设备号"
            )
        ),
        ChangelogEntry(
            version = "1.0.19",
            commit = "2bb539c",
            date = "2026-12-26",
            changes = listOf(
                "扫码后优先列出常用设备，设置页新增手动配置入口"
            )
        ),
        ChangelogEntry(
            version = "1.0.18",
            commit = "ef4ca7a",
            date = "2026-12-25",
            changes = listOf(
                "底栏调整为总览、车况、行程、能效、充电，以 v1.0.17 为稳定基线"
            )
        ),
        ChangelogEntry(
            version = "1.0.17",
            commit = "9511e5d",
            date = "2026-12-25",
            changes = listOf(
                "行程卡片折叠行文案简化"
            )
        ),
        ChangelogEntry(
            version = "1.0.16",
            commit = "2ad5bd7",
            date = "2026-12-25",
            changes = listOf(
                "行程卡片直接展示最高车速、能耗与 NOA 里程，地图随主题切换配色"
            )
        ),
        ChangelogEntry(
            version = "1.0.15",
            commit = "1c0349b",
            date = "2026-12-25",
            changes = listOf(
                "关于页更新日志移至最下方默认收起，新增调试信息入口与保存二维码"
            )
        ),
        ChangelogEntry(
            version = "1.0.14",
            commit = "b2d7158",
            date = "2026-12-25",
            changes = listOf(
                "修复扫码后 401，对齐网页版最小请求并修正 UA 与设备信息"
            )
        ),
        ChangelogEntry(
            version = "1.0.13",
            commit = "e5e5710",
            date = "2026-12-25",
            changes = listOf(
                "地图点击起终点气泡显示地点名，选中行程信息合并到列表顶部"
            )
        ),
        ChangelogEntry(
            version = "1.0.12",
            commit = "94dfe45",
            date = "2026-12-25",
            changes = listOf(
                "登录每次扫码使用独立设备号，修复同机登录顶掉小米汽车 App"
            )
        ),
        ChangelogEntry(
            version = "1.0.11",
            commit = "776d0c9",
            date = "2026-12-25",
            changes = listOf(
                "充电列表限高独立滚动，统一圆角、间距与配色样式"
            )
        ),
        ChangelogEntry(
            version = "1.0.10",
            commit = "b361ec5",
            date = "2026-12-25",
            changes = listOf(
                "地图拖动缩放时不再带动页面滚动"
            )
        ),
        ChangelogEntry(
            version = "1.0.9",
            commit = "69145da",
            date = "2026-12-25",
            changes = listOf(
                "地图起点蓝点与终点红点调整为 8dp"
            )
        ),
        ChangelogEntry(
            version = "1.0.8",
            commit = "77d880f",
            date = "2026-12-25",
            changes = listOf(
                "登录与同步改用本机设备信息，deviceId 固定复用"
            )
        ),
        ChangelogEntry(
            version = "1.0.7",
            commit = "3a4652c",
            date = "2026-12-25",
            changes = listOf(
                "卡片数据分行显示，登录失效仍可查看本地历史数据"
            )
        ),
        ChangelogEntry(
            version = "1.0.6",
            commit = "1168147",
            date = "2026-12-25",
            changes = listOf(
                "补齐网页版差异，地图支持全屏与地点气泡，适配全面屏安全区"
            )
        ),
        ChangelogEntry(
            version = "1.0.5",
            commit = "1333608",
            date = "2026-12-25",
            changes = listOf(
                "行程与常去地点限高滚动，足迹地图上移，修复切换行程地图空白"
            )
        ),
        ChangelogEntry(
            version = "1.0.4",
            commit = "7f87e35",
            date = "2026-12-25",
            changes = listOf(
                "里程曲线与月度柱状图支持滑动，轨迹回放优化，清空数据需确认"
            )
        ),
        ChangelogEntry(
            version = "1.0.3",
            commit = "938a0fe",
            date = "2026-12-24",
            changes = listOf(
                "修复扫码切 App 误报过期与拉数据失败，新增诊断日志"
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
                "修复登录后拉取数据失败与二维码提前过期"
            )
        ),
        ChangelogEntry(
            version = "1.0.0",
            commit = "80025e2",
            date = "2026-12-24",
            changes = listOf(
                "首个版本：扫码登录、本地加密凭据、同步车辆/行程/充电/车况",
                "提供总览、行程轨迹、足迹、充电、能效、车况页与备份导入导出"
            )
        )
    )
}
