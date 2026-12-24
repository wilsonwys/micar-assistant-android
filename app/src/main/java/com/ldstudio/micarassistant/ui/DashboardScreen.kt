package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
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
import com.ldstudio.micarassistant.ui.components.InfoCard
import com.ldstudio.micarassistant.ui.components.InfoGrid
import com.ldstudio.micarassistant.ui.components.InfoTone
import com.ldstudio.micarassistant.ui.components.KpiCard
import com.ldstudio.micarassistant.ui.components.LoadingBox
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.MileageChart
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.PrimaryButton
import com.ldstudio.micarassistant.ui.components.SecondaryButton
import com.ldstudio.micarassistant.ui.components.SectionTitle
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import java.util.Locale

@Composable
fun DashboardScreen(
    state: AppUiState,
    vm: MainViewModel,
    onOpenSettings: () -> Unit,
    onOpenStatus: () -> Unit,
    onOpenTrips: () -> Unit
) {
    LaunchedEffect(Unit) { vm.ensureDashboard() }
    val c = LocalMicarColors.current
    val data = state.dashboard

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!state.globalError.isNullOrBlank()) {
            ErrorBanner(state.globalError, onRetry = { vm.syncNow() })
        }
        if (data == null) {
            if (state.dashboardLoading) LoadingBox("正在读取本地数据…") else EmptyBox("暂无数据，点击右上角同步按钮开始同步")
            return@Column
        }
        DashboardContent(data = data, state = state, vm = vm, onOpenSettings = onOpenSettings, onOpenStatus = onOpenStatus, onOpenTrips = onOpenTrips)
    }
}

