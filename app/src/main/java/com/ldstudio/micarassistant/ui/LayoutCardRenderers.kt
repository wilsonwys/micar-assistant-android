package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.CardCatalog
import com.ldstudio.micarassistant.domain.CardHeight
import com.ldstudio.micarassistant.domain.CardWidth
import com.ldstudio.micarassistant.domain.DashboardData
import com.ldstudio.micarassistant.domain.DashboardInsights
import com.ldstudio.micarassistant.domain.EfficiencyData
import com.ldstudio.micarassistant.domain.ExtremeItem
import com.ldstudio.micarassistant.domain.ExtremeResult
import com.ldstudio.micarassistant.domain.MonthStats
import com.ldstudio.micarassistant.domain.PrivacyMask
import com.ldstudio.micarassistant.domain.RecentEnergy30
import com.ldstudio.micarassistant.domain.StatusCalculator
import com.ldstudio.micarassistant.domain.StatusInfo
import com.ldstudio.micarassistant.domain.TrackPoint
import com.ldstudio.micarassistant.ui.components.BarChart
import com.ldstudio.micarassistant.ui.components.EmptyBox
import com.ldstudio.micarassistant.ui.components.InfoCard
import com.ldstudio.micarassistant.ui.components.InfoGrid
import com.ldstudio.micarassistant.ui.components.InfoItem
import com.ldstudio.micarassistant.ui.components.InfoTone
import com.ldstudio.micarassistant.ui.components.KpiCard
import com.ldstudio.micarassistant.ui.components.ListMaxHeight
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.MileageChart
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.PanelShape
import com.ldstudio.micarassistant.ui.map.MicarParkingMapCard
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors

/** 卡片渲染上下文：所有可组件化卡片共享同一份界面状态与跳转回调 */
data class LayoutCardEnv(
    val state: AppUiState,
    val privacyMode: Boolean,
    val onOpenTrip: (String, String) -> Unit,
    /** 由当前本地数据派生的速览指标，页面级计算一次供多张卡片共享 */
    val insights: DashboardInsights = DashboardInsights()
)

/**
 * 按卡片 key 渲染具体内容；小卡片填满所在网格单元，整行卡片填满宽度；titleOverride 支持卡片实例自定义名称。
 * width/height 为解析后的宽度与内容高度档位：全宽 KPI 卡把第 2、3 行合并到同一行（低高度也保留说明），
 * 自适应高度按两行展示；仅窄卡片且低高度时隐藏 KpiCard 第 3 行。
 */
