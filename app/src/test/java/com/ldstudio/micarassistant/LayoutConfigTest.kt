package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.domain.CardCatalog
import com.ldstudio.micarassistant.domain.CardCategories
import com.ldstudio.micarassistant.domain.CardGridPlanner
import com.ldstudio.micarassistant.domain.CardSize
import com.ldstudio.micarassistant.domain.CardHeight
import com.ldstudio.micarassistant.domain.CardWidth
import com.ldstudio.micarassistant.domain.LayoutCodec
import com.ldstudio.micarassistant.domain.LayoutCard
import com.ldstudio.micarassistant.domain.LayoutConfig
import com.ldstudio.micarassistant.domain.LayoutDefaults
import com.ldstudio.micarassistant.domain.LayoutOps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutConfigTest {
    @Test
    fun defaultLayoutMatchesBuiltInTabs() {
        val cfg = LayoutConfig.default()
        assertEquals(listOf("dashboard", "trips", "efficiency", "charging"), cfg.modules.map { it.id })
        assertEquals(listOf("总览", "行程", "统计", "充电"), cfg.modules.map { it.title })
        assertTrue(cfg.modules.all { it.visible })
        assertTrue(cfg.modules.first { it.id == "trips" }.groups.isEmpty())
        assertTrue(cfg.modules.first { it.id == "charging" }.groups.isEmpty())

        val dash = cfg.modules.first { it.id == "dashboard" }
        // 原「车况」模块的 4 个卡片组已并入总览，并新增「近30天能耗」卡片组
        assertEquals(10, dash.groups.size)
        assertTrue(dash.groups.map { it.id }.containsAll(listOf("dash_energy", "status_doors", "status_cabin", "status_tire", "status_remote")))
        assertEquals(11, dash.groups.first().cards.size)
        cfg.modules.flatMap { it.groups }.forEach { g ->
            assertEquals(g.cards.size, g.cards.map { it.key }.toSet().size)
            g.cards.forEach { assertNotNull(CardCatalog.find(it.key)) }
        }
        assertEquals(cfg, LayoutOps.normalize(cfg))
    }

    @Test
    fun customModuleAddRenameAndDelete() {
        val base = LayoutConfig.default()
        val added = LayoutOps.addCustomModule(base, "我的面板", "star", "custom_test")
        assertEquals(5, added.modules.size)
        val m = added.modules.last()
        assertEquals("custom_test", m.id)
        assertEquals("我的面板", m.title)
        assertTrue(m.isCustom)
        assertTrue(m.visible)
        assertEquals("star", m.icon)
        assertEquals(1, m.groups.size)

        val renamed = LayoutOps.renameModule(added, "custom_test", "出行")
        assertEquals("出行", renamed.modules.last().title)
        // 内置模块不可重命名/删除
        assertEquals(added, LayoutOps.renameModule(added, "dashboard", "首页"))
        assertEquals(added, LayoutOps.removeModule(added, "dashboard"))

        val deleted = LayoutOps.removeModule(renamed, "custom_test")
        assertEquals(4, deleted.modules.size)
    }

    @Test
    fun hideModuleKeepsAtLeastOneVisibleAndDeleteRestoresVisible() {
        var cfg = LayoutConfig.default()
        listOf("trips", "efficiency", "charging").forEach {
            cfg = LayoutOps.setModuleVisible(cfg, it, false)
        }
        assertEquals(1, cfg.modules.count { it.visible })
        // 最后一个可见模块不能被隐藏
        assertEquals(cfg, LayoutOps.setModuleVisible(cfg, "dashboard", false))

        var c2 = LayoutOps.addCustomModule(cfg, "自定义", "home", "custom_x")
        c2 = LayoutOps.setModuleVisible(c2, "dashboard", false)
        assertEquals("custom_x", c2.modules.single { it.visible }.id)
        val afterDelete = LayoutOps.removeModule(c2, "custom_x")
        assertTrue(afterDelete.modules.any { it.visible })
        assertTrue(afterDelete.modules.none { it.id == "custom_x" })
    }

    @Test
    fun modulesGroupsAndCardsCanReorder() {
        val cfg = LayoutConfig.default()
        val moved = LayoutOps.moveModule(cfg, "charging", -1)
        assertEquals(
            listOf("dashboard", "trips", "charging", "efficiency"),
            moved.modules.map { it.id }
        )
        assertEquals(moved, LayoutOps.moveModule(moved, "dashboard", -1))

        val gMoved = LayoutOps.moveGroup(cfg, "dashboard", "dash_curve", -1)
        assertEquals("dash_curve", gMoved.modules.first().groups[4].id)

        val cMoved = LayoutOps.moveCard(cfg, "dashboard", "dash_core", "def_dash.charge_count", -1)
        val keys = cMoved.modules.first().groups[1].cards.map { it.key }
        assertEquals("dash.charge_count", keys[4])
        assertEquals("dash.avg_energy", keys[5])
    }


    @Test
    fun cardTitleCanBeRenamedPerInstanceAndSurvivesCodec() {
        var cfg = LayoutConfig.default()
        cfg = LayoutOps.addGroup(cfg, "dashboard", "常用", "g_fav")
        cfg = LayoutOps.addCard(cfg, "dashboard", "g_fav", "dash.total_mileage", "c_fav_mileage")
        // 修改核心指标中的累计里程为「总里程」
        cfg = LayoutOps.renameCard(cfg, "dashboard", "dash_core", "def_dash.total_mileage", "总里程")
        val dash = cfg.modules.first { it.id == "dashboard" }
        val coreMileage = dash.groups.first { it.id == "dash_core" }.cards.first { it.id == "def_dash.total_mileage" }
        assertEquals("总里程", coreMileage.title)
        assertEquals("总里程", coreMileage.displayTitle)
        // 另一卡片组中的同一卡片保持默认名称
        val favMileage = dash.groups.first { it.id == "g_fav" }.cards.first { it.id == "c_fav_mileage" }
        assertEquals("", favMileage.title)
        assertEquals("累计里程", favMileage.displayTitle)
        // 空白名称与未改名不产生变化
        assertEquals(cfg, LayoutOps.renameCard(cfg, "dashboard", "dash_core", "def_dash.total_mileage", "  "))
        assertEquals(cfg, LayoutOps.renameCard(cfg, "trips", "x", "y", "新名"))

        val encoded = LayoutCodec.encode(cfg)
        val decoded = LayoutCodec.decode(encoded)
        assertEquals("总里程", decoded.modules.first().groups.first { it.id == "dash_core" }.cards.first { it.id == "def_dash.total_mileage" }.title)
        assertTrue(encoded.contains("总里程"))
    }

    @Test
    fun reorderMovesModuleAndCardToExactPosition() {
        val base = LayoutConfig.default()
        val movedModule = LayoutOps.reorderModule(base, "charging", 0)
        assertEquals(
            listOf("charging", "dashboard", "trips", "efficiency"),
            movedModule.modules.map { it.id }
        )
        assertEquals(movedModule, LayoutOps.reorderModule(movedModule, "charging", 0))
        assertEquals(
            listOf("dashboard", "trips", "efficiency", "charging"),
            LayoutOps.reorderModule(movedModule, "charging", 99).modules.map { it.id }
        )

        val movedCard = LayoutOps.reorderCard(base, "dashboard", "dash_core", "def_dash.battery", 3)
        val keys = movedCard.modules.first().groups[1].cards.map { it.key }
        assertEquals(
            listOf("status.wltc_range", "status.cltc_range", "dash.total_mileage", "dash.battery", "dash.avg_energy", "dash.charge_count"),
            keys
        )
        assertEquals(movedCard, LayoutOps.reorderCard(movedCard, "dashboard", "dash_core", "def_dash.battery", 3))
    }

    @Test
    fun sameCardCanBeAddedToDifferentGroupsButNotDuplicatedInOne() {
        var cfg = LayoutConfig.default()
        cfg = LayoutOps.addGroup(cfg, "dashboard", "常用", "g_fav")
        cfg = LayoutOps.addCard(cfg, "dashboard", "g_fav", "dash.today_duration", "c1")
        cfg = LayoutOps.addCard(cfg, "dashboard", "g_fav", "dash.today_duration", "c2")
        assertEquals(listOf("dash.today_duration"), cfg.modules.first().groups.last().cards.map { it.key })

        cfg = LayoutOps.addCard(cfg, "dashboard", "dash_core", "dash.today_duration", "c3")
        val core = cfg.modules.first().groups.first { it.id == "dash_core" }
        assertEquals(7, core.cards.size)
        assertEquals("dash.today_duration", core.cards.last().key)

        cfg = LayoutOps.removeCard(cfg, "dashboard", "dash_core", "c3")
        assertEquals(6, cfg.modules.first().groups.first { it.id == "dash_core" }.cards.size)
        assertEquals(1, cfg.modules.first().groups.last().cards.size)
    }

    @Test
    fun fixedModulesRejectEditsAndUnknownCardsAreIgnored() {
        val base = LayoutConfig.default()
        assertEquals(base, LayoutOps.addGroup(base, "trips", "x"))
        assertEquals(base, LayoutOps.addCard(base, "charging", "x", "dash.battery"))
        assertEquals(base, LayoutOps.addCard(base, "dashboard", "dash_core", "unknown.key"))
        assertEquals(base, LayoutOps.renameGroup(base, "charging", "x", "y"))
    }

    @Test
    fun derivedInsightCardsExistInCatalogAndDefaultBriefIncludesTodayKm() {
        val categories = CardCatalog.grouped().map { it.first }
        assertEquals(
            listOf("实时状态", "行车", "充电", "月度", "车辆与停车", "图表与统计"),
            categories
        )
        listOf(
            "dash.today_km", "dash.today_duration", "dash.yesterday_km",
            "dash.week_km", "dash.km7", "dash.month_km", "dash.avg_trip_km",
            "dash.longest_trip", "dash.max_speed", "dash.ad_km", "dash.ad_percent",
            "dash.today_charge_energy", "dash.month_charge_energy", "dash.avg_charge_energy",
            "dash.total_charge_energy", "dash.dc_charge_count", "dash.latest_charge_duration",
            "dash.month_avail_days", "dash.month_energy", "dash.month_avg_energy", "dash.month_max_trip"
        ).forEach { assertNotNull(CardCatalog.find(it)) }
        val brief = LayoutConfig.default().modules.first { it.id == "dashboard" }
            .groups.first { it.id == "dash_brief" }
        assertEquals(
            listOf(
                "dash.today_trips", "dash.today_km", "dash.week_trips", "dash.week_km",
                "dash.month_trips", "dash.month_km", "dash.trips30", "dash.km30",
                "dash.latest_trip", "dash.latest_charge"
            ),
            brief.cards.map { it.key }
        )
    }

    @Test
    fun cardCanMoveAcrossGroupsAndAcrossModules() {
        var cfg = LayoutConfig.default()
        // 同模块跨组：把「剩余电量」从核心指标移到行车速览，插入到今日行程之后（索引 2）
        cfg = LayoutOps.moveCardToGroup(
            cfg, "dashboard", "dash_core", "def_dash.battery",
            "dashboard", "dash_brief", 2
        )
        val dash = cfg.modules.first { it.id == "dashboard" }
        val core = dash.groups.first { it.id == "dash_core" }
        val brief = dash.groups.first { it.id == "dash_brief" }
        assertEquals(5, core.cards.size)
        assertEquals(listOf("dash.today_trips", "dash.today_km", "dash.battery", "dash.week_trips"),
            brief.cards.take(4).map { it.key })
        // 实例 id 保持不变
        assertEquals("def_dash.battery", brief.cards[2].id)
        // 同组内按索引重排
        cfg = LayoutOps.moveCardToGroup(cfg, "dashboard", "dash_brief", "def_dash.battery", "dashboard", "dash_brief", 0)
        assertEquals("dash.battery", cfg.modules.first { it.id == "dashboard" }.groups.first { it.id == "dash_brief" }.cards.first().key)

        // 跨模块：把「剩余电量」从 dashboard 移到统计的月度里程趋势组
        cfg = LayoutOps.moveCardToGroup(cfg, "dashboard", "dash_brief", "def_dash.battery", "efficiency", "eff_monthly", 0)
        assertEquals(0, cfg.modules.first { it.id == "dashboard" }.groups.first { it.id == "dash_brief" }.cards.count { it.key == "dash.battery" })
        val effMonthly = cfg.modules.first { it.id == "efficiency" }.groups.first { it.id == "eff_monthly" }
        assertEquals("def_dash.battery", effMonthly.cards.first().id)
        assertEquals("dash.battery", effMonthly.cards.first().key)

        // 目标组已有同 key 卡片时拒绝，配置不变
        val before = cfg
        val withDup = LayoutOps.addCard(before, "efficiency", "eff_extremes", "dash.battery", "c_dup")
        val rejected = LayoutOps.moveCardToGroup(withDup, "dashboard", "dash_brief", "def_dash.battery", "efficiency", "eff_monthly", 0)
        assertEquals(withDup, rejected)
        // 固定内容模块拒绝
        assertEquals(before, LayoutOps.moveCardToGroup(before, "efficiency", "eff_monthly", "def_dash.battery", "trips", "x", 0))
    }

    @Test
    fun cardWithCustomTitleKeepsTitleWhenMovedAcrossGroups() {
        var cfg = LayoutConfig.default()
        cfg = LayoutOps.renameCard(cfg, "dashboard", "dash_core", "def_dash.total_mileage", "总里程")
        cfg = LayoutOps.moveCardToGroup(cfg, "dashboard", "dash_core", "def_dash.total_mileage", "dashboard", "dash_brief", 0)
        val moved = cfg.modules.first { it.id == "dashboard" }.groups.first { it.id == "dash_brief" }.cards.first()
        assertEquals("总里程", moved.title)
        assertEquals("总里程", moved.displayTitle)
    }

    @Test
    fun groupCanMoveAcrossModulesAndReorderWithinModule() {
        var cfg = LayoutConfig.default()
        // 模块内拖动排序：把行车速览移到核心指标之前
        val briefIndex = cfg.modules.first { it.id == "dashboard" }.groups.indexOfFirst { it.id == "dash_brief" }
        assertEquals(4, briefIndex)
        cfg = LayoutOps.reorderGroup(cfg, "dashboard", "dash_brief", 0)
        assertEquals("dash_brief", cfg.modules.first { it.id == "dashboard" }.groups.first().id)
        assertEquals(2, cfg.modules.first { it.id == "dashboard" }.groups.indexOfFirst { it.id == "dash_core" })
        // 跨模块：把行车速览从总览移到统计，追加到末尾
        val movedGroup = cfg.modules.first { it.id == "dashboard" }.groups.first { it.id == "dash_brief" }
        cfg = LayoutOps.moveGroupToModule(cfg, "dashboard", "dash_brief", "efficiency")
        assertTrue(cfg.modules.first { it.id == "dashboard" }.groups.none { it.id == "dash_brief" })
        val eff = cfg.modules.first { it.id == "efficiency" }
        assertEquals("dash_brief", eff.groups.last().id)
        assertEquals(movedGroup.cards.map { it.id }, eff.groups.last().cards.map { it.id })
        // 同模块移动、固定内容模块均为无操作
        val before = cfg
        assertEquals(before, LayoutOps.moveGroupToModule(before, "efficiency", "dash_brief", "efficiency"))
        assertEquals(before, LayoutOps.moveGroupToModule(before, "efficiency", "dash_brief", "trips"))
        assertEquals(before, LayoutOps.moveGroupToModule(before, "efficiency", "dash_brief", "charging"))
    }

    @Test
    fun groupIdConflictIsResolvedWhenMovingAcrossModules() {
        var cfg = LayoutConfig.default()
        cfg = LayoutOps.addGroup(cfg, "efficiency", "同名组", "g_shared")
        cfg = LayoutOps.addGroup(cfg, "dashboard", "同名组", "g_shared")
        cfg = LayoutOps.addCard(cfg, "dashboard", "g_shared", "dash.battery", "c_shared")
        cfg = LayoutOps.moveGroupToModule(cfg, "dashboard", "g_shared", "efficiency")
        val moved = cfg.modules.first { it.id == "efficiency" }.groups.last()
        assertEquals("g_shared_1", moved.id)
        assertEquals("c_shared", moved.cards.single().id)
        // 源模块中重复 id 清除后其余组保留
        assertTrue(cfg.modules.first { it.id == "dashboard" }.groups.none { it.id == "g_shared" })
    }

    @Test
    fun codecRoundTripAndNormalizeHandlesInvalidData() {
        var cfg = LayoutOps.addCustomModule(LayoutConfig.default(), "我的", "star", "custom_a")
        cfg = LayoutOps.addCard(cfg, "custom_a", "custom_a_g1", "dash.battery", "c1")
        val encoded = LayoutCodec.encode(cfg)
        assertEquals(cfg, LayoutCodec.decode(encoded))

        val raw = """{"modules":[
           {"id":"dashboard","title":"x","builtIn":"dashboard","visible":false,"groups":[
              {"id":"g1","title":"G","cards":[{"id":"a","key":"dash.battery"},{"id":"b","key":"dash.battery"},{"id":"c","key":"no.such"}]}
           ]}
        ]}"""
        val decoded = LayoutCodec.decode(raw)
        assertEquals(
            LayoutDefaults.BUILT_IN_KEYS,
            decoded.modules.map { it.builtIn }.filter { it.isNotBlank() }
        )
        assertTrue(decoded.modules.any { it.visible })
        val dash = decoded.modules.first { it.builtIn == "dashboard" }
        // 旧布局归一化后保留原卡片组，并补充「近30天能耗」卡片组
        assertEquals(listOf("g1", "dash_energy"), dash.groups.map { it.id })
        assertEquals(listOf("dash.battery"), dash.groups.first().cards.map { it.key })

        assertEquals(LayoutConfig.default(), LayoutCodec.decode("{not-json"))
        assertEquals(LayoutConfig.default(), LayoutCodec.decode(""))
        assertNull(LayoutCodec.decodeOrNull("[]"))
    }

    @Test
    fun vehicleAndParkingCardsArePresentInDefault() {
        assertEquals("车型", CardCatalog.find("dash.vehicle_model")?.title)
        assertEquals("车牌", CardCatalog.find("dash.vehicle_plate")?.title)
        assertEquals("停车时间", CardCatalog.find("dash.parking_time")?.title)
        assertEquals("停车地图", CardCatalog.find("dash.parking_map")?.title)
        assertEquals(
            com.ldstudio.micarassistant.domain.CardSize.Info,
            CardCatalog.find("dash.parking_map")?.size
        )
        val vehicleGroup = LayoutConfig.default().modules.first { it.id == "dashboard" }
            .groups.first { it.id == "dash_vehicle" }
        assertEquals(
            listOf(
                "status.speed", "status.gear", "status.lock", "status.ac",
                "dash.vehicle_name", "dash.vehicle_model", "dash.vehicle_plate",
                "dash.latest_trip", "dash.parking_time", "dash.parking", "dash.parking_map"
            ),
            vehicleGroup.cards.map { it.key }
        )
    }

    @Test
    fun defaultLayoutMatchesCurrentLayoutBackup() {
        val cfg = LayoutConfig.default()
        val structure = cfg.modules.map { m ->
            m.id to m.groups.map { g -> g.id to g.cards.map { it.key } }
        }
        assertEquals(
            listOf(
                "dashboard" to listOf(
                    "dash_vehicle" to listOf(
                        "status.speed", "status.gear", "status.lock", "status.ac",
                        "dash.vehicle_name", "dash.vehicle_model", "dash.vehicle_plate",
                        "dash.latest_trip", "dash.parking_time", "dash.parking", "dash.parking_map"
                    ),
                    "dash_core" to listOf(
                        "status.wltc_range", "status.cltc_range", "dash.battery",
                        "dash.total_mileage", "dash.avg_energy", "dash.charge_count"
                    ),
                    "dash_drive" to listOf("dash.drive_mode"),
                    "dash_energy" to listOf("dash.energy30"),
                    "dash_brief" to listOf(
                        "dash.today_trips", "dash.today_km", "dash.week_trips", "dash.week_km",
                        "dash.month_trips", "dash.month_km", "dash.trips30", "dash.km30",
                        "dash.latest_trip", "dash.latest_charge"
                    ),
                    "dash_curve" to listOf("dash.mileage_curve"),
                    "status_doors" to listOf(
                        "status.lock", "status.charge_port", "status.frunk", "status.trunk",
                        "status.window_fl", "status.window_fr", "status.window_rl", "status.window_rr"
                    ),
                    "status_cabin" to listOf(
                        "status.target_temp", "status.in_temp", "status.ac", "status.charge_port",
                        "status.defrost", "status.rear_defrost", "status.max_cool", "status.max_heat"
                    ),
                    "status_tire" to listOf(
                        "status.tire_fl", "status.tire_fr", "status.tire_rl", "status.tire_rr"
                    ),
                    "status_remote" to listOf(
                        "status.sentry", "status.scheduled_charge", "status.scheduled_start",
                        "status.scheduled_end", "status.remote_start", "status.remote_start_time"
                    )
                ),
                "trips" to emptyList(),
                "efficiency" to listOf(
                    "eff_monthly" to listOf("dash.monthly_mileage"),
                    "eff_month_list" to listOf("eff.month_list"),
                    "eff_extremes" to listOf(
                        "eff.extreme_duration", "eff.extreme_time",
                        "eff.extreme_energy", "eff.extreme_score"
                    )
                ),
                "charging" to emptyList()
            ),
            structure
        )
        // 卡片自定义名称与实例 id 与备份保持一致
        val cards = cfg.modules.flatMap { it.groups }.flatMap { it.cards }
        assertEquals(62, cards.size)
        assertEquals(62, cards.map { it.id }.toSet().size)
        val parking = cards.first { it.key == "dash.parking" && it.title.isNotBlank() }
        assertEquals("车位号", parking.title)
        val remoteTime = cards.first { it.id == "def_status.remote_start_time" }
        assertEquals("上次远程启动时间", remoteTime.title)
        assertEquals("card_c34d9b67", cards.first { it.key == "status.speed" }.id)
        assertEquals("card_988baf0c", cards.first { it.key == "status.wltc_range" }.id)
        // 归一化与编解码后保持备份布局
        assertEquals(cfg, LayoutOps.normalize(cfg))
        assertEquals(cfg, LayoutCodec.decode(LayoutCodec.encode(cfg)))
    }

    @Test
    fun legacyStatusModuleIsMergedIntoDashboard() {
        val legacy = LayoutConfig(
            schema = 3,
            modules = listOf(
                com.ldstudio.micarassistant.domain.LayoutModule(
                    id = "dashboard", title = "总览", builtIn = "dashboard",
                    groups = listOf(
                        com.ldstudio.micarassistant.domain.LayoutGroup(
                            "dash_core", "核心指标", listOf(LayoutCard("a", "dash.battery"))
                        )
                    )
                ),
                com.ldstudio.micarassistant.domain.LayoutModule(
                    id = "status", title = "车况", builtIn = "status",
                    groups = listOf(
                        com.ldstudio.micarassistant.domain.LayoutGroup(
                            "status_doors", "门舱与锁闭", listOf(LayoutCard("b", "status.lock"))
                        )
                    )
                ),
                com.ldstudio.micarassistant.domain.LayoutModule(id = "trips", title = "行程", builtIn = "trips"),
                com.ldstudio.micarassistant.domain.LayoutModule(id = "charging", title = "充电", builtIn = "charging"),
                com.ldstudio.micarassistant.domain.LayoutModule(
                    id = "efficiency", title = "统计", builtIn = "efficiency",
                    groups = listOf(
                        com.ldstudio.micarassistant.domain.LayoutGroup(
                            "eff_monthly", "月度里程趋势", listOf(LayoutCard("c", "dash.monthly_mileage"))
                        )
                    )
                )
            )
        )
        val migrated = LayoutOps.normalize(legacy)
        assertEquals(LayoutConfig.SCHEMA_VERSION, migrated.schema)
        assertEquals(listOf("dashboard", "trips", "efficiency", "charging"), migrated.modules.map { it.id })
        assertTrue(migrated.modules.none { it.builtIn == "status" })
        val dash = migrated.modules.first { it.id == "dashboard" }
        // 旧布局没有驾驶方式分组时，「近30天能耗」追加到总览末尾
        assertEquals(listOf("dash_core", "status_doors", "dash_energy"), dash.groups.map { it.id })
        assertEquals("dash.battery", dash.groups[0].cards.single().key)
        assertEquals("status.lock", dash.groups[1].cards.single().key)
        assertEquals("dash.energy30", dash.groups[2].cards.single().key)
        // 再次归一化保持稳定
        assertEquals(migrated, LayoutOps.normalize(migrated))
    }

    @Test
    fun legacyLayoutInsertsEnergyCardAfterDriveModeOnce() {
        val legacy = LayoutConfig(
            schema = 4,
            modules = listOf(
                com.ldstudio.micarassistant.domain.LayoutModule(
                    id = "dashboard", title = "总览", builtIn = "dashboard",
                    groups = listOf(
                        com.ldstudio.micarassistant.domain.LayoutGroup(
                            "g_core", "核心指标", listOf(LayoutCard("a", "dash.battery"))
                        ),
                        com.ldstudio.micarassistant.domain.LayoutGroup(
                            "g_drive", "驾驶方式", listOf(LayoutCard("b", "dash.drive_mode"))
                        ),
                        com.ldstudio.micarassistant.domain.LayoutGroup(
                            "g_curve", "里程曲线", listOf(LayoutCard("c", "dash.mileage_curve"))
                        )
                    )
                )
            )
        )
        val migrated = LayoutOps.normalize(legacy)
        val dash = migrated.modules.first { it.id == "dashboard" }
        assertEquals(listOf("g_core", "g_drive", "dash_energy", "g_curve"), dash.groups.map { it.id })
        assertEquals("dash.energy30", dash.groups[2].cards.single().key)
        assertEquals("近30天能耗", dash.groups[2].title)
        // 旧布局缺少其他内置模块时按默认补齐，但不会重复插入能耗卡片
        assertTrue(migrated.modules.any { it.id == "trips" })
        assertEquals(1, migrated.modules.sumOf { m -> m.groups.sumOf { g -> g.cards.count { it.key == "dash.energy30" } } })
        assertEquals(migrated, LayoutOps.normalize(migrated))
    }

    @Test
    fun legacyVehiclePlateCardIsSplitOnceIntoModelAndPlate() {
        // 旧版本布局（schema=0）里的「车型与车牌」卡片
        val legacy = LayoutConfig(
            schema = 0,
            modules = listOf(
                com.ldstudio.micarassistant.domain.LayoutModule(
                    id = "dashboard",
                    title = "总览",
                    builtIn = "dashboard",
                    groups = listOf(
                        com.ldstudio.micarassistant.domain.LayoutGroup(
                            id = "dash_vehicle",
                            title = "车辆信息",
                            cards = listOf(
                                com.ldstudio.micarassistant.domain.LayoutCard(
                                    id = "def_dash.vehicle_plate", key = "dash.vehicle_plate", title = "爱车"
                                ),
                                com.ldstudio.micarassistant.domain.LayoutCard(id = "def_dash.parking", key = "dash.parking")
                            )
                        )
                    )
                )
            )
        )
        val migrated = LayoutOps.normalize(legacy)
        assertEquals(LayoutConfig.SCHEMA_VERSION, migrated.schema)
        val cards = migrated.modules.first { it.id == "dashboard" }.groups.first().cards
        assertEquals(listOf("dash.vehicle_model", "dash.vehicle_plate", "dash.parking"), cards.map { it.key })
        // 车牌卡片保留原实例 id 与自定义标题，新车型卡片排在前面
        assertEquals("def_dash.vehicle_plate", cards[1].id)
        assertEquals("爱车", cards[1].title)
        assertEquals("车型", cards[0].displayTitle)
        // 归一化后再归一化不会重复插入
        val again = LayoutOps.normalize(migrated)
        assertEquals(migrated, again)
        assertEquals(1, again.modules.first { it.id == "dashboard" }.groups.first().cards.count { it.key == "dash.vehicle_model" })
        // 编解码后仍保持拆分结果
        assertEquals(migrated, LayoutCodec.decode(LayoutCodec.encode(migrated)))
    }

    @Test
    fun cardSizeOverridesPersistAndAreSanitized() {
        var cfg = LayoutConfig.default()
        val batteryDef = CardCatalog.find("dash.battery")!!
        val infoDef = CardCatalog.find("dash.today_km")!!
        val parkingDef = CardCatalog.find(CardCatalog.PARKING_MAP_KEY)!!
        val wideDef = CardCatalog.find("dash.mileage_curve")!!
        // 默认档位：全部自适应，自然高度 KPI/停车地图为高（3 行）、普通小卡片为低（2 行）；整行卡片宽且不可调整
        assertEquals(CardWidth.Auto, CardCatalog.defaultWidth(batteryDef))
        assertEquals(CardHeight.Auto, CardCatalog.defaultHeight(batteryDef))
        assertEquals(CardHeight.High, CardCatalog.naturalHeight(batteryDef))
        assertEquals(CardHeight.Low, CardCatalog.naturalHeight(infoDef))
        assertEquals(CardHeight.High, CardCatalog.naturalHeight(parkingDef))
        assertEquals(listOf(CardWidth.Auto, CardWidth.Half, CardWidth.Full), CardCatalog.widthOptions())
        assertEquals(listOf(CardHeight.Auto, CardHeight.High, CardHeight.Tall), CardCatalog.heightOptions(parkingDef))
        assertEquals(listOf(CardHeight.Auto, CardHeight.Low, CardHeight.High), CardCatalog.heightOptions(infoDef))
        assertEquals(CardWidth.Full, CardCatalog.defaultWidth(wideDef))
        assertTrue(!CardCatalog.supportsResize(wideDef))
        assertTrue(CardCatalog.supportsResize(parkingDef))

        val parkingId = cfg.modules.first { it.id == "dashboard" }.groups.first { it.id == "dash_vehicle" }
            .cards.first { it.key == CardCatalog.PARKING_MAP_KEY }.id
        cfg = LayoutOps.setCardSize(cfg, "dashboard", "dash_core", "def_dash.battery", CardWidth.Full, CardHeight.Low)
        cfg = LayoutOps.setCardSize(cfg, "dashboard", "dash_vehicle", parkingId, CardWidth.Full, CardHeight.Tall)
        val encoded = LayoutCodec.encode(cfg)
        val decoded = LayoutCodec.decode(encoded)
        val b2 = decoded.modules.first { it.id == "dashboard" }.groups.first { it.id == "dash_core" }
            .cards.first { it.key == "dash.battery" }
        assertEquals(CardWidth.Full, b2.width)
        assertEquals(CardHeight.Low, b2.height)
        val p2 = decoded.modules.first { it.id == "dashboard" }.groups.first { it.id == "dash_vehicle" }
            .cards.first { it.key == CardCatalog.PARKING_MAP_KEY }
        assertEquals(CardWidth.Full, p2.width)
        assertEquals(CardHeight.Tall, p2.height)

        // 停车地图不支持低档位、整行卡片不支持调整尺寸
        assertEquals(cfg, LayoutOps.setCardSize(cfg, "dashboard", "dash_vehicle", parkingId, CardWidth.Full, CardHeight.Low))
        assertEquals(cfg, LayoutOps.setCardSize(cfg, "dashboard", "dash_curve", "def_dash.mileage_curve", CardWidth.Half, CardHeight.Low))

        // 异常数据归一化：停车地图非法高度回退自适应
        val dirty = encoded.replace("\"height\":\"Tall\"", "\"height\":\"Low\"")
        val cleaned = LayoutCodec.decode(dirty)
        val p3 = cleaned.modules.first { it.id == "dashboard" }.groups.first { it.id == "dash_vehicle" }
            .cards.first { it.key == CardCatalog.PARKING_MAP_KEY }
        assertEquals(CardHeight.Auto, p3.height)

        // 旧版 JSON 中 width/height 为 null 时按自适应解码
        val legacyNull = LayoutCodec.decode(
            """{"modules":[{"id":"dashboard","title":"总览","builtIn":"dashboard","groups":[{"id":"g","title":"G","cards":[{"id":"c","key":"dash.battery","width":null,"height":null}]}]}],"schema":3}"""
        )
        val nullCard = legacyNull.modules.first { it.id == "dashboard" }.groups.first().cards.single()
        assertEquals(CardWidth.Auto, nullCard.width)
        assertEquals(CardHeight.Auto, nullCard.height)
    }

    @Test
    fun adaptiveGridPlannerAlignsRowsAndExpandsLoneCards() {
        val battery = LayoutCard("a", "dash.battery")
        val info = LayoutCard("b", "dash.today_km")
        val rows = CardGridPlanner.plan(listOf(battery, info))
        assertEquals(1, rows.size)
        val row = rows.first()
        assertEquals(CardHeight.High, row.rowHeight)
        assertEquals(CardWidth.Half, row.cells[0].width)
        assertEquals(CardWidth.Half, row.cells[1].width)
        // 自适应高度都拉伸到同行最高，但内容仍按各自自然高度展示
        assertEquals(CardHeight.High, row.cells[0].height)
        assertEquals(CardHeight.High, row.cells[1].height)
        assertEquals(CardHeight.High, row.cells[0].contentHeight)
        assertEquals(CardHeight.Low, row.cells[1].contentHeight)

        // 自适应宽度：独占一行时全宽；手动窄且独占时保持半宽
        val loneAuto = CardGridPlanner.plan(listOf(LayoutCard("c", "dash.today_km"))).single()
        assertEquals(CardWidth.Full, loneAuto.cells.single().width)
        val loneHalf = CardGridPlanner.plan(listOf(LayoutCard("d", "dash.today_km", width = CardWidth.Half))).single()
        assertEquals(CardWidth.Half, loneHalf.cells.single().width)

        // 手动高度固定，不随同行拉伸；手动宽独占一行
        val explicitLow = CardGridPlanner.plan(
            listOf(LayoutCard("e", "dash.today_km", height = CardHeight.Low), LayoutCard("f", "dash.battery"))
        ).single()
        assertEquals(CardHeight.High, explicitLow.rowHeight)
        assertEquals(CardHeight.Low, explicitLow.cells[0].height)
        assertEquals(CardHeight.High, explicitLow.cells[1].height)
        val full = CardGridPlanner.plan(listOf(LayoutCard("g", "dash.battery", width = CardWidth.Full))).single()
        assertEquals(CardWidth.Full, full.cells.single().width)
        // 全宽 KPI 合并第二、三行后自适应按两行高度排布
        assertEquals(CardHeight.Low, full.rowHeight)
        assertEquals(CardHeight.Low, full.cells.single().contentHeight)
        // 整行图表卡片始终独占一行且高度随内容
        val wide = CardGridPlanner.plan(
            listOf(LayoutCard("h", "dash.mileage_curve"), LayoutCard("i", "dash.today_km"))
        )
        assertEquals(2, wide.size)
        assertTrue(wide[0].wide)
        assertEquals(CardWidth.Full, wide[1].cells.single().width)
    }

    @Test
    fun legacyDuplicateCardsAreMergedIntoRicherVersions() {
        val json = """
            {"modules":[{"id":"dashboard","title":"总览","builtIn":"dashboard","groups":[
              {"id":"g1","title":"G","cards":[
                {"id":"old_battery","key":"status.battery","title":"电量"},
                {"id":"old_mileage","key":"status.total_mileage"},
                {"id":"old_trend","key":"eff.monthly_mileage"}
              ]},
              {"id":"g2","title":"H","cards":[
                {"id":"new_battery","key":"dash.battery"},
                {"id":"old_battery2","key":"status.battery"}
              ]}
            ]}],"schema":2}
        """.trimIndent()
        val cfg = LayoutCodec.decode(json)
        assertTrue(CardCatalog.find("status.battery") == null)
        assertTrue(CardCatalog.find("status.total_mileage") == null)
        assertTrue(CardCatalog.find("eff.monthly_mileage") == null)
        val dash = cfg.modules.first { it.id == "dashboard" }
        val g1 = dash.groups.first { it.id == "g1" }.cards
        assertEquals(listOf("dash.battery", "dash.total_mileage", "dash.monthly_mileage"), g1.map { it.key })
        assertEquals("电量", g1[0].title)
        // 组内已有新卡时丢弃旧卡，保留新卡实例
        val g2 = dash.groups.first { it.id == "g2" }.cards
        assertEquals(listOf("dash.battery"), g2.map { it.key })
        assertEquals("new_battery", g2.single().id)
        // 默认统计模块仍包含月度里程趋势
        val eff = cfg.modules.first { it.id == "efficiency" }
        assertEquals("dash.monthly_mileage", eff.groups.first { it.id == "eff_monthly" }.cards.single().key)
    }

    @Test
    fun cardSelectionAppliesAddsAndRemovals() {
        val cfg = LayoutConfig.default()
        val group = cfg.modules.first { it.id == "dashboard" }.groups.first { it.id == "dash_core" }
        val originalKeys = group.cards.map { it.key }.toSet()
        val selected = originalKeys - "dash.battery" + "dash.today_km"
        val next = LayoutOps.applyCardSelection(cfg, "dashboard", "dash_core", selected)
        val nextGroup = next.modules.first { it.id == "dashboard" }.groups.first { it.id == "dash_core" }
        assertEquals(selected, nextGroup.cards.map { it.key }.toSet())
        assertEquals("dash.today_km", nextGroup.cards.last().key)
        // 选中集合不变时配置等价
        assertEquals(next, LayoutOps.applyCardSelection(next, "dashboard", "dash_core", selected))
        // 固定内容模块不生效
        assertEquals(next, LayoutOps.applyCardSelection(next, "trips", "x", emptySet()))
    }

    @Test
    fun fullWidthKpiMergesSubAndUsesTwoRowHeight() {
        val kpi = CardCatalog.find("dash.avg_energy")!!
        val info = CardCatalog.find("dash.today_km")!!
        val parking = CardCatalog.find(CardCatalog.PARKING_MAP_KEY)!!

        // 仅全宽 KPI 卡合并第二、三行；停车地图与信息卡不受影响
        assertTrue(CardCatalog.usesInlineSub(kpi, CardWidth.Full))
        assertTrue(!CardCatalog.usesInlineSub(kpi, CardWidth.Half))
        assertTrue(!CardCatalog.usesInlineSub(kpi, CardWidth.Auto))
        assertTrue(!CardCatalog.usesInlineSub(info, CardWidth.Full))
        assertTrue(!CardCatalog.usesInlineSub(parking, CardWidth.Full))
        assertEquals(CardHeight.Low, CardCatalog.effectiveNaturalHeight(kpi, CardWidth.Full))
        assertEquals(CardHeight.High, CardCatalog.effectiveNaturalHeight(kpi, CardWidth.Half))
        assertEquals(CardHeight.High, CardCatalog.effectiveNaturalHeight(parking, CardWidth.Full))

        // 全宽 + 自适应：行高与内容高度都为两行
        val autoFull = CardGridPlanner.plan(listOf(LayoutCard("a", kpi.key, width = CardWidth.Full))).single()
        assertEquals(CardHeight.Low, autoFull.rowHeight)
        assertEquals(CardHeight.Low, autoFull.cells.single().height)
        assertEquals(CardHeight.Low, autoFull.cells.single().contentHeight)

        // 全宽 + 手动低：仍按两行高度渲染（说明不会被隐藏，由内容层合并到数值右侧）
        val explicitLow = CardGridPlanner.plan(
            listOf(LayoutCard("b", kpi.key, width = CardWidth.Full, height = CardHeight.Low))
        ).single()
        assertEquals(CardHeight.Low, explicitLow.rowHeight)
        assertEquals(CardHeight.Low, explicitLow.cells.single().contentHeight)

        // 全宽 + 手动高：尊重用户选择的三行高度
        val explicitHigh = CardGridPlanner.plan(
            listOf(LayoutCard("c", kpi.key, width = CardWidth.Full, height = CardHeight.High))
        ).single()
        assertEquals(CardHeight.High, explicitHigh.rowHeight)
        assertEquals(CardHeight.High, explicitHigh.cells.single().contentHeight)

        // 自适应宽度独占一行铺满时同样按两行合并；与相邻卡成对时仍为三行自然高度
        val loneAuto = CardGridPlanner.plan(listOf(LayoutCard("d", kpi.key))).single()
        assertEquals(CardWidth.Full, loneAuto.cells.single().width)
        assertEquals(CardHeight.Low, loneAuto.rowHeight)
        val paired = CardGridPlanner.plan(listOf(LayoutCard("e", kpi.key), LayoutCard("f", "dash.battery"))).single()
        assertEquals(CardWidth.Half, paired.cells[0].width)
        assertEquals(CardHeight.High, paired.rowHeight)
        assertEquals(CardHeight.High, paired.cells[0].contentHeight)
    }

    @Test
    fun realtimeCardsAreGroupedTogetherInCatalog() {
        val grouped = CardCatalog.grouped()
        assertEquals(
            setOf(
                CardCategories.REALTIME, CardCategories.DRIVING, CardCategories.CHARGING,
                CardCategories.MONTHLY, CardCategories.VEHICLE, CardCategories.CHARTS
            ),
            grouped.map { it.first }.toSet()
        )
        val allKeys = grouped.flatMap { (_, defs) -> defs.map { it.key } }
        assertEquals(CardCatalog.all.size, allKeys.size)
        assertEquals(CardCatalog.all.map { it.key }.toSet(), allKeys.toSet())

        // 「实时状态」分类与界面绿点标记的实时卡片一一对应
        val realtime = grouped.first { it.first == CardCategories.REALTIME }.second.map { it.key }.toSet()
        val liveKeys = setOf("dash.battery", "dash.range", "dash.total_mileage") +
            CardCatalog.all.filter { it.key.startsWith("status.") }.map { it.key }
        assertEquals(liveKeys, realtime)
        assertTrue(!CardCatalog.find("dash.avg_energy")!!.category.equals(CardCategories.REALTIME))
        assertTrue(CardCatalog.find("dash.avg_energy")!!.category == CardCategories.DRIVING)
        // 整行图表卡片统一归入「图表与统计」
        assertTrue(CardCatalog.all.filter { it.size == CardSize.Wide }
            .all { it.category == CardCategories.CHARTS })
    }
}
