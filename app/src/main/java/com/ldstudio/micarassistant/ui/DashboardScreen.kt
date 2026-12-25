package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.core.SyncPhases
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.DashboardData
import com.ldstudio.micarassistant.ui.components.BarChart
import com.ldstudio.micarassistant.ui.components.EmptyBox
import com.ldstudio.micarassistant.ui.components.ErrorBanner
import com.ldstudio.micarassistant.ui.components.InfoGrid
import com.ldstudio.micarassistant.ui.components.InfoItem
import com.ldstudio.micarassistant.ui.components.KpiGrid
import com.ldstudio.micarassistant.ui.components.KpiItem
import com.ldstudio.micarassistant.ui.components.LoadingBox
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.MileageChart
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.SectionTitle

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
            ErrorBanner(state.globalError, onRetry = { vm.syncNow() })
        }
        if (data == null) {
            if (state.dashboardLoading) LoadingBox("正在读取本地数据…") else EmptyBox("暂无数据，点击右上角同步按钮开始同步")
            return@Column
        }
        DashboardContent(data = data, state = state)
    }
}

@Composable
private fun DashboardContent(data: DashboardData, state: AppUiState) {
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

    val kpis = listOf(
        KpiItem("剩余电量", if (st.batteryLevel != null) fmtNum(st.batteryLevel, 0) else "—", "实时车况", "%"),
        KpiItem("动态续航", if (st.remainingRange != null) fmtNum(st.remainingRange, 0) else "—", "预估可行驶里程", "km"),
        KpiItem(
            "累计里程",
            if (totalMileage != null) fmtNum(totalMileage, 0) else "—",
            if (sum.carBindDays != null) "绑定 ${fmtNum(sum.carBindDays, 0)} 天" else "当前总里程",
            "km"
        ),
        KpiItem(
            "平均电耗",
            if (sum.avgEnergyConsumption != null) fmtNum(sum.avgEnergyConsumption, 1) else "—",
            buildList {
                if (sum.energyTitle.isNotBlank()) add(sum.energyTitle)
                if (sum.energyRank.isNotBlank()) add("排名 ${sum.energyRank}")
            }.joinToString("\n"),
            "kWh/100km",
            dataAccent = true
        ),
        KpiItem("充电次数", data.charges.size.toString(), "累计 ${fmtNum(chargeEnergy, 1)} kWh", "次"),
        KpiItem("近期行程", data.trips.size.toString(), latestTrip?.let { fmtShortDateTime(it.tripStartTime) } ?: "按活跃日逐日补拉", "条")
    )
    KpiGrid(items = kpis)

    // 累计里程曲线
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
                append("。按住或左右滑动曲线可查看每日累计。")
            }
        } else "同步月度统计后即可生成累计里程曲线。"
        NoteText(note)
    }

    // 月度里程趋势
    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle("月度里程趋势（km）")
        Spacer(Modifier.height(6.dp))
        val bars = data.months.map { m ->
            val label = if (m.month.length >= 6) "${m.month.substring(2, 4)}/${m.month.substring(4, 6)}" else m.month
            label to (m.monthMileage ?: 0.0)
        }
        BarChart(items = bars, unit = " km")
    }

    // 车辆与同步
    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle("车辆与同步")
        Spacer(Modifier.height(8.dp))
        val noaText = if (sum.adMileagePercent.isNotBlank()) {
            val p = if (sum.adMileagePercent.endsWith("%")) sum.adMileagePercent else "${sum.adMileagePercent}%"
            if (sum.adMileage != null) "$p\n${fmtNum(sum.adMileage, 0)} km" else p
        } else "—"
        val tempText: String = when {
            st.inTemp != null && st.targetTemp != null ->
                "${fmtNum(st.inTemp, 0)}°C\n设定 ${fmtNum(st.targetTemp, 0)}°C"
            st.inTemp != null -> "${fmtNum(st.inTemp, 0)}°C"
            else -> "—"
        }
        val carModel = data.vehicle?.carModel?.ifBlank { "—" } ?: "—"
        val carPlate = data.vehicle?.carPlate?.ifBlank { "—" } ?: "—"
        InfoGrid(
            listOf(
                InfoItem("车辆", data.vehicle?.let { v -> v.carName.ifBlank { v.carModel } }?.ifBlank { "未绑定" } ?: "未绑定"),
                InfoItem("车型与车牌", "$carModel\n$carPlate", maxLines = 2),
                InfoItem("智驾占比", noaText, maxLines = 2),
                InfoItem("座舱温度", tempText, maxLines = 2),
                InfoItem("同步状态", SyncPhases.label(data.cursor.phase)),
                InfoItem("最后同步", TimeUtil.formatSync(data.cursor.lastOk ?: data.cursor.lastRun)),
                InfoItem("停车位", data.parking.ifBlank { "—" }),
                InfoItem("原始记录", "${data.counts.sumOf { it.second }} 条")
            )
        )
        if (!data.cursor.lastError.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            ErrorBanner("同步异常：${data.cursor.lastError}")
        }
    }

    // 今日简报
    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle("今日行车简报")
        Spacer(Modifier.height(8.dp))
        InfoGrid(
            listOf(
                InfoItem("今日行程", "$todayTrips 次"),
                InfoItem("近 30 天行程", "${trips30.size} 次"),
                InfoItem("近 30 天里程", "${fmtNum(km30, 1)} km"),
                InfoItem("最近充电", latestCharge?.let { fmtShortDateTime(it.startTime) } ?: "—")
            )
        )
    }

    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle("最近行程与充电")
        Spacer(Modifier.height(8.dp))
        InfoGrid(
            listOf(
                InfoItem("最近行程", latestTrip?.let { fmtShortDateTime(it.tripStartTime) } ?: "—"),
                InfoItem("最近行程里程", latestTrip?.let { "${fmtNum(it.km, 1)} km" } ?: "—"),
                InfoItem("最近行程用时", latestTrip?.let { fmtDurationMinutes(it.durationMs) } ?: "—"),
                InfoItem("最近充电电量", latestCharge?.let { "${fmtNum(it.energy, 1)} kWh" } ?: "—")
            )
        )
    }
}