@Composable
fun LayoutCardContent(
    key: String,
    env: LayoutCardEnv,
    modifier: Modifier = Modifier,
    titleOverride: String = "",
    width: CardWidth = CardWidth.Auto,
    height: CardHeight = CardHeight.Auto
) {
    val title = titleOverride.ifBlank { CardCatalog.title(key) }
    val def = CardCatalog.find(key)
    val widthMode = when (width) {
        CardWidth.Auto -> if (def?.size == com.ldstudio.micarassistant.domain.CardSize.Wide) CardWidth.Full else CardWidth.Half
        else -> width
    }
    val heightMode = if (height == CardHeight.Auto) {
        CardCatalog.effectiveNaturalHeight(def, widthMode)
    } else {
        height
    }
    val isLow = heightMode == CardHeight.Low
    val inlineSub = CardCatalog.usesInlineSub(def, widthMode)
    val showSub = !isLow || inlineSub
    when (key) {
        // ---------- 总览：核心指标 ----------
        "dash.battery" -> {
            val d = env.state.dashboard
            KpiCard(
                label = title,
                value = d?.status?.batteryLevel?.let { fmtNum(it, 0) } ?: "—",
                unit = "%",
                sub = "实时车况",
                modifier = modifier.fillMaxWidth(),
                dataAccent = true,
                showSub = showSub,
                inlineSub = inlineSub,
                compact = isLow,
                minHeight = 0.dp,
                live = true
            )
        }
        "dash.range" -> {
            val d = env.state.dashboard
            KpiCard(
                label = title,
                value = d?.status?.remainingRange?.let { fmtNum(it, 0) } ?: "—",
                unit = "km",
                sub = "预估可行驶里程",
                modifier = modifier.fillMaxWidth(),
                dataAccent = true,
                showSub = showSub,
                inlineSub = inlineSub,
                compact = isLow,
                minHeight = 0.dp,
                live = true
            )
        }
        "dash.total_mileage" -> {
            val d = env.state.dashboard
            val bindDays = d?.summary?.carBindDays?.takeIf { it > 0 }
            val totalMileage = d?.let { it.status.totalMileage ?: it.summary.totalMileage }
            KpiCard(
                label = title,
                value = totalMileage?.let { fmtNum(it, 0) } ?: "—",
                unit = "km",
                sub = if (bindDays != null) "绑定 ${fmtNum(bindDays, 0)} 天" else "当前总里程",
                modifier = modifier.fillMaxWidth(),
                dataAccent = true,
                showSub = showSub,
                inlineSub = inlineSub,
                compact = isLow,
                minHeight = 0.dp,
                live = true
            )
        }
        "dash.avg_energy" -> {
            val d = env.state.dashboard
            val sum = d?.summary
            val sub = buildList {
                if (!sum?.energyTitle.isNullOrBlank()) add(sum?.energyTitle.orEmpty())
                if (!sum?.energyRank.isNullOrBlank()) add("排名 ${sum?.energyRank.orEmpty()}")
            }.joinToString(" · ")
            KpiCard(
                label = title,
                value = sum?.avgEnergyConsumption?.let { fmtNum(it, 1) } ?: "—",
                unit = "kWh/100km",
                sub = sub,
                modifier = modifier.fillMaxWidth(),
                dataAccent = true,
                showSub = showSub,
                inlineSub = inlineSub,
                compact = isLow,
                minHeight = 0.dp
            )
        }
        "dash.charge_count" -> {
            val d = env.state.dashboard
            val energy = d?.charges?.sumOf { it.energy } ?: 0.0
            KpiCard(
                label = title,
                value = d?.charges?.size?.toString() ?: "—",
                unit = "次",
                sub = "累计 ${fmtNum(energy, 1)} kWh",
                modifier = modifier.fillMaxWidth(),
                dataAccent = true,
                showSub = showSub,
                inlineSub = inlineSub,
                compact = isLow,
                minHeight = 0.dp
            )
        }
        "dash.recent_trips" -> {
            val d = env.state.dashboard
            val latestTrip = d?.trips?.firstOrNull()
            KpiCard(
                label = title,
                value = d?.trips?.size?.toString() ?: "—",
                unit = "条",
                sub = latestTrip?.let { fmtShortDateTime(it.tripStartTime) } ?: "按活跃日逐日补拉",
                modifier = modifier.fillMaxWidth(),
                dataAccent = true,
                showSub = showSub,
                inlineSub = inlineSub,
                compact = isLow,
                minHeight = 0.dp
            )
        }
        // ---------- 总览：驾驶方式 ----------
        "dash.drive_mode" -> {
            val d = env.state.dashboard
            if (d == null) {
                WidePlaceholder("暂无驾驶方式数据", modifier)
            } else {
                DashDriveMode(d, modifier)
            }
        }
        // ---------- 总览：近30天能耗 ----------
        "dash.energy30" -> {
            val d = env.state.dashboard
            if (d == null || d.recentEnergy.tripCount == 0) {
                WidePlaceholder("暂无近30天能耗数据", modifier)
            } else {
                DashEnergy30(d.recentEnergy, modifier)
            }
        }
        // ---------- 总览：行车速览 ----------
        "dash.today_trips" -> {
            val d = env.state.dashboard
            InfoCard(title, if (d != null) "${dashTodayTrips(d)} 次" else "—", tone = InfoTone.Data, modifier = modifier.fillMaxWidth())
        }
        "dash.trips30" -> {
            val d = env.state.dashboard
            InfoCard(title, if (d != null) "${dashTrips30(d).size} 次" else "—", tone = InfoTone.Data, modifier = modifier.fillMaxWidth())
        }
        "dash.km30" -> {
            val d = env.state.dashboard
            InfoCard(
                title,
                if (d != null) fmtNum(dashTrips30(d).sumOf { it.km }, 1) else "—",
                unit = "km",
                tone = InfoTone.Data,
                modifier = modifier.fillMaxWidth()
            )
        }
        "dash.latest_trip" -> {
            val d = env.state.dashboard
            InfoCard(title, d?.trips?.firstOrNull()?.let { fmtShortDateTime(it.tripStartTime) } ?: "—", modifier = modifier.fillMaxWidth())
        }
        "dash.latest_charge" -> {
            val d = env.state.dashboard
            InfoCard(title, d?.charges?.firstOrNull()?.let { fmtShortDateTime(it.startTime) } ?: "—", modifier = modifier.fillMaxWidth())
        }
        "dash.latest_charge_energy" -> {
            val d = env.state.dashboard
            InfoCard(
                title,
                d?.charges?.firstOrNull()?.let { fmtNum(it.energy, 1) } ?: "—",
                unit = "kWh",
                tone = InfoTone.Data,
                modifier = modifier.fillMaxWidth()
            )
        }
        // ---------- 行车：由行程摘要与每日里程派生 ----------
        "dash.today_km" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.todayKm, 1) } ?: "—", "km", modifier
        )
        "dash.today_duration" -> {
            val parts = if (env.state.dashboard != null) durationParts(env.insights.todayDurationMs) else "—" to ""
            InsightCard(title, parts.first, parts.second, modifier)
        }
        "dash.yesterday_km" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.yesterdayKm, 1) } ?: "—", "km", modifier
        )
        "dash.week_km" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.weekKm, 1) } ?: "—", "km", modifier
        )
        "dash.week_trips" -> InsightCard(
            title, env.state.dashboard?.let { "${env.insights.weekTrips}" } ?: "—", "次", modifier
        )
        "dash.km7" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.km7, 1) } ?: "—", "km", modifier
        )
        "dash.month_km" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.monthKm, 1) } ?: "—", "km", modifier
        )
        "dash.month_trips" -> InsightCard(
            title, env.state.dashboard?.let { "${env.insights.monthTrips}" } ?: "—", "次", modifier
        )
        "dash.avg_trip_km" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.avgTripKm, 1) } ?: "—", "km", modifier
        )
        "dash.avg_trip_duration" -> {
            val parts = if (env.state.dashboard != null) durationParts(env.insights.avgTripDurationMs) else "—" to ""
            InsightCard(title, parts.first, parts.second, modifier)
        }
        "dash.longest_trip" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.longestTripKm, 1) } ?: "—", "km", modifier
        )
        "dash.max_speed" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.maxSpeed, 0) } ?: "—", "km/h", modifier
        )
        "dash.ad_km" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.adMileage, 1) } ?: "—", "km", modifier
        )
        "dash.ad_percent" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.adPercent, 0) } ?: "—", "%", modifier
        )
        "dash.apa_count" -> {
            val months = env.state.dashboard?.months.orEmpty()
            val has = months.any { it.apaCnt != null }
            InfoCard(
                title,
                if (has) months.sumOf { it.apaCnt ?: 0 }.toString() else "—",
                unit = "次",
                modifier = modifier.fillMaxWidth()
            )
        }
        "dash.avp_count" -> {
            val months = env.state.dashboard?.months.orEmpty()
            val has = months.any { it.avpCnt != null }
            InfoCard(
                title,
                if (has) months.sumOf { it.avpCnt ?: 0 }.toString() else "—",
                unit = "次",
                modifier = modifier.fillMaxWidth()
            )
        }
        // ---------- 充电：由充电记录派生 ----------
        "dash.today_charge_energy" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.todayChargeEnergy, 1) } ?: "—", "kWh", modifier
        )
        "dash.today_charge_count" -> InsightCard(
            title, env.state.dashboard?.let { "${env.insights.todayChargeCount}" } ?: "—", "次", modifier
        )
        "dash.month_charge_energy" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.monthChargeEnergy, 1) } ?: "—", "kWh", modifier
        )
        "dash.month_charge_count" -> InsightCard(
            title, env.state.dashboard?.let { "${env.insights.monthChargeCount}" } ?: "—", "次", modifier
        )
        "dash.avg_charge_energy" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.avgChargeEnergy, 1) } ?: "—", "kWh", modifier
        )
        "dash.total_charge_energy" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.totalChargeEnergy, 1) } ?: "—", "kWh", modifier
        )
        "dash.dc_charge_count" -> InsightCard(
            title, env.state.dashboard?.let { "${env.insights.dcCount}" } ?: "—", "次", modifier
        )
        "dash.ac_charge_count" -> InsightCard(
            title, env.state.dashboard?.let { "${env.insights.acCount}" } ?: "—", "次", modifier
        )
        "dash.latest_charge_duration" -> {
            val parts = if (env.state.dashboard != null) {
                chargeDurationParts(env.insights.latestChargeDurationSec)
            } else "—" to ""
            InsightCard(title, parts.first, parts.second, modifier)
        }
        // ---------- 月度：当前自然月统计 ----------
        "dash.month_avail_days" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.monthAvailDays, 0) } ?: "—", "天", modifier
        )
        "dash.month_energy" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.monthEnergy, 1) } ?: "—", "kWh", modifier
        )
        "dash.month_avg_energy" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.monthAvgEnergy, 1) } ?: "—", "kWh/100km", modifier
        )
        "dash.month_max_trip" -> InsightCard(
            title, env.state.dashboard?.let { fmtNum(env.insights.monthMaxTrip, 1) } ?: "—", "km", modifier
        )
        "dash.month_drive_energy_pct" -> {
            val month = currentMonth(env)
            InfoCard(
                title,
                month?.drivingEnergyPercent?.let { fmtNum(it, 0) } ?: "—",
                unit = "%",
                tone = InfoTone.Data,
                modifier = modifier.fillMaxWidth()
            )
        }
        "dash.month_climate_energy_pct" -> {
            val month = currentMonth(env)
            InfoCard(
                title,
                month?.tempCtrlEnergyPercent?.let { fmtNum(it, 0) } ?: "—",
                unit = "%",
                tone = InfoTone.Data,
                modifier = modifier.fillMaxWidth()
            )
        }
        // ---------- 总览：车辆信息 ----------
        "dash.vehicle_name" -> {
            val d = env.state.dashboard
            val name = d?.vehicle?.let { v -> v.carName.ifBlank { v.carModel } }?.ifBlank { "未绑定" } ?: "未绑定"
            InfoCard(title, name, modifier = modifier.fillMaxWidth())
        }
        "dash.vehicle_model" -> {
            val d = env.state.dashboard
            val carModel = d?.vehicle?.carModel?.ifBlank { "—" } ?: "—"
            InfoCard(title, carModel, modifier = modifier.fillMaxWidth())
        }
        "dash.vehicle_plate" -> {
            val d = env.state.dashboard
            val rawPlate = d?.vehicle?.carPlate.orEmpty()
            val carPlate = when {
                rawPlate.isBlank() -> "—"
                env.privacyMode -> PrivacyMask.plate(rawPlate)
                else -> rawPlate
            }
            InfoCard(title, carPlate, modifier = modifier.fillMaxWidth())
        }
        "dash.daily_km" -> {
            val d = env.state.dashboard
            val totalMileage = d?.let { it.status.totalMileage ?: it.summary.totalMileage }
            val bindDays = d?.summary?.carBindDays?.takeIf { it > 0 }
            val dailyKm = if (totalMileage != null && bindDays != null) totalMileage / bindDays else null
            InfoCard(title, dailyKm?.let { fmtNum(it, 1) } ?: "—", unit = "km", tone = InfoTone.Data, modifier = modifier.fillMaxWidth())
        }
        "dash.bind_days" -> {
            val days = env.state.dashboard?.summary?.carBindDays
            InfoCard(title, days?.let { fmtNum(it, 0) } ?: "—", unit = "天", modifier = modifier.fillMaxWidth())
        }
        "dash.best_energy" -> {
            val d = env.state.dashboard
            val best = d?.summary?.bestEnergyConsumption
                ?: d?.months?.mapNotNull { it.bestEnergyConsumption }?.minOrNull()
            InfoCard(title, best?.let { fmtNum(it, 1) } ?: "—", unit = "kWh/100km", tone = InfoTone.Data, modifier = modifier.fillMaxWidth())
        }
        "dash.last_trip_score" -> {
            val score = env.state.dashboard?.lastTripScore
            InfoCard(title, score?.let { fmtNum(it, 0) } ?: "—", unit = "分", tone = InfoTone.Data, modifier = modifier.fillMaxWidth())
        }
        "dash.parking" -> {
            val d = env.state.dashboard
            val parkingText = when {
                d == null || d.parking.isBlank() -> "—"
                env.privacyMode -> PrivacyMask.spot(d.parking)
                else -> d.parking
            }
            InfoCard(title, parkingText, modifier = modifier.fillMaxWidth())
        }
        "dash.parking_time" -> {
            val endTime = env.insights.lastTripEndTime
            InfoCard(
                title,
                if (env.state.dashboard != null) fmtShortDateTime(endTime) else "—",
                modifier = modifier.fillMaxWidth()
            )
        }
        "dash.parking_map" -> {
            val parking = env.state.dashboard?.parkingPosition
            val point = parking?.let { TrackPoint(it.lng, it.lat) }
            val address = parking?.address.orEmpty()
            val markerLabel = when {
                address.isBlank() -> "停车位置"
                env.privacyMode -> "停车位置：" + PrivacyMask.address(address)
                else -> "停车位置：$address"
            }
            val settings = env.state.settings
            val subtitle = parking?.time?.let { "位置更新于 " + TimeUtil.hourMinute(it) }.orEmpty()
            MicarParkingMapCard(
                title = title,
                subtitle = subtitle,
                point = point,
                markerLabel = markerLabel,
                mapEnabled = settings.mapEnabled,
                mapProvider = settings.mapProvider,
                amapKey = settings.amapKey,
                amapPrivacyAgreed = settings.amapPrivacyAgreed,
                modifier = modifier.fillMaxWidth()
            )
        }
        // ---------- 总览：图表 ----------
        "dash.mileage_curve" -> {
            val d = env.state.dashboard
            if (d == null) {
                WidePlaceholder("正在加载里程曲线…", modifier)
            } else {
                Column(modifier = modifier.fillMaxWidth()) {
                    MileageChart(d.mileage)
                    Spacer(Modifier.height(6.dp))
                    val points = d.mileage.points
                    val note = if (points.isNotEmpty()) {
                        buildString {
                            append("双指缩放、拖动查看每日累计")
                            if (d.mileage.tail != null && d.mileage.current != null) {
                                append("；当月未汇总，末段按实时里程 ${fmtNum(d.mileage.current, 0)} km 衔接")
                            }
                        }
                    } else "同步月度统计后生成累计里程曲线"
                    NoteText(note)
                }
            }
        }
        "dash.monthly_mileage" -> {
            val d = env.state.dashboard
            if (d == null) {
                WidePlaceholder("暂无月度里程数据", modifier)
            } else {
                BarChart(items = dashMonthlyBars(d), unit = " km", modifier = modifier.fillMaxWidth())
            }
        }
        // ---------- 车况：逐项状态卡片 ----------
        else -> if (key.startsWith("status.")) {
            val spec = statusSpec(key, env.state.status)
            InfoCard(
                label = title,
                value = spec.value,
                unit = spec.unit,
                tone = spec.tone,
                maxLines = spec.maxLines,
                live = true,
                modifier = modifier.fillMaxWidth()
            )
        } else if (key.startsWith("eff.")) {
            EfficiencyCard(key, env, title, modifier)
        } else {
            WidePlaceholder("未知卡片", modifier)
        }
    }
}

