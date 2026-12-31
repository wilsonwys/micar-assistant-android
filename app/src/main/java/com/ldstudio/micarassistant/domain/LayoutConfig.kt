package com.ldstudio.micarassistant.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/** 布局中的一张卡片实例：同一张卡片（key）可以出现在不同卡片组，各自拥有独立 id */
@Serializable
data class LayoutCard(
    val id: String,
    val key: String,
    /** 卡片实例的自定义名称：空表示使用卡片目录默认标题 */
    val title: String = "",
    /** 宽度档位：默认自适应（独占一行时铺满，否则半宽） */
    val width: CardWidth = CardWidth.Auto,
    /** 高度档位：默认自适应（与同一行最高的卡片对齐） */
    val height: CardHeight = CardHeight.Auto
) {
    val displayTitle: String get() = title.ifBlank { CardCatalog.title(key) }
}

/** 卡片宽度档位：自适应（独占一行时全宽）/ 窄（半宽）/ 宽（全宽） */
@Serializable
enum class CardWidth { Auto, Half, Full }

/** 卡片高度档位：自适应（与同行最高卡片对齐）/ 低（2 行）/ 高（3 行）/ 超高（停车地图双倍 3 行） */
@Serializable
enum class CardHeight { Auto, Low, High, Tall }

/** 模块内的卡片组：带标题，内部卡片按顺序排列 */
@Serializable
data class LayoutGroup(
    val id: String,
    val title: String,
    val cards: List<LayoutCard> = emptyList()
)

/**
 * 底栏模块：内置模块（dashboard / trips / efficiency / charging）不可删除，
 * 自定义模块 builtIn 为空；行程与充电内容固定，不支持编辑内部卡片。
 */
@Serializable
data class LayoutModule(
    val id: String,
    val title: String,
    val builtIn: String = "",
    val icon: String = "",
    val visible: Boolean = true,
    val groups: List<LayoutGroup> = emptyList()
) {
    val isCustom: Boolean get() = builtIn.isBlank()
    val isFixedContent: Boolean get() = builtIn == LayoutDefaults.TRIPS || builtIn == LayoutDefaults.CHARGING
    val route: String get() = if (builtIn.isNotBlank()) builtIn else "module/$id"
}

@Serializable
data class LayoutConfig(
    val modules: List<LayoutModule> = emptyList(),
    /** 布局结构版本，用于旧数据一次性迁移（如「车型与车牌」拆分为「车型」「车牌」） */
    val schema: Int = 0
) {
    companion object {
        /** 2：车型与车牌拆分；3：合并重复卡片并引入自适应尺寸；4：车况模块并入总览并调整内置模块顺序；5：总览补充近 30 天能耗卡片 */
        const val SCHEMA_VERSION = 5
        fun default(): LayoutConfig = LayoutDefaults.default()
    }
}

enum class CardSize { Kpi, Info, Wide }

data class CardDef(
    val key: String,
    val title: String,
    val category: String,
    val size: CardSize
)

/** 卡片选择器中的分类名称：按数据来源划分，所有实时 iid 卡片统一归入「实时状态」 */
object CardCategories {
    const val REALTIME = "实时状态"
    const val DRIVING = "行车"
    const val CHARGING = "充电"
    const val MONTHLY = "月度"
    const val VEHICLE = "车辆与停车"
    const val CHARTS = "图表与统计"
}

