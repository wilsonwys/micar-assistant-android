package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.EfficiencyData
import com.ldstudio.micarassistant.domain.ExtremeItem
import com.ldstudio.micarassistant.domain.ExtremeResult
import com.ldstudio.micarassistant.domain.MonthStats
import com.ldstudio.micarassistant.ui.components.BarChart
import com.ldstudio.micarassistant.ui.components.EmptyBox
import com.ldstudio.micarassistant.ui.components.ErrorBanner
import com.ldstudio.micarassistant.ui.components.InfoGrid
import com.ldstudio.micarassistant.ui.components.InfoItem
import com.ldstudio.micarassistant.ui.components.InfoTone
import com.ldstudio.micarassistant.ui.components.LoadingBox
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.SectionTitle
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors

@Composable
fun EfficiencyScreen(state: AppUiState, vm: MainViewModel, onOpenTrip: (String, String) -> Unit) {
    LaunchedEffect(Unit) { vm.ensureEfficiency() }
    val data = state.efficiency
    if (data == null) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!state.globalError.isNullOrBlank()) ErrorBanner(state.globalError)
            if (state.efficiencyLoading) LoadingBox("正在计算行程之最…") else EmptyBox("暂无能效数据，请先同步")
        }
        return
    }
    EfficiencyContent(state = state, data = data, onOpenTrip = onOpenTrip)
}

@Composable
private fun EfficiencyContent(state: AppUiState, data: EfficiencyData, onOpenTrip: (String, String) -> Unit) {
    val c = LocalMicarColors.current
    val ex = data.extremes
    val monthsAsc = data.months.sortedBy { it.month }
    val bars = monthsAsc.map { m ->
        val label = if (m.month.length >= 6) "${m.month.substring(2, 4)}/${m.month.substring(4, 6)}" else m.month
        label to (m.monthMileage ?: 0.0)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!state.globalError.isNullOrBlank()) {
            item { ErrorBanner(state.globalError) }
        }
        if (ex.items.isNotEmpty()) {
            item {
                MicarCard(modifier = Modifier.fillMaxWidth()) {
                    SectionTitle("行程之最")
                    Spacer(Modifier.height(4.dp))
                    NoteText("基于已入库 ${ex.total} 条行程详情计算；最高速度仅统计 ${fmtNum(ex.speedMinKm, 0)} km 以上行程，避免短途 GPS 跳变。点击卡片可查看对应行程。")
                    Spacer(Modifier.height(10.dp))
                    ExtremeGroup("里程与时长", listOf("longest", "shortest", "longestTime", "shortestTime"), ex, onOpenTrip)
                    Spacer(Modifier.height(10.dp))
                    ExtremeGroup("出发与抵达", listOf("earliestStart", "latestStart", "earliestEnd", "latestEnd"), ex, onOpenTrip)
                    Spacer(Modifier.height(10.dp))
                    ExtremeGroup("速度与能耗", listOf("topSpeed", "fastestAvg", "maxEnergy", "minEnergy", "bestEfficiency", "worstEfficiency"), ex, onOpenTrip)
                    Spacer(Modifier.height(10.dp))
                    ExtremeGroup("驾驶评分", listOf("bestSafety", "bestEcoScore", "bestSmart"), ex, onOpenTrip)
                }
            }
        }
        item {
            MicarCard(modifier = Modifier.fillMaxWidth()) {
                SectionTitle("月度里程趋势（km）")
                Spacer(Modifier.height(8.dp))
                BarChart(items = bars, unit = " km")
            }
        }
        if (monthsAsc.isEmpty()) {
            item { EmptyBox("暂无月度统计，请先同步") }
        } else {
            items(monthsAsc.sortedByDescending { it.month }, key = { it.month }) { m ->
                MonthCard(m)
            }
        }
        item {
            NoteText("月度统计由小米接口保留约 14 个月；更早月份可在导入网页版备份后查看。")
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun ExtremeGroup(title: String, keys: List<String>, ex: ExtremeResult, onOpenTrip: (String, String) -> Unit) {
    val list = keys.mapNotNull { k -> ex.items.find { it.key == k } }
    if (list.isEmpty()) return
    val c = LocalMicarColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = c.muted)
        list.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { item ->
                    ExtremeCard(
                        item = item,
                        onClick = { onOpenTrip(item.tripId, item.date) },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ExtremeCard(item: ExtremeItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalMicarColors.current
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
        Text(
            item.date,
            style = MaterialTheme.typography.labelSmall,
            color = c.muted,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            "${item.from.ifBlank { "—" }} → ${item.to.ifBlank { "—" }}",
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
    MicarCard(modifier = Modifier.fillMaxWidth()) {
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
        InfoGrid(
            listOf(
                InfoItem("活跃天数", fmtNum(m.availDays, 0), unit = "天", tone = InfoTone.Data),
                InfoItem("平均能耗", fmtNum(m.avgEnergyConsumption, 1), unit = "kWh/100km", tone = InfoTone.Data),
                InfoItem("最佳能耗", fmtNum(m.bestEnergyConsumption, 1), unit = "kWh/100km", tone = InfoTone.Data),
                InfoItem("总耗电", fmtNum(m.totalEnergyConsumption, 1), unit = "kWh", tone = InfoTone.Data),
                InfoItem("单次最远", fmtNum(m.maxTripMileage, 1), unit = "km", tone = InfoTone.Data)
            )
        )
    }
}