@Composable
private fun InsightCard(title: String, value: String, unit: String, modifier: Modifier = Modifier) {
    InfoCard(
        title,
        value,
        unit = unit,
        tone = InfoTone.Data,
        modifier = modifier.fillMaxWidth()
    )
}

/** 毫秒时长拆成数值与单位：不足 1 小时显示分钟，否则显示小时 */
private fun durationParts(ms: Double?): Pair<String, String> {
    if (ms == null) return "—" to ""
    val minutes = ms / 60000.0
    return if (minutes >= 60) fmtNum(minutes / 60.0, 1) to "小时" else fmtNum(minutes, 0) to "分钟"
}

/** 充电时长（秒）拆成数值与单位 */
private fun chargeDurationParts(sec: Double?): Pair<String, String> {
    if (sec == null) return "—" to ""
    return if (sec >= 3600) fmtNum(sec / 3600.0, 1) to "小时" else fmtNum(sec / 60.0, 0) to "分钟"
}

/**
 * 驾驶方式：参考小米汽车「行程占比」卡片。
 * 上方左右两列为辅助驾驶 / 人驾里程，中间为蓝绿双色占比条，下方为对应名称与占比。
 */
@Composable
private fun DashDriveMode(d: DashboardData, modifier: Modifier = Modifier) {
    val c = LocalMicarColors.current
    val totalMileage = d.status.totalMileage ?: d.summary.totalMileage
    val adKm = d.summary.adMileage?.takeIf { it > 0 }
    val adPct = d.summary.adMileagePercent.trim().trimEnd('%').toDoubleOrNull()
    val adRatio = (adPct ?: if (adKm != null && totalMileage != null && totalMileage > 0) {
        adKm / totalMileage * 100.0
    } else null)?.coerceIn(0.0, 100.0)
    val manualRatio = adRatio?.let { (100.0 - it).coerceIn(0.0, 100.0) }
    val manualKm = when {
        adKm != null && totalMileage != null && totalMileage >= adKm -> totalMileage - adKm
        adKm != null && adRatio != null && adRatio > 0 -> adKm * (100.0 - adRatio) / adRatio
        else -> null
    }
    if (adKm == null && adRatio == null) {
        WidePlaceholder("暂无辅助驾驶数据", modifier)
        return
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            DistanceValue(adKm, "km")
            DistanceValue(manualKm, "km")
        }
        Spacer(Modifier.height(9.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(c.surface3)
        ) {
            if (adRatio != null && adRatio > 0.0) {
                Box(
                    modifier = Modifier
                        .weight(adRatio.toFloat())
                        .height(6.dp)
                        .background(c.accent)
                )
            }
            if (manualRatio != null && manualRatio > 0.0) {
                Box(
                    modifier = Modifier
                        .weight(manualRatio.toFloat())
                        .height(6.dp)
                        .background(c.ok)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            RatioLabel("辅助驾驶", adRatio)
            RatioLabel("人驾", manualRatio)
        }
    }
}

/** 占比卡片顶部的里程数值：主数值 19sp 半粗白色，单位小号灰字基线对齐 */
@Composable
private fun DistanceValue(km: Double?, unit: String) {
    val c = LocalMicarColors.current
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            text = km?.let { fmtNum(it, 0) } ?: "—",
            style = MaterialTheme.typography.headlineSmall,
            color = c.text,
            maxLines = 1
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = unit,
            style = MaterialTheme.typography.labelSmall,
            color = c.muted,
            maxLines = 1,
            modifier = Modifier.padding(bottom = 3.dp)
        )
    }
}

