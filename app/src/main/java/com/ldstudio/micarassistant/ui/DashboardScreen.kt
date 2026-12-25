package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.core.SyncPhases
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.DashboardData
import com.ldstudio.micarassistant.ui.components.BarChart
import com.ldstudio.micarassistant.ui.components.EmptyBox
import com.ldstudio.micarassistant.ui.components.ErrorBanner
import com.ldstudio.micarassistant.ui.components.InfoGrid
import com.ldstudio.micarassistant.ui.components.InfoItem
import com.ldstudio.micarassistant.ui.components.InfoTone
import com.ldstudio.micarassistant.ui.components.KpiGrid
import com.ldstudio.micarassistant.ui.components.KpiItem
import com.ldstudio.micarassistant.ui.components.LoadingBox
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.MileageChart
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.SectionTitle
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors

@Composable
fun DashboardScreen(state: AppUiState, vm: MainViewModel, onOpenSettings: () -> Unit) {
    LaunchedEffect(Unit) { vm.ensureDashboard() }
    val data = state.dashboard

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!state.bound) {
            ErrorBanner(
                message = "当前未登录，仅可查看本地历史数据；重新扫码后可继续同步新数据。",
                onRetry = onOpenSettings,
                actionText = "去设置"
            )
        }
        if (!state.globalError.isNullOrBlank()) {
            ErrorBanner(state.globalError)
        }
        if (data == null) {
            if (state.dashboardLoading) LoadingBox("正在读取本地数据…") else EmptyBox("暂无数据，点击右上角刷新按钮开始同步")
            return@Column
        }
        DashboardContent(data = data, state = state)
    }
}