@Composable
private fun DashboardContent(
    data: DashboardData,
    state: AppUiState,
    vm: MainViewModel,
    onOpenSettings: () -> Unit,
    onOpenStatus: () -> Unit,
    onOpenTrips: () -> Unit
) {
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

    val kpis = listOf(
        Triple("剩余电量", if (st.batteryLevel != null) fmtNum(st.batteryLevel, 0) else "—", "实时车况") to "%",
        Triple("动态续航", if (st.remainingRange != null) fmtNum(st.remainingRange, 0) else "—", "预估可行驶里程") to "km",
        Triple(
            "累计里程",
            if (totalMileage != null) fmtNum(totalMileage, 0) else "—",
            if (sum.carBindDays != null) "绑定 ${fmtNum(sum.carBindDays, 0)} 天" else "当前总里程"
        ) to "km",
        Triple(
            "平均电耗",
            if (sum.avgEnergyConsumption != null) fmtNum(sum.avgEnergyConsumption, 1) else "—",
            if (sum.energyTitle.isNotBlank() || sum.energyRank.isNotBlank()) {
                listOf(sum.energyTitle, if (sum.energyRank.isNotBlank()) "排名 ${sum.energyRank}" else "").filter { it.isNotBlank() }.joinToString(" · ")
            } else ""
        ) to "kWh/100km",
        Triple("充电次数", data.charges.size.toString(), "累计 ${fmtNum(chargeEnergy, 1)} kWh") to "次",
        Triple("近期行程", data.trips.size.toString(), latestTrip?.let { TimeUtil.formatDateTime(it.tripStartTime) } ?: "按活跃日逐日补拉") to "条"
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        kpis.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (item, unit) ->
                    KpiCard(
                        label = item.first,
                        value = item.second,
                        unit = unit,
                        sub = item.third,
                        modifier = Modifier.weight(1f),
                        dataAccent = item.first == "平均电耗"
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }

    // 操作按钮
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        PrimaryButton(
            text = if (state.syncState.running) "同步中…" else "立即同步",
            onClick = { vm.syncNow() },
            enabled = !state.syncState.running,
            icon = Icons.Outlined.Sync,
            modifier = Modifier.weight(1f)
        )
        SecondaryButton(
            text = "设置",
            onClick = onOpenSettings,
            icon = Icons.Outlined.Settings,
            modifier = Modifier.weight(1f)
        )
    }

    // 累计里程曲线
    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(
            text = "累计里程增长曲线",
            meta = buildString {
                data.mileage.current?.let { append("当前 ${fmtNum(it, 0)} km") }
                data.mileage.statsThrough?.let {
                    if (isNotEmpty()) append(" · ")
                    append("统计至 $it")
                }
            }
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
                append("。")
            }
        } else "同步月度统计后即可生成累计里程曲线。"
        NoteText(note)
    }

    // 近 12 个月里程
    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle("近 12 个月里程（km）")
        Spacer(Modifier.height(6.dp))
        val bars = data.months.takeLast(12).map { m ->
            val label = if (m.month.length >= 6) "${m.month.substring(2, 4)}/${m.month.substring(4, 6)}" else m.month
            label to (m.monthMileage ?: 0.0)
        }
        BarChart(items = bars, unit = " km", maxBars = 12)
    }

    // 车辆与同步
    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle("车辆与同步")
        Spacer(Modifier.height(8.dp))
        val noaText = if (sum.adMileagePercent.isNotBlank()) {
            val p = if (sum.adMileagePercent.endsWith("%")) sum.adMileagePercent else "${sum.adMileagePercent}%"
            if (sum.adMileage != null) "$p（${fmtNum(sum.adMileage, 0)} km）" else p
        } else "—"
        val tempText = if (st.inTemp != null) {
            buildString {
                append("${fmtNum(st.inTemp, 0)}°C")
                if (st.targetTemp != null) append(" · 设定 ${fmtNum(st.targetTemp, 0)}°C")
            }
        } else "—"
        InfoGrid(
            listOf(
                "车辆" to (data.vehicle?.let { v -> v.carName.ifBlank { v.carModel } }?.ifBlank { "未绑定" } ?: "未绑定"),
                "车型 / 车牌" to "${data.vehicle?.carModel?.ifBlank { "—" } ?: "—"} · ${data.vehicle?.carPlate?.ifBlank { "—" } ?: "—"}",
                "智驾占比" to noaText,
                "座舱温度" to tempText,
                "同步状态" to SyncPhases.label(data.cursor.phase),
                "最后同步" to TimeUtil.formatSync(data.cursor.lastOk ?: data.cursor.lastRun),
                "停车位" to data.parking.ifBlank { "—" },
                "原始记录" to "${data.counts.sumOf { it.second }} 条"
            )
        )
        if (!data.cursor.lastError.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            ErrorBanner("同步异常：${data.cursor.lastError}")
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton(text = "查看车况", onClick = onOpenStatus, modifier = Modifier.weight(1f))
            SecondaryButton(text = "查看行程", onClick = onOpenTrips, modifier = Modifier.weight(1f))
        }
    }

    // 今日简报 / 最近
    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle("今日行车简报")
        Spacer(Modifier.height(8.dp))
        InfoGrid(
            listOf(
                "今日行程" to "$todayTrips 次",
                "近 30 天行程" to "${trips30.size} 次",
                "近 30 天里程" to "${fmtNum(km30, 1)} km",
                "最近充电" to (latestCharge?.let { TimeUtil.formatDateTime(it.startTime) } ?: "—")
            )
        )
    }

    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle("最近一次行程 / 充电")
        Spacer(Modifier.height(8.dp))
        InfoGrid(
            listOf(
                "最近行程" to (latestTrip?.let { TimeUtil.formatDateTime(it.tripStartTime) } ?: "—"),
                "最近行程里程" to (latestTrip?.let { "${fmtNum(it.km, 1)} km" } ?: "—"),
                "最近行程用时" to (latestTrip?.let { fmtDurationMinutes(it.durationMs) } ?: "—"),
                "最近充电电量" to (latestCharge?.let { "${fmtNum(it.energy, 1)} kWh" } ?: "—")
            )
        )
    }
}