/** 占比卡片底部的名称与百分比：名称灰、百分比次级文字色 */
@Composable
private fun RatioLabel(label: String, ratio: Double?) {
    val c = LocalMicarColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
        Spacer(Modifier.width(4.dp))
        Text(
            text = if (ratio != null) "${fmtNum(ratio, 0)}%" else "—",
            style = MaterialTheme.typography.labelSmall,
            color = c.text2,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

/**
 * 近30天能耗：参考小米汽车「近30天能耗」卡片。
 * 左侧为平均电耗与最佳电耗，右侧为近 30 天平均相对累计平均的对比环（本地无车友数据，改用个人累计均值对比）。
 */
@Composable
private fun DashEnergy30(data: RecentEnergy30, modifier: Modifier = Modifier) {
    val c = LocalMicarColors.current
    val diff = data.diffVsOverallPct
    val better = diff == null || diff >= 0.0
    val ringColor = if (better) c.ok else c.warn
    // 圆环表示与累计平均的接近程度：差距越大环越短，接近持平则接近整环
    val ratio = if (diff == null) 0f else (1.0 - kotlin.math.abs(diff) / 100.0).coerceIn(0.0, 1.0).toFloat()
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            EnergyValue("平均电耗", data.avgKwhPer100, "kWh/100km")
            EnergyValue("最佳电耗", data.bestKwhPer100, "kWh/100km")
        }
        Spacer(Modifier.width(12.dp))
        Box(modifier = Modifier.size(92.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 6.dp.toPx()
                inset(stroke / 2f) {
                    drawArc(
                        color = c.surface3,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                    if (ratio > 0f) {
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = 360f * ratio,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = when {
                        diff == null -> "—"
                        else -> "${fmtNum(kotlin.math.abs(diff), 0)}%"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.text,
                    maxLines = 1
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = when {
                        diff == null -> "较累计"
                        diff > 0.5 -> "低于累计"
                        diff < -0.5 -> "高于累计"
                        else -> "与累计持平"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun EnergyValue(label: String, value: Double?, unit: String) {
    val c = LocalMicarColors.current
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value?.let { fmtNum(it, 1) } ?: "—",
                style = MaterialTheme.typography.headlineSmall,
                color = c.text,
                maxLines = 1
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = unit,
                style = MaterialTheme.typography.labelSmall,
                color = c.muted,
                maxLines = 1,
                modifier = Modifier.padding(bottom = 3.dp)
            )
        }
        Spacer(Modifier.height(1.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = c.muted,
            maxLines = 1
        )
    }
}

private fun dashTrips30(d: DashboardData): List<com.ldstudio.micarassistant.domain.TripSummary> {
    val since30 = System.currentTimeMillis() - 30L * 86400000L
    return d.trips.filter { (it.tripStartTime ?: 0L) > since30 }
}

private fun dashTodayTrips(d: DashboardData): Int {
    val todayStart = TimeUtil.parseTime(TimeUtil.todayCst() + " 00:00:00") ?: 0L
    return d.trips.count { (it.tripStartTime ?: 0L) > todayStart }
}

private fun dashMonthlyBars(d: DashboardData): List<Pair<String, Double>> = d.months.map { m ->
    val label = if (m.month.length >= 6) "${m.month.substring(2, 4)}/${m.month.substring(4, 6)}" else m.month
    label to (m.monthMileage ?: 0.0)
}

private data class StatusSpec(
    val value: String,
    val unit: String = "",
    val tone: InfoTone = InfoTone.Normal,
    val maxLines: Int = 1
)

private fun statusSpec(key: String, st: StatusInfo?): StatusSpec {
    if (st == null || !st.hasData) return StatusSpec("—")
    fun closedTone(v: Int?): InfoTone = when (v) {
        1 -> InfoTone.Warn
        0, 2 -> InfoTone.Ok
        else -> InfoTone.Normal
    }
    fun winTone(v: Double?): InfoTone = when {
        v == null -> InfoTone.Normal
        v > 0 -> InfoTone.Warn
        else -> InfoTone.Ok
    }
    fun onTone(v: Int?): InfoTone = when (v) {
        null -> InfoTone.Normal
        0 -> InfoTone.Ok
        else -> InfoTone.Warn
    }
    fun sentryTone(v: Int?): InfoTone = when (v) {
        null -> InfoTone.Normal
        0 -> InfoTone.Ok
        else -> InfoTone.Warn
    }
    fun tireTone(v: Int?): InfoTone = if (StatusCalculator.tireWarn(v)) InfoTone.Warn else InfoTone.Ok
    val lockTone = when (st.lock) {
        2 -> InfoTone.Ok
        1 -> InfoTone.Warn
        else -> InfoTone.Normal
    }
    return when (key) {
        "status.cltc_range" -> StatusSpec(fmtNum(st.cltcRange, 0), "km", InfoTone.Data)
        "status.wltc_range" -> StatusSpec(fmtNum(st.wltcRange, 0), "km", InfoTone.Data)
        "status.charge_port" -> StatusSpec(StatusCalculator.openCloseText(st.chargePort), tone = closedTone(st.chargePort))
        "status.speed" -> StatusSpec(fmtNum(st.speed, 0), "km/h", InfoTone.Data)
        "status.gear" -> StatusSpec(st.gearText)
        "status.timestamp" -> StatusSpec(st.timestamp?.let { fmtShortDateTime(it) } ?: "—")
        "status.lock" -> StatusSpec(StatusCalculator.lockText(st.lock), tone = lockTone)
        "status.frunk" -> StatusSpec(StatusCalculator.openCloseText(st.frunk), tone = closedTone(st.frunk))
        "status.trunk" -> StatusSpec(StatusCalculator.trunkText(st.trunk), tone = closedTone(st.trunk))
        "status.window_fl" -> StatusSpec(StatusCalculator.windowText(st.windowFl), tone = winTone(st.windowFl))
        "status.window_fr" -> StatusSpec(StatusCalculator.windowText(st.windowFr), tone = winTone(st.windowFr))
        "status.window_rl" -> StatusSpec(StatusCalculator.windowText(st.windowRl), tone = winTone(st.windowRl))
        "status.window_rr" -> StatusSpec(StatusCalculator.windowText(st.windowRr), tone = winTone(st.windowRr))
        "status.ac" -> StatusSpec(StatusCalculator.onOff(st.acOn), tone = onTone(st.acOn))
        "status.target_temp" -> StatusSpec(fmtNum(st.targetTemp, 0), "°C", InfoTone.Data)
        "status.in_temp" -> StatusSpec(fmtNum(st.inTemp, 0), "°C", InfoTone.Data)
        "status.defrost" -> StatusSpec(StatusCalculator.onOff(st.defrost), tone = onTone(st.defrost))
        "status.rear_defrost" -> StatusSpec(StatusCalculator.onOff(st.rearDefrost), tone = onTone(st.rearDefrost))
        "status.max_cool" -> StatusSpec(StatusCalculator.onOff(st.maxCool), tone = onTone(st.maxCool))
        "status.max_heat" -> StatusSpec(StatusCalculator.onOff(st.maxHeat), tone = onTone(st.maxHeat))
        "status.tire_fl" -> StatusSpec(fmtInt(st.tireFl), "kPa", tireTone(st.tireFl))
        "status.tire_fr" -> StatusSpec(fmtInt(st.tireFr), "kPa", tireTone(st.tireFr))
        "status.tire_rl" -> StatusSpec(fmtInt(st.tireRl), "kPa", tireTone(st.tireRl))
        "status.tire_rr" -> StatusSpec(fmtInt(st.tireRr), "kPa", tireTone(st.tireRr))
        "status.sentry" -> StatusSpec(StatusCalculator.sentryText(st.sentry), tone = sentryTone(st.sentry))
        "status.remote_start" -> StatusSpec(StatusCalculator.onOff(st.remoteStart), tone = onTone(st.remoteStart))
        "status.remote_start_time" -> StatusSpec(st.lastRemoteStart?.let { fmtShortDateTime(it) } ?: "—")
        "status.scheduled_charge" -> StatusSpec(StatusCalculator.onOff(st.scheduledCharge), tone = onTone(st.scheduledCharge))
        "status.scheduled_start" -> StatusSpec(st.scheduledStart ?: "—")
        "status.scheduled_end" -> StatusSpec(st.scheduledEnd ?: "—")
        else -> StatusSpec("—")
    }
}

private fun currentMonth(env: LayoutCardEnv): MonthStats? {
    val key = TimeUtil.todayCst().take(7).replace("-", "")
    return env.state.dashboard?.months?.firstOrNull { it.month == key }
}

@Composable
private fun EfficiencyCard(key: String, env: LayoutCardEnv, title: String, modifier: Modifier = Modifier) {
    val data = env.state.efficiency
    when (key) {
        "eff.month_list" -> {
            if (data == null) {
                WidePlaceholder("暂无月度统计，请先同步", modifier)
            } else if (data.months.isEmpty()) {
                EmptyBox("暂无月度统计，请先同步", modifier)
            } else {
                val monthsDesc = data.months.sortedByDescending { it.month }
                val meta = "共 ${monthsDesc.size} 个月" + if (monthsDesc.size > 3) "，上下滑动查看" else ""
                Column(modifier = modifier.fillMaxWidth()) {
                    NoteText(meta)
                    Spacer(Modifier.height(8.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = ListMaxHeight)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        monthsDesc.forEach { m -> MonthCard(m) }
                    }
                }
            }
        }
        "eff.extreme_duration" -> ExtremeGroupCard(title, listOf("longest", "shortest", "longestTime", "shortestTime"), data, env, modifier)
        "eff.extreme_time" -> ExtremeGroupCard(title, listOf("earliestStart", "latestStart", "earliestEnd", "latestEnd"), data, env, modifier)
        "eff.extreme_energy" -> ExtremeGroupCard(
            title,
            listOf("topSpeed", "fastestAvg", "maxEnergy", "minEnergy", "bestEfficiency", "worstEfficiency"),
            data, env, modifier
        )
        "eff.extreme_score" -> ExtremeGroupCard(title, listOf("bestSafety", "bestEcoScore", "bestSmart"), data, env, modifier)
        else -> WidePlaceholder("未知卡片", modifier)
    }
}

@Composable
private fun ExtremeGroupCard(
    title: String,
    keys: List<String>,
    data: EfficiencyData?,
    env: LayoutCardEnv,
    modifier: Modifier = Modifier
) {
    if (data == null) {
        WidePlaceholder("暂无可统计的行程之最，请先同步", modifier)
        return
    }
    val ex = data.extremes
    if (ex.items.isEmpty()) {
        WidePlaceholder("暂无可统计的行程之最，请先同步", modifier)
        return
    }
    val list = keys.mapNotNull { k -> ex.items.find { it.key == k } }
    if (list.isEmpty()) {
        WidePlaceholder("暂无该类数据", modifier)
        return
    }
    val c = LocalMicarColors.current
    val groupTitle = title.substringAfter("·").trim()
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(groupTitle, style = MaterialTheme.typography.labelMedium, color = c.muted)
        list.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { item ->
                    ExtremeCard(
                        item = item,
                        privacyMode = env.privacyMode,
                        onClick = { env.onOpenTrip(item.tripId, item.date) },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ExtremeCard(item: ExtremeItem, privacyMode: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalMicarColors.current
    val from = if (privacyMode) PrivacyMask.address(item.from) else item.from
    val to = if (privacyMode) PrivacyMask.address(item.to) else item.to
    val valueText = if (item.textValue != null) {
        item.textValue
    } else {
        fmtNum(item.numericValue, item.digits)
    }
    MicarCard(modifier = modifier.heightIn(min = 104.dp), padding = 12.dp, onClick = onClick) {
        Text(item.label, style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(3.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                valueText,
                style = MaterialTheme.typography.titleLarge,
                color = c.data,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (item.unit.isNotBlank()) {
                Spacer(Modifier.height(1.dp))
                Text(
                    " ${item.unit}",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted,
                    maxLines = 1
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(item.date, style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(
            "${from.ifBlank { "—" }} → ${to.ifBlank { "—" }}",
            style = MaterialTheme.typography.labelSmall,
            color = c.muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MonthCard(m: MonthStats) {
    val c = LocalMicarColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(c.surface2)
            .padding(12.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(modifier = Modifier.weight(1f)) {
                Text("月度统计", style = MaterialTheme.typography.bodySmall, color = c.muted)
                Text(
                    TimeUtil.monthLabel(m.month),
                    style = MaterialTheme.typography.titleMedium,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(1.dp))
            Text(
                "${fmtNum(m.monthMileage, 1)} km",
                style = MaterialTheme.typography.titleLarge,
                color = c.data,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MonthStatCard("活跃天数", fmtNum(m.availDays, 0), "天", Modifier.weight(1f).fillMaxHeight())
                MonthStatCard("总耗电", fmtNum(m.totalEnergyConsumption, 1), "kWh", Modifier.weight(1f).fillMaxHeight())
                MonthStatCard("单次最远", fmtNum(m.maxTripMileage, 1), "km", Modifier.weight(1f).fillMaxHeight())
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MonthStatCard("平均能耗", fmtNum(m.avgEnergyConsumption, 1), "kWh/100km", Modifier.weight(1f).fillMaxHeight(), stackUnit = true)
                MonthStatCard("最佳能耗", fmtNum(m.bestEnergyConsumption, 1), "kWh/100km", Modifier.weight(1f).fillMaxHeight(), stackUnit = true)
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** 月度指标小卡片：严格三列网格内居中显示，长单位（kWh/100km）换行保证数值完整 */
@Composable
private fun MonthStatCard(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    stackUnit: Boolean = false
) {
    val c = LocalMicarColors.current
    Column(
        modifier = modifier
            .clip(PanelShape)
            .background(c.surface2)
            .heightIn(min = 58.dp)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = c.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(3.dp))
        if (stackUnit) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = c.data,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = unit,
                style = MaterialTheme.typography.labelSmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    color = c.data,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (unit.isNotBlank()) {
                    Spacer(Modifier.width(2.dp))
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.labelSmall,
                        color = c.muted,
                        maxLines = 1,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun WidePlaceholder(text: String, modifier: Modifier = Modifier) {
    val c = LocalMicarColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(c.surface2)
            .padding(vertical = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}