@Composable
private fun DashboardContent(data: DashboardData, state: AppUiState) {
    val c = LocalMicarColors.current
    val st = data.status
    val sum = data.summary
    val totalMileage = st.totalMileage ?: sum.totalMileage
    val chargeEnergy = data.charges.sumOf { it.energy }
    val latestTrip = data.trips.firstOrNull()
    val latestCharge = data.charges.firstOrNull()
    val todayStart = TimeUtil.parseTime(TimeUtil.todayCst() + " 00:00:00") ?: 0L
    val now = System.currentTimeMillis()
    val since30 = now - 30L * 86400000L
    val trips30 = data.trips.filter { (it.tripStartTime ?: 0L) > since30 }
    val km30 = trips30.sumOf { it.km }
    val todayTrips = data.trips.count { (it.tripStartTime ?: 0L) > todayStart }
    val bindDays = sum.carBindDays?.takeIf { it > 0 }
    val dailyKm = if (totalMileage != null && bindDays != null) totalMileage / bindDays else null

    // 核心量化指标统一使用强调色（KpiItem.dataAccent 默认 true）；副标题一行展示
    val kpis = listOf(
        KpiItem("剩余电量", if (st.batteryLevel != null) fmtNum(st.batteryLevel, 0) else "—", "实时车况", "%"),
        KpiItem("动态续航", if (st.remainingRange != null) fmtNum(st.remainingRange, 0) else "—", "预估可行驶里程", "km"),
        KpiItem(
            "累计里程",
            if (totalMileage != null) fmtNum(totalMileage, 0) else "—",
            if (bindDays != null) "绑定 ${fmtNum(bindDays, 0)} 天" else "当前总里程",
            "km"
        ),
        KpiItem(
            "平均电耗",
            if (sum.avgEnergyConsumption != null) fmtNum(sum.avgEnergyConsumption, 1) else "—",
            buildList {
                if (sum.energyTitle.isNotBlank()) add(sum.energyTitle)
                if (sum.energyRank.isNotBlank()) add("排名 ${sum.energyRank}")
            }.joinToString(" · "),
            "kWh/100km"
        ),
        KpiItem("充电次数", data.charges.size.toString(), "累计 ${fmtNum(chargeEnergy, 1)} kWh", "次"),
        KpiItem("近期行程", data.trips.size.toString(), latestTrip?.let { fmtShortDateTime(it.tripStartTime) } ?: "按活跃日逐日补拉", "条")
    )
    KpiGrid(items = kpis)

    // 驾驶方式：辅助驾驶 vs 人驾里程与占比（来自 data_page.noaStat）
    val adKm = sum.adMileage?.takeIf { it > 0 }
    val adPct = sum.adMileagePercent.trim().trimEnd('%').toDoubleOrNull()
    val manualKm = if (adKm != null && totalMileage != null && totalMileage >= adKm) totalMileage - adKm else null
    val adRatio = adPct ?: if (adKm != null && totalMileage != null && totalMileage > 0) adKm / totalMileage * 100.0 else null
    val manualRatio = adRatio?.let { (100.0 - it).coerceIn(0.0, 100.0) }
    if (adKm != null || adRatio != null) {
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("驾驶方式", meta = if (bindDays != null) "绑定 ${fmtNum(bindDays, 0)} 天" else null)
            Spacer(Modifier.height(8.dp))
            InfoGrid(
                listOf(
                    InfoItem(
                        "辅助驾驶",
                        if (adRatio != null) "${fmtNum(adRatio, 0)}%" else "—",
                        unit = adKm?.let { "${fmtNum(it, 0)} km" } ?: "",
                        tone = InfoTone.Data
                    ),
                    InfoItem(
                        "人驾驾驶",
                        if (manualRatio != null) "${fmtNum(manualRatio, 0)}%" else "—",
                        unit = manualKm?.let { "${fmtNum(it, 0)} km" } ?: "",
                        tone = InfoTone.Data
                    )
                )
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "辅助驾驶 ${if (adRatio != null) "${fmtNum(adRatio, 0)}%" else "—"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.text2
                )
                Text(
                    "人驾驾驶 ${if (manualRatio != null) "${fmtNum(manualRatio, 0)}%" else "—"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.text2
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(c.surface3)
            ) {
                if (adRatio != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(adRatio.coerceIn(0.0, 100.0).toFloat() / 100f)
                            .height(8.dp)
                            .background(c.data)
                    )
                }
            }
        }
    }

    // 车辆与同步：绑定天数、日均里程及同步概况
    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle("车辆与同步")
        Spacer(Modifier.height(8.dp))
        val carModel = data.vehicle?.carModel?.ifBlank { "—" } ?: "—"
        val carPlate = data.vehicle?.carPlate?.ifBlank { "—" } ?: "—"
        InfoGrid(
            listOf(
                InfoItem("车辆", data.vehicle?.let { v -> v.carName.ifBlank { v.carModel } }?.ifBlank { "未绑定" } ?: "未绑定"),
                InfoItem("车型与车牌", "$carModel\n$carPlate", maxLines = 2),
                InfoItem("绑定天数", bindDays?.let { fmtNum(it, 0) } ?: "—", unit = "天", tone = InfoTone.Data),
                InfoItem("日均里程", dailyKm?.let { fmtNum(it, 1) } ?: "—", unit = "km", tone = InfoTone.Data),
                InfoItem("同步状态", SyncPhases.label(data.cursor.phase)),
                InfoItem("最后同步", TimeUtil.formatSync(data.cursor.lastOk ?: data.cursor.lastRun)),
                InfoItem("停车位", data.parking.ifBlank { "—" }),
                InfoItem("原始记录", "${data.counts.sumOf { it.second }} 条", tone = InfoTone.Data)
            )
        )
        if (!data.cursor.lastError.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            ErrorBanner("同步异常：${data.cursor.lastError}")
        }
    }

    // 行车速览：今日/近 30 天与最近行程充电
    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle("行车速览")
        Spacer(Modifier.height(8.dp))
        InfoGrid(
            listOf(
                InfoItem("今日行程", "$todayTrips 次", tone = InfoTone.Data),
                InfoItem("近 30 天行程", "${trips30.size} 次", tone = InfoTone.Data),
                InfoItem("近 30 天里程", fmtNum(km30, 1), unit = "km", tone = InfoTone.Data),
                InfoItem("最近充电", latestCharge?.let { fmtShortDateTime(it.startTime) } ?: "—"),
                InfoItem("最近行程", latestTrip?.let { fmtShortDateTime(it.tripStartTime) } ?: "—"),
                InfoItem("最近行程里程", latestTrip?.let { fmtNum(it.km, 1) } ?: "—", unit = "km", tone = InfoTone.Data),
                InfoItem("最近行程用时", latestTrip?.let { fmtDurationMinutes(it.durationMs) } ?: "—"),
                InfoItem("最近充电电量", latestCharge?.let { fmtNum(it.energy, 1) } ?: "—", unit = "kWh", tone = InfoTone.Data)
            )
        )
    }

    // 图表统一置于总览最下方
    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(
            text = "累计里程增长曲线",
            meta = data.mileage.statsThrough?.let { "统计至 $it" }
        )
        Spacer(Modifier.height(8.dp))
        MileageChart(data.mileage)
        Spacer(Modifier.height(6.dp))
        val points = data.mileage.points
        val note = if (points.isNotEmpty()) {
            val last = points.last().second
            val tail = data.mileage.tail
            buildString {
                append("按日累加月度统计的每日里程（${points.first().first} 至 ${data.mileage.statsThrough ?: points.last().first}）")
                if (tail != null && data.mileage.current != null) {
                    append("，累计 ${fmtNum(last, 0)} km；当月月报未生成，末段虚线按实时总里程 ${fmtNum(data.mileage.current, 0)} km 衔接（差额 ${fmtNum(data.mileage.current - last, 0)} km 为当月尚未汇总的里程）")
                }
                append("。双指缩放、左右拖动查看，点击或单指滑动查看每日累计。")
            }
        } else "同步月度统计后即可生成累计里程曲线。"
        NoteText(note)
    }

    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle("月度里程趋势（km）")
        Spacer(Modifier.height(8.dp))
        val bars = data.months.map { m ->
            val label = if (m.month.length >= 6) "${m.month.substring(2, 4)}/${m.month.substring(4, 6)}" else m.month
            label to (m.monthMileage ?: 0.0)
        }
        BarChart(items = bars, unit = " km")
    }
}