/** 可组件化卡片的统一目录（供卡片选择器、编辑标题与布局校验使用） */
object CardCatalog {
    val all: List<CardDef> = listOf(
        // 实时状态：全部来自车况 iid，由实时轮询一次请求同步刷新，卡片带绿点标记
        CardDef("dash.battery", "剩余电量", CardCategories.REALTIME, CardSize.Kpi),
        CardDef("dash.range", "动态续航", CardCategories.REALTIME, CardSize.Kpi),
        CardDef("dash.total_mileage", "累计里程", CardCategories.REALTIME, CardSize.Kpi),
        CardDef("status.cltc_range", "续航(CLTC)", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.wltc_range", "续航(WLTC)", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.charge_port", "充电口", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.speed", "当前车速", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.gear", "档位", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.timestamp", "数据时间", CardCategories.REALTIME, CardSize.Info),
        // 实时状态：门舱与锁闭
        CardDef("status.lock", "车锁", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.frunk", "前备箱", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.trunk", "后备箱", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.window_fl", "主驾车窗", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.window_fr", "副驾车窗", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.window_rl", "左后车窗", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.window_rr", "右后车窗", CardCategories.REALTIME, CardSize.Info),
        // 实时状态：空调与座舱
        CardDef("status.ac", "空调", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.target_temp", "空调温度", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.in_temp", "车内温度", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.defrost", "前挡除雾", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.rear_defrost", "后档加热", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.max_cool", "极速制冷", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.max_heat", "极速制热", CardCategories.REALTIME, CardSize.Info),
        // 实时状态：胎压
        CardDef("status.tire_fl", "主驾胎压", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.tire_fr", "副驾胎压", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.tire_rl", "左后胎压", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.tire_rr", "右后胎压", CardCategories.REALTIME, CardSize.Info),
        // 实时状态：远程与定时
        CardDef("status.sentry", "哨兵模式", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.remote_start", "远程启动", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.remote_start_time", "远程启动时间", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.scheduled_charge", "定时充电", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.scheduled_start", "定时充电开始", CardCategories.REALTIME, CardSize.Info),
        CardDef("status.scheduled_end", "定时充电结束", CardCategories.REALTIME, CardSize.Info),
        // 行车：电耗、行程与驾驶派生指标
        CardDef("dash.avg_energy", "平均电耗", CardCategories.DRIVING, CardSize.Kpi),
        CardDef("dash.recent_trips", "近期行程", CardCategories.DRIVING, CardSize.Kpi),
        CardDef("dash.today_trips", "今日行程", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.trips30", "近 30 天行程", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.km30", "近 30 天里程", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.latest_trip", "最近行程", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.today_km", "今日里程", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.today_duration", "今日驾驶时长", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.yesterday_km", "昨日里程", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.week_km", "本周里程", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.week_trips", "本周行程", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.km7", "近 7 天里程", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.month_km", "本月里程", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.month_trips", "本月行程", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.avg_trip_km", "平均单次里程", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.avg_trip_duration", "平均单次时长", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.longest_trip", "最长单次行程", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.max_speed", "最高车速", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.ad_km", "辅助驾驶里程", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.ad_percent", "辅助驾驶占比", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.apa_count", "自动泊车次数", CardCategories.DRIVING, CardSize.Info),
        CardDef("dash.avp_count", "代客泊车次数", CardCategories.DRIVING, CardSize.Info),
        // 充电：充电次数、电量与时长统计
        CardDef("dash.charge_count", "充电次数", CardCategories.CHARGING, CardSize.Kpi),
        CardDef("dash.latest_charge", "最近充电", CardCategories.CHARGING, CardSize.Info),
        CardDef("dash.latest_charge_energy", "最近充电电量", CardCategories.CHARGING, CardSize.Info),
        CardDef("dash.today_charge_energy", "今日充电电量", CardCategories.CHARGING, CardSize.Info),
        CardDef("dash.today_charge_count", "今日充电次数", CardCategories.CHARGING, CardSize.Info),
        CardDef("dash.month_charge_energy", "本月充电电量", CardCategories.CHARGING, CardSize.Info),
        CardDef("dash.month_charge_count", "本月充电次数", CardCategories.CHARGING, CardSize.Info),
        CardDef("dash.avg_charge_energy", "平均单次充电量", CardCategories.CHARGING, CardSize.Info),
        CardDef("dash.total_charge_energy", "累计充电电量", CardCategories.CHARGING, CardSize.Info),
        CardDef("dash.dc_charge_count", "快充次数", CardCategories.CHARGING, CardSize.Info),
        CardDef("dash.ac_charge_count", "慢充次数", CardCategories.CHARGING, CardSize.Info),
        CardDef("dash.latest_charge_duration", "最近充电时长", CardCategories.CHARGING, CardSize.Info),
        // 月度：当前自然月的月度统计
        CardDef("dash.month_avail_days", "本月活跃天数", CardCategories.MONTHLY, CardSize.Info),
        CardDef("dash.month_energy", "本月总耗电", CardCategories.MONTHLY, CardSize.Info),
        CardDef("dash.month_avg_energy", "本月平均电耗", CardCategories.MONTHLY, CardSize.Info),
        CardDef("dash.month_max_trip", "本月单次最远", CardCategories.MONTHLY, CardSize.Info),
        CardDef("dash.month_drive_energy_pct", "本月驱动能耗占比", CardCategories.MONTHLY, CardSize.Info),
        CardDef("dash.month_climate_energy_pct", "本月空调能耗占比", CardCategories.MONTHLY, CardSize.Info),
        // 车辆与停车：车辆身份、相伴天数与停车信息
        CardDef("dash.vehicle_name", "车辆", CardCategories.VEHICLE, CardSize.Info),
        CardDef("dash.vehicle_model", "车型", CardCategories.VEHICLE, CardSize.Info),
        CardDef("dash.vehicle_plate", "车牌", CardCategories.VEHICLE, CardSize.Info),
        CardDef("dash.daily_km", "日均里程", CardCategories.VEHICLE, CardSize.Info),
        CardDef("dash.bind_days", "相伴天数", CardCategories.VEHICLE, CardSize.Info),
        CardDef("dash.best_energy", "最佳电耗", CardCategories.VEHICLE, CardSize.Info),
        CardDef("dash.last_trip_score", "上次行程评分", CardCategories.VEHICLE, CardSize.Info),
        CardDef("dash.parking", "停车位", CardCategories.VEHICLE, CardSize.Info),
        CardDef("dash.parking_time", "停车时间", CardCategories.VEHICLE, CardSize.Info),
        CardDef("dash.parking_map", "停车地图", CardCategories.VEHICLE, CardSize.Info),
        // 图表与统计：整行卡片
        CardDef("dash.drive_mode", "驾驶方式", CardCategories.CHARTS, CardSize.Wide),
        CardDef("dash.energy30", "近30天能耗", CardCategories.CHARTS, CardSize.Wide),
        CardDef("dash.mileage_curve", "累计里程增长曲线", CardCategories.CHARTS, CardSize.Wide),
        CardDef("dash.monthly_mileage", "月度里程趋势", CardCategories.CHARTS, CardSize.Wide),
        CardDef("eff.month_list", "月度统计列表", CardCategories.CHARTS, CardSize.Wide),
        CardDef("eff.extreme_duration", "行程之最 · 里程与时长", CardCategories.CHARTS, CardSize.Wide),
        CardDef("eff.extreme_time", "行程之最 · 出发与抵达", CardCategories.CHARTS, CardSize.Wide),
        CardDef("eff.extreme_energy", "行程之最 · 速度与能耗", CardCategories.CHARTS, CardSize.Wide),
        CardDef("eff.extreme_score", "行程之最 · 驾驶评分", CardCategories.CHARTS, CardSize.Wide)
    )

    private val index: Map<String, CardDef> = all.associateBy { it.key }

    fun find(key: String): CardDef? = index[key]

    fun title(key: String): String = index[key]?.title ?: key

    /** 停车地图卡片：支持标准 3 行高度与双倍 3 行高度 */
    const val PARKING_MAP_KEY = "dash.parking_map"

    /** 卡片默认宽度：整行卡片为宽，其余自适应 */
    fun defaultWidth(def: CardDef): CardWidth =
        if (def.size == CardSize.Wide) CardWidth.Full else CardWidth.Auto

    /** 卡片默认高度：自适应 */
    fun defaultHeight(def: CardDef): CardHeight = CardHeight.Auto

    /** 卡片自身内容所需的标准高度：KPI 与停车地图为 3 行高度，其余为 2 行高度 */
    fun naturalHeight(def: CardDef): CardHeight = when {
        def.key == PARKING_MAP_KEY -> CardHeight.High
        def.size == CardSize.Kpi -> CardHeight.High
        else -> CardHeight.Low
    }

    /** 全宽 KPI 卡把第二、三行合并到数值同一行；停车地图与信息卡不适用 */
    fun usesInlineSub(def: CardDef?, width: CardWidth): Boolean =
        width == CardWidth.Full && def?.size == CardSize.Kpi

    /** 给定解析后的宽度下的自然高度：全宽 KPI 合并为一行数值/说明，只需两行高度 */
    fun effectiveNaturalHeight(def: CardDef?, width: CardWidth): CardHeight {
        val natural = def?.let { naturalHeight(it) } ?: CardHeight.Low
        return if (usesInlineSub(def, width) && natural == CardHeight.High) CardHeight.Low else natural
    }

    /** 整行图表类卡片不提供尺寸调整，其余小卡片可调整宽高 */
    fun supportsResize(def: CardDef): Boolean = def.size != CardSize.Wide

    fun widthOptions(): List<CardWidth> = listOf(CardWidth.Auto, CardWidth.Half, CardWidth.Full)

    /** 可选高度：所有卡片默认自适应；停车地图另有标准 3 行 / 双倍 3 行，其余为低（2 行）/ 高（3 行） */
    fun heightOptions(def: CardDef): List<CardHeight> =
        if (def.key == PARKING_MAP_KEY) listOf(CardHeight.Auto, CardHeight.High, CardHeight.Tall)
        else listOf(CardHeight.Auto, CardHeight.Low, CardHeight.High)

    /** 按出现顺序分组的卡片目录（实时状态 / 行车 / 充电 / 月度 / 车辆与停车 / 图表与统计） */
    fun grouped(): List<Pair<String, List<CardDef>>> =
        all.groupBy { it.category }.map { (category, defs) -> category to defs }
}

/** 自定义模块可选图标 key */
object ModuleIcons {
    const val DEFAULT = "widgets"
    val KEYS: List<String> = listOf(
        "dashboard", "status", "car", "bolt", "insights", "star",
        "favorite", "home", "place", "receipt", "widgets", "flag"
    )

    fun normalize(key: String?): String = key?.takeIf { it in KEYS } ?: DEFAULT
}

object LayoutDefaults {
    const val DASHBOARD = "dashboard"
    const val TRIPS = "trips"
    const val EFFICIENCY = "efficiency"
    const val CHARGING = "charging"

    val BUILT_IN_KEYS: List<String> = listOf(DASHBOARD, TRIPS, EFFICIENCY, CHARGING)

    fun titleOf(builtIn: String): String = when (builtIn) {
        DASHBOARD -> "总览"
        TRIPS -> "行程"
        EFFICIENCY -> "统计"
        CHARGING -> "充电"
        else -> "模块"
    }

    fun iconOf(builtIn: String): String = when (builtIn) {
        DASHBOARD -> "dashboard"
        TRIPS -> "car"
        EFFICIENCY -> "insights"
        CHARGING -> "bolt"
        else -> ModuleIcons.DEFAULT
    }

    // 默认布局：总览（含原车况卡片组）→ 行程 → 统计 → 充电；模块顺序、卡片组、卡片顺序与自定义名称沿用当前布局
    fun default(): LayoutConfig = LayoutConfig(
        modules = listOf(
            defaultDashboard(),
            defaultFixed(TRIPS),
            defaultEfficiency(),
            defaultFixed(CHARGING)
        ),
        schema = LayoutConfig.SCHEMA_VERSION
    )

    fun builtInModule(key: String): LayoutModule = when (key) {
        DASHBOARD -> defaultDashboard()
        TRIPS -> defaultFixed(TRIPS)
        EFFICIENCY -> defaultEfficiency()
        CHARGING -> defaultFixed(CHARGING)
        else -> defaultFixed(key)
    }

    private fun card(key: String, id: String = "def_$key", title: String = "") =
        LayoutCard(id = id, key = key, title = title)

    private fun group(id: String, title: String, cards: List<LayoutCard>) =
        LayoutGroup(id = id, title = title, cards = cards)

    private fun defaultFixed(key: String) = LayoutModule(
        id = key,
        title = titleOf(key),
        builtIn = key,
        icon = iconOf(key),
        visible = true,
        groups = emptyList()
    )

    private fun defaultDashboard() = LayoutModule(
        id = DASHBOARD,
        title = titleOf(DASHBOARD),
        builtIn = DASHBOARD,
        icon = iconOf(DASHBOARD),
        groups = listOf(
            group(
                "dash_vehicle", "车辆信息",
                listOf(
                    card("status.speed", id = "card_c34d9b67"),
                    card("status.gear"),
                    card("status.lock", id = "card_e6f105db"),
                    card("status.ac", id = "card_1e6b3572"),
                    card("dash.vehicle_name"),
                    card("dash.vehicle_model", id = "def_dash.vehicle_plate_model"),
                    card("dash.vehicle_plate"),
                    card("dash.latest_trip", id = "card_2d17c7f3"),
                    card("dash.parking_time", id = "card_e135c775"),
                    card("dash.parking", title = "车位号"),
                    card("dash.parking_map", id = "card_41042dc6")
                )
            ),
            group(
                "dash_core", "核心指标",
                listOf(
                    card("status.wltc_range", id = "card_988baf0c"),
                    card("status.cltc_range", id = "card_63a7de89"),
                    card("dash.battery"),
                    card("dash.total_mileage"),
                    card("dash.avg_energy"),
                    card("dash.charge_count")
                )
            ),
            group(
                "dash_drive", "驾驶方式",
                listOf(
                    card("dash.drive_mode")
                )
            ),
            group(
                "dash_energy", "近30天能耗",
                listOf(
                    card("dash.energy30")
                )
            ),
            group(
                "dash_brief", "行车速览",
                listOf(
                    card("dash.today_trips"),
                    card("dash.today_km"),
                    card("dash.week_trips", id = "card_2d9d4cdd"),
                    card("dash.week_km", id = "card_a95c0e67"),
                    card("dash.month_trips", id = "card_7d28c98b"),
                    card("dash.month_km", id = "card_1e4e92f8"),
                    card("dash.trips30"),
                    card("dash.km30"),
                    card("dash.latest_trip"),
                    card("dash.latest_charge")
                )
            ),
            group(
                "dash_curve", "累计里程增长曲线",
                listOf(
                    card("dash.mileage_curve")
                )
            )
        ) + defaultStatusGroups()
    )

    /** 原「车况」模块的卡片组，合并后并入总览默认布局 */
    private fun defaultStatusGroups() = listOf(
            group(
                "status_doors", "门舱与锁闭",
                listOf(
                    card("status.lock"),
                    card("status.charge_port", id = "card_c3afd8bc"),
                    card("status.frunk"),
                    card("status.trunk"),
                    card("status.window_fl"),
                    card("status.window_fr"),
                    card("status.window_rl"),
                    card("status.window_rr")
                )
            ),
            group(
                "status_cabin", "空调与座舱",
                listOf(
                    card("status.target_temp"),
                    card("status.in_temp"),
                    card("status.ac"),
                    card("status.charge_port", id = "card_be7a5892"),
                    card("status.defrost"),
                    card("status.rear_defrost"),
                    card("status.max_cool"),
                    card("status.max_heat")
                )
            ),
            group(
                "status_tire", "胎压",
                listOf(
                    card("status.tire_fl"),
                    card("status.tire_fr"),
                    card("status.tire_rl"),
                    card("status.tire_rr")
                )
            ),
            group(
                "status_remote", "远程与定时",
                listOf(
                    card("status.sentry"),
                    card("status.scheduled_charge"),
                    card("status.scheduled_start"),
                    card("status.scheduled_end"),
                    card("status.remote_start"),
                    card("status.remote_start_time", title = "上次远程启动时间")
                )
            )
    )

    private fun defaultEfficiency() = LayoutModule(
        id = EFFICIENCY,
        title = titleOf(EFFICIENCY),
        builtIn = EFFICIENCY,
        icon = iconOf(EFFICIENCY),
        groups = listOf(
            group(
                "eff_monthly", "月度里程趋势",
                listOf(
                    card("dash.monthly_mileage", id = "def_eff.monthly_mileage")
                )
            ),
            group(
                "eff_month_list", "月度统计列表",
                listOf(
                    card("eff.month_list")
                )
            ),
            group(
                "eff_extremes", "行程之最",
                listOf(
                    card("eff.extreme_duration"),
                    card("eff.extreme_time"),
                    card("eff.extreme_energy"),
                    card("eff.extreme_score")
                )
            )
        )
    )
}

/** 布局配置的纯函数操作：所有增删改排序均返回新配置，不修改入参 */
object LayoutOps {
    private val builtInSet = LayoutDefaults.BUILT_IN_KEYS.toSet()

    /** 旧版重复卡片 key 到信息更丰富版本的映射 */
    private val legacyCardKeys = mapOf(
        "status.battery" to "dash.battery",
        "status.total_mileage" to "dash.total_mileage",
        "eff.monthly_mileage" to "dash.monthly_mileage"
    )

    fun normalize(config: LayoutConfig): LayoutConfig {
        var migrated = if (config.schema < 2) migrateVehicleSplit(config) else config
        if (config.schema < 3) migrated = migrateLegacyCards(migrated)
        migrated = migrateMergeStatus(migrated)
        if (config.schema < 4) migrated = orderLegacyBuiltIns(migrated)
        if (config.schema < 5) migrated = migrateAddEnergyCard(migrated)
        val out = mutableListOf<LayoutModule>()
        val seenModuleIds = mutableSetOf<String>()
        val usedCardIds = mutableSetOf<String>()
        var customCounter = 0

        migrated.modules.forEach { raw ->
            val builtIn = raw.builtIn.takeIf { it in builtInSet }
            if (builtIn != null) {
                if (!seenModuleIds.add(builtIn)) return@forEach
                val def = LayoutDefaults.builtInModule(builtIn)
                val groups = if (def.isFixedContent) emptyList() else normalizeGroups(raw.groups, usedCardIds)
                out += def.copy(visible = raw.visible, groups = groups)
            } else {
                var id = raw.id.trim().filter { it.isLetterOrDigit() || it == '_' || it == '-' }
                if (id.isBlank() || id in seenModuleIds || id in builtInSet) {
                    do {
                        customCounter += 1
                        id = "custom_$customCounter"
                    } while (id in seenModuleIds || id in builtInSet)
                }
                seenModuleIds += id
                out += raw.copy(
                    id = id,
                    title = raw.title.trim().ifBlank { "自定义模块" },
                    builtIn = "",
                    icon = ModuleIcons.normalize(raw.icon),
                    groups = normalizeGroups(raw.groups, usedCardIds)
                )
            }
        }

        // 补齐缺失的内置模块（升级/旧备份兼容）
        LayoutDefaults.BUILT_IN_KEYS.forEach { key ->
            if (key !in seenModuleIds) {
                val def = LayoutDefaults.builtInModule(key)
                out += def.copy(groups = if (def.isFixedContent) emptyList() else normalizeGroups(def.groups, usedCardIds))
                seenModuleIds += key
            }
        }

        // 至少保留一个可见模块
        val fixed = if (out.isNotEmpty() && out.none { it.visible }) {
            out.mapIndexed { i, m -> if (i == 0) m.copy(visible = true) else m }
        } else out
        return LayoutConfig(fixed, LayoutConfig.SCHEMA_VERSION)
    }

    /** 旧版本迁移：把已取消的「车况」内置模块的卡片组并入总览，原车况模块移除；没有总览时由车况升级为总览 */
    private fun migrateMergeStatus(config: LayoutConfig): LayoutConfig {
        val statusIdx = config.modules.indexOfFirst { it.builtIn == "status" }
        if (statusIdx < 0) return config
        val status = config.modules[statusIdx]
        val dashIdx = config.modules.indexOfFirst { it.builtIn == LayoutDefaults.DASHBOARD }
        val result = config.modules.toMutableList()
        if (dashIdx >= 0) {
            val dash = result[dashIdx]
            result[dashIdx] = dash.copy(
                groups = dash.groups + status.groups,
                visible = dash.visible || status.visible
            )
            result.removeAt(statusIdx)
        } else {
            result[statusIdx] = status.copy(
                id = LayoutDefaults.DASHBOARD,
                title = LayoutDefaults.titleOf(LayoutDefaults.DASHBOARD),
                builtIn = LayoutDefaults.DASHBOARD,
                icon = LayoutDefaults.iconOf(LayoutDefaults.DASHBOARD)
            )
        }
        return config.copy(modules = result)
    }

    /** 旧版本迁移：总览补充「近30天能耗」整行卡片（已存在任意卡片组时跳过），紧跟「驾驶方式」之后 */
    private fun migrateAddEnergyCard(config: LayoutConfig): LayoutConfig {
        if (config.modules.any { m -> m.groups.any { g -> g.cards.any { it.key == "dash.energy30" } } }) {
            return config
        }
        val dashIdx = config.modules.indexOfFirst { it.builtIn == LayoutDefaults.DASHBOARD }
        if (dashIdx < 0) return config
        val dash = config.modules[dashIdx]
        val usedGroupIds = dash.groups.map { it.id }.toSet()
        var gid = "dash_energy"
        var gi = 1
        while (gid in usedGroupIds) {
            gid = "dash_energy_$gi"
            gi += 1
        }
        val usedCardIds = config.modules.flatMap { it.groups }.flatMap { it.cards }.map { it.id }.toSet()
        var cid = "def_dash.energy30"
        var ci = 1
        while (cid in usedCardIds) {
            cid = "def_dash.energy30_$ci"
            ci += 1
        }
        val group = LayoutGroup(
            id = gid,
            title = "近30天能耗",
            cards = listOf(LayoutCard(id = cid, key = "dash.energy30"))
        )
        val groups = dash.groups.toMutableList()
        val driveIdx = groups.indexOfFirst { g -> g.cards.any { it.key == "dash.drive_mode" } }
        if (driveIdx >= 0) groups.add(driveIdx + 1, group) else groups.add(group)
        val modules = config.modules.toMutableList()
        modules[dashIdx] = dash.copy(groups = groups)
        return config.copy(modules = modules)
    }

    /** 旧版内置模块顺序统一为：总览、行程、统计、充电；自定义模块保持原位置 */
    private fun orderLegacyBuiltIns(config: LayoutConfig): LayoutConfig {
        val target = LayoutDefaults.BUILT_IN_KEYS
        val builtIns = config.modules.filter { it.builtIn.isNotBlank() }
        if (builtIns.isEmpty()) return config
        val queue = ArrayDeque(builtIns.sortedBy { m ->
            target.indexOf(m.builtIn).let { idx -> if (idx < 0) Int.MAX_VALUE else idx }
        })
        return config.copy(modules = config.modules.map { m ->
            if (m.builtIn.isNotBlank()) queue.removeFirst() else m
        })
    }

    /** 旧版本迁移：把「车型与车牌」卡片原位拆分为「车型」+「车牌」两张卡片，卡片实例与自定义名称保留在车牌卡片上 */
    private fun migrateVehicleSplit(config: LayoutConfig): LayoutConfig {
        val modules = config.modules.map { m ->
            if (m.isFixedContent) m else m.copy(groups = m.groups.map { g ->
                if (g.cards.any { it.key == "dash.vehicle_plate" } && g.cards.none { it.key == "dash.vehicle_model" }) {
                    val cards = mutableListOf<LayoutCard>()
                    g.cards.forEach { c ->
                        if (c.key == "dash.vehicle_plate") {
                            cards += LayoutCard(id = "${c.id}_model", key = "dash.vehicle_model")
                        }
                        cards += c
                    }
                    g.copy(cards = cards)
                } else g
            })
        }
        return config.copy(modules = modules)
    }

    /** 旧版本迁移：移除信息更少的重复卡片，同一卡片组内已有信息更丰富版本时直接丢弃旧卡 */
    private fun migrateLegacyCards(config: LayoutConfig): LayoutConfig {
        val modules = config.modules.map { m ->
            if (m.isFixedContent) m else m.copy(groups = m.groups.map { g ->
                val canonicalKeys = g.cards.map { it.key }.filter { it !in legacyCardKeys }.toSet()
                val seen = mutableSetOf<String>()
                val cards = g.cards.mapNotNull { c ->
                    val mapped = legacyCardKeys[c.key] ?: c.key
                    if (c.key in legacyCardKeys && mapped in canonicalKeys) return@mapNotNull null
                    if (!seen.add(mapped)) return@mapNotNull null
                    if (mapped == c.key) c else c.copy(key = mapped)
                }
                g.copy(cards = cards)
            })
        }
        return config.copy(modules = modules)
    }

    private fun normalizeGroups(rawGroups: List<LayoutGroup>, usedCardIds: MutableSet<String>): List<LayoutGroup> {
        val out = mutableListOf<LayoutGroup>()
        val seenGroupIds = mutableSetOf<String>()
        var groupCounter = 0
        rawGroups.forEachIndexed { gi, g ->
            var gid = g.id.trim()
            if (gid.isBlank() || gid in seenGroupIds) {
                do {
                    groupCounter += 1
                    gid = "group_${gi}_$groupCounter"
                } while (gid in seenGroupIds)
            }
            seenGroupIds += gid
            val seenKeys = mutableSetOf<String>()
            val cards = mutableListOf<LayoutCard>()
            g.cards.forEachIndexed { ci, c ->
                val def = CardCatalog.find(c.key) ?: return@forEachIndexed
                if (!seenKeys.add(c.key)) return@forEachIndexed
                var cid = c.id.trim()
                if (cid.isBlank() || !usedCardIds.add(cid)) {
                    var n = ci
                    do {
                        n += 1
                        cid = "${gid}_card_$n"
                    } while (!usedCardIds.add(cid))
                }
                // 整行图表卡片忽略尺寸覆盖；非法档位回退自适应
                val width = if (def.size == CardSize.Wide) CardWidth.Auto else c.width
                val height = when {
                    def.size == CardSize.Wide -> CardHeight.Auto
                    c.height in CardCatalog.heightOptions(def) -> c.height
                    else -> CardHeight.Auto
                }
                cards += LayoutCard(cid, c.key, c.title.trim(), width, height)
            }
            out += LayoutGroup(gid, g.title.trim().ifBlank { "未命名卡片组" }, cards)
        }
        return out
    }

    fun newCustomModuleId(config: LayoutConfig): String {
        val ids = config.modules.map { it.id }.toSet()
        var id: String
        do {
            id = "custom_" + UUID.randomUUID().toString().replace("-", "").take(8)
        } while (id in ids || id in builtInSet)
        return id
    }

    private fun newGroupId(module: LayoutModule): String {
        val ids = module.groups.map { it.id }.toSet()
        var id: String
        do {
            id = "group_" + UUID.randomUUID().toString().replace("-", "").take(8)
        } while (id in ids)
        return id
    }

    private fun newCardId(): String = "card_" + UUID.randomUUID().toString().replace("-", "").take(8)

    fun replaceModule(config: LayoutConfig, moduleId: String, transform: (LayoutModule) -> LayoutModule): LayoutConfig =
        config.copy(modules = config.modules.map { if (it.id == moduleId) transform(it) else it })

    fun findModuleByRoute(config: LayoutConfig, route: String): LayoutModule? =
        config.modules.firstOrNull { it.route == route }

    fun moveModule(config: LayoutConfig, moduleId: String, delta: Int): LayoutConfig {
        val list = config.modules.toMutableList()
        val i = list.indexOfFirst { it.id == moduleId }
        val j = i + delta
        if (i < 0 || j !in list.indices) return config
        val tmp = list[i]
        list[i] = list[j]
        list[j] = tmp
        return config.copy(modules = list)
    }

    /** 将模块拖拽移动到目标位置（越界自动夹取） */
    fun reorderModule(config: LayoutConfig, moduleId: String, toIndex: Int): LayoutConfig {
        val list = config.modules.toMutableList()
        val from = list.indexOfFirst { it.id == moduleId }
        if (from < 0) return config
        val target = toIndex.coerceIn(0, list.lastIndex)
        if (target == from) return config
        val item = list.removeAt(from)
        list.add(target, item)
        return config.copy(modules = list)
    }

    /** 将卡片组拖拽移动到模块内目标位置 */
    fun reorderGroup(config: LayoutConfig, moduleId: String, groupId: String, toIndex: Int): LayoutConfig {
        val module = config.modules.firstOrNull { it.id == moduleId } ?: return config
        if (module.isFixedContent) return config
        val list = module.groups.toMutableList()
        val from = list.indexOfFirst { it.id == groupId }
        if (from < 0) return config
        val target = toIndex.coerceIn(0, list.lastIndex)
        if (target == from) return config
        val item = list.removeAt(from)
        list.add(target, item)
        return replaceModule(config, moduleId) { it.copy(groups = list) }
    }

    /**
     * 将卡片移动到目标卡片组：支持跨卡片组、跨模块移动；同组即按索引重排。
     * 目标组已有同 key 卡片、或源/目标模块为固定内容模块时保持原配置。
     */
    fun moveCardToGroup(
        config: LayoutConfig,
        fromModuleId: String,
        fromGroupId: String,
        cardId: String,
        toModuleId: String,
        toGroupId: String,
        toIndex: Int = Int.MAX_VALUE
    ): LayoutConfig {
        val fromModule = config.modules.firstOrNull { it.id == fromModuleId } ?: return config
        val toModule = config.modules.firstOrNull { it.id == toModuleId } ?: return config
        if (fromModule.isFixedContent || toModule.isFixedContent) return config
        val fromGroup = fromModule.groups.firstOrNull { it.id == fromGroupId } ?: return config
        val toGroup = toModule.groups.firstOrNull { it.id == toGroupId } ?: return config
        val card = fromGroup.cards.firstOrNull { it.id == cardId } ?: return config
        if (fromModuleId == toModuleId && fromGroupId == toGroupId) {
            val fromIdx = fromGroup.cards.indexOfFirst { it.id == cardId }
            val target = toIndex.coerceIn(0, fromGroup.cards.lastIndex)
            return if (fromIdx == target) config else reorderCard(config, fromModuleId, fromGroupId, cardId, target)
        }
        if (toGroup.cards.any { it.key == card.key }) return config
        val target = toIndex.coerceIn(0, toGroup.cards.size)
        if (fromModuleId == toModuleId) {
            return replaceModule(config, fromModuleId) { m ->
                m.copy(groups = m.groups.map { g ->
                    when (g.id) {
                        fromGroupId -> g.copy(cards = g.cards.filterNot { it.id == cardId })
                        toGroupId -> {
                            val list = g.cards.toMutableList()
                            list.add(target.coerceIn(0, list.size), card)
                            g.copy(cards = list)
                        }
                        else -> g
                    }
                })
            }
        }
        val updatedFrom = fromModule.copy(groups = fromModule.groups.map { g ->
            if (g.id == fromGroupId) g.copy(cards = g.cards.filterNot { it.id == cardId }) else g
        })
        val updatedTo = toModule.copy(groups = toModule.groups.map { g ->
            if (g.id == toGroupId) {
                val list = g.cards.toMutableList()
                list.add(target.coerceIn(0, list.size), card)
                g.copy(cards = list)
            } else g
        })
        return config.copy(modules = config.modules.map { m ->
            when (m.id) {
                fromModuleId -> updatedFrom
                toModuleId -> updatedTo
                else -> m
            }
        })
    }

    /**
     * 将卡片组移动到目标模块（默认追加到末尾，可指定插入位置）。
     * 同模块移动、固定内容模块（行程/充电）与不存在的目标保持原配置；目标模块已有同 id 组时自动改用新 id。
     */
    fun moveGroupToModule(
        config: LayoutConfig,
        fromModuleId: String,
        groupId: String,
        toModuleId: String,
        toIndex: Int = Int.MAX_VALUE
    ): LayoutConfig {
        if (fromModuleId == toModuleId) return config
        val fromModule = config.modules.firstOrNull { it.id == fromModuleId } ?: return config
        val toModule = config.modules.firstOrNull { it.id == toModuleId } ?: return config
        if (fromModule.isFixedContent || toModule.isFixedContent) return config
        val group = fromModule.groups.firstOrNull { it.id == groupId } ?: return config
        val moved = if (toModule.groups.any { it.id == group.id }) {
            var n = 1
            var gid: String
            do {
                gid = "${group.id}_$n"
                n++
            } while (toModule.groups.any { it.id == gid })
            group.copy(id = gid)
        } else group
        val updatedFrom = fromModule.copy(groups = fromModule.groups.filterNot { it.id == groupId })
        val targetGroups = toModule.groups.toMutableList()
        targetGroups.add(toIndex.coerceIn(0, targetGroups.size), moved)
        val updatedTo = toModule.copy(groups = targetGroups)
        return config.copy(modules = config.modules.map { m ->
            when (m.id) {
                fromModuleId -> updatedFrom
                toModuleId -> updatedTo
                else -> m
            }
        })
    }

    fun setModuleVisible(config: LayoutConfig, moduleId: String, visible: Boolean): LayoutConfig {
        val target = config.modules.firstOrNull { it.id == moduleId } ?: return config
        if (target.visible == visible) return config
        if (!visible && config.modules.count { it.visible } <= 1) return config
        return replaceModule(config, moduleId) { it.copy(visible = visible) }
    }

    fun addCustomModule(config: LayoutConfig, title: String, icon: String, id: String = ""): LayoutConfig {
        val existingIds = config.modules.map { it.id }.toSet()
        var mid = id.trim()
        if (mid.isBlank() || mid in existingIds || mid in builtInSet) mid = newCustomModuleId(config)
        val module = LayoutModule(
            id = mid,
            title = title.trim().ifBlank { "自定义模块" },
            builtIn = "",
            icon = ModuleIcons.normalize(icon),
            visible = true,
            groups = listOf(LayoutGroup(id = "${mid}_g1", title = "卡片组 1", cards = emptyList()))
        )
        return config.copy(modules = config.modules + module)
    }

    fun renameModule(config: LayoutConfig, moduleId: String, title: String): LayoutConfig {
        val t = title.trim().ifBlank { return config }
        return replaceModule(config, moduleId) { m -> if (m.isCustom) m.copy(title = t) else m }
    }

    /** 删除自定义模块；内置模块不可删除。若删除后无可见模块，自动显示第一个剩余模块 */
    fun removeModule(config: LayoutConfig, moduleId: String): LayoutConfig {
        val target = config.modules.firstOrNull { it.id == moduleId } ?: return config
        if (!target.isCustom) return config
        val remaining = config.modules.filterNot { it.id == moduleId }
        if (remaining.isEmpty()) return LayoutConfig.default()
        val fixed = if (remaining.none { it.visible }) {
            remaining.mapIndexed { i, m -> if (i == 0) m.copy(visible = true) else m }
        } else remaining
        return config.copy(modules = fixed)
    }

    fun addGroup(config: LayoutConfig, moduleId: String, title: String, groupId: String = ""): LayoutConfig {
        val module = config.modules.firstOrNull { it.id == moduleId } ?: return config
        if (module.isFixedContent) return config
        var gid = groupId.trim()
        if (gid.isBlank() || module.groups.any { it.id == gid }) gid = newGroupId(module)
        val group = LayoutGroup(gid, title.trim().ifBlank { "未命名卡片组" }, emptyList())
        return replaceModule(config, moduleId) { it.copy(groups = it.groups + group) }
    }

    fun renameGroup(config: LayoutConfig, moduleId: String, groupId: String, title: String): LayoutConfig {
        val module = config.modules.firstOrNull { it.id == moduleId } ?: return config
        if (module.isFixedContent) return config
        val t = title.trim().ifBlank { return config }
        return replaceModule(config, moduleId) { m ->
            m.copy(groups = m.groups.map { if (it.id == groupId) it.copy(title = t) else it })
        }
    }

    fun removeGroup(config: LayoutConfig, moduleId: String, groupId: String): LayoutConfig {
        val module = config.modules.firstOrNull { it.id == moduleId } ?: return config
        if (module.isFixedContent) return config
        return replaceModule(config, moduleId) { m -> m.copy(groups = m.groups.filterNot { it.id == groupId }) }
    }

    fun moveGroup(config: LayoutConfig, moduleId: String, groupId: String, delta: Int): LayoutConfig {
        val module = config.modules.firstOrNull { it.id == moduleId } ?: return config
        if (module.isFixedContent) return config
        val list = module.groups.toMutableList()
        val i = list.indexOfFirst { it.id == groupId }
        val j = i + delta
        if (i < 0 || j !in list.indices) return config
        val tmp = list[i]
        list[i] = list[j]
        list[j] = tmp
        return replaceModule(config, moduleId) { it.copy(groups = list) }
    }

    /** 向卡片组添加卡片：同一卡片可加入不同卡片组，但同一卡片组内不重复 */
    fun addCard(
        config: LayoutConfig,
        moduleId: String,
        groupId: String,
        cardKey: String,
        cardId: String = ""
    ): LayoutConfig {
        val module = config.modules.firstOrNull { it.id == moduleId } ?: return config
        if (module.isFixedContent) return config
        if (CardCatalog.find(cardKey) == null) return config
        val group = module.groups.firstOrNull { it.id == groupId } ?: return config
        if (group.cards.any { it.key == cardKey }) return config
        val existingIds = config.modules.flatMap { it.groups }.flatMap { it.cards }.map { it.id }.toSet()
        var cid = cardId.trim()
        if (cid.isBlank() || cid in existingIds) cid = newCardId()
        val card = LayoutCard(cid, cardKey)
        return replaceModule(config, moduleId) { m ->
            m.copy(groups = m.groups.map { if (it.id == groupId) it.copy(cards = it.cards + card) else it })
        }
    }

    fun removeCard(config: LayoutConfig, moduleId: String, groupId: String, cardId: String): LayoutConfig {
        val module = config.modules.firstOrNull { it.id == moduleId } ?: return config
        if (module.isFixedContent) return config
        return replaceModule(config, moduleId) { m ->
            m.copy(groups = m.groups.map { g ->
                if (g.id == groupId) g.copy(cards = g.cards.filterNot { it.id == cardId }) else g
            })
        }
    }

    /** 调整卡片实例的宽高档位：整行卡片、越界档位或未变化时返回原配置 */
    fun setCardSize(
        config: LayoutConfig,
        moduleId: String,
        groupId: String,
        cardId: String,
        width: CardWidth,
        height: CardHeight
    ): LayoutConfig {
        val module = config.modules.firstOrNull { it.id == moduleId } ?: return config
        if (module.isFixedContent) return config
        val group = module.groups.firstOrNull { it.id == groupId } ?: return config
        val card = group.cards.firstOrNull { it.id == cardId } ?: return config
        val def = CardCatalog.find(card.key) ?: return config
        if (!CardCatalog.supportsResize(def)) return config
        if (width !in CardCatalog.widthOptions()) return config
        if (height !in CardCatalog.heightOptions(def)) return config
        val w = width
        val h = height
        if (w == card.width && h == card.height) return config
        return replaceModule(config, moduleId) { m ->
            m.copy(groups = m.groups.map { g ->
                if (g.id == groupId) {
                    g.copy(cards = g.cards.map { if (it.id == cardId) it.copy(width = w, height = h) else it })
                } else g
            })
        }
    }

    /**
     * 卡片选择器的批量应用：selectedKeys 为完成后该卡片组应包含的卡片 key 集合。
     * 未选中的已有卡片移除，新选中的卡片按目录顺序追加到组末尾。
     */
    fun applyCardSelection(
        config: LayoutConfig,
        moduleId: String,
        groupId: String,
        selectedKeys: Set<String>
    ): LayoutConfig {
        val module = config.modules.firstOrNull { it.id == moduleId } ?: return config
        if (module.isFixedContent) return config
        val group = module.groups.firstOrNull { it.id == groupId } ?: return config
        var next = config
        group.cards.filter { it.key !in selectedKeys }.forEach { card ->
            next = removeCard(next, moduleId, groupId, card.id)
        }
        CardCatalog.all.forEach { def ->
            if (def.key in selectedKeys && group.cards.none { it.key == def.key }) {
                next = addCard(next, moduleId, groupId, def.key)
            }
        }
        return next
    }

    /** 重命名某张卡片实例（仅影响当前实例）；空白名称忽略，未改名返回原配置 */
    fun renameCard(
        config: LayoutConfig,
        moduleId: String,
        groupId: String,
        cardId: String,
        title: String
    ): LayoutConfig {
        val module = config.modules.firstOrNull { it.id == moduleId } ?: return config
        if (module.isFixedContent) return config
        val group = module.groups.firstOrNull { it.id == groupId } ?: return config
        val card = group.cards.firstOrNull { it.id == cardId } ?: return config
        val t = title.trim()
        if (t.isBlank() || t == card.title) return config
        return replaceModule(config, moduleId) { m ->
            m.copy(groups = m.groups.map { g ->
                if (g.id == groupId) {
                    g.copy(cards = g.cards.map { if (it.id == cardId) it.copy(title = t) else it })
                } else g
            })
        }
    }

    /** 将卡片拖拽移动到分组内的目标位置（越界自动夹取） */
    fun reorderCard(
        config: LayoutConfig,
        moduleId: String,
        groupId: String,
        cardId: String,
        toIndex: Int
    ): LayoutConfig {
        val module = config.modules.firstOrNull { it.id == moduleId } ?: return config
        if (module.isFixedContent) return config
        val group = module.groups.firstOrNull { it.id == groupId } ?: return config
        val list = group.cards.toMutableList()
        val from = list.indexOfFirst { it.id == cardId }
        if (from < 0) return config
        val target = toIndex.coerceIn(0, list.lastIndex)
        if (target == from) return config
        val item = list.removeAt(from)
        list.add(target, item)
        return replaceModule(config, moduleId) { m ->
            m.copy(groups = m.groups.map { if (it.id == groupId) it.copy(cards = list) else it })
        }
    }

    fun moveCard(config: LayoutConfig, moduleId: String, groupId: String, cardId: String, delta: Int): LayoutConfig {
        val module = config.modules.firstOrNull { it.id == moduleId } ?: return config
        if (module.isFixedContent) return config
        val group = module.groups.firstOrNull { it.id == groupId } ?: return config
        val list = group.cards.toMutableList()
        val i = list.indexOfFirst { it.id == cardId }
        val j = i + delta
        if (i < 0 || j !in list.indices) return config
        val tmp = list[i]
        list[i] = list[j]
        list[j] = tmp
        return replaceModule(config, moduleId) { m ->
            m.copy(groups = m.groups.map { if (it.id == groupId) it.copy(cards = list) else it })
        }
    }
}

object LayoutCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    fun encode(config: LayoutConfig): String = json.encodeToString(LayoutOps.normalize(config))

    fun decodeOrNull(raw: String?): LayoutConfig? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<LayoutConfig>(raw) }
            .getOrNull()
            ?.let { LayoutOps.normalize(it) }
    }

    fun decode(raw: String?): LayoutConfig = decodeOrNull(raw) ?: LayoutConfig.default()
}
