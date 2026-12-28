package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.EfficiencyData
import com.ldstudio.micarassistant.domain.ExtremeItem
import com.ldstudio.micarassistant.domain.ExtremeResult
import com.ldstudio.micarassistant.domain.MonthStats
import com.ldstudio.micarassistant.domain.PrivacyMask
import com.ldstudio.micarassistant.ui.components.BarChart
import com.ldstudio.micarassistant.ui.components.EmptyBox
import com.ldstudio.micarassistant.ui.components.ErrorBanner
import com.ldstudio.micarassistant.ui.components.ListCard
import com.ldstudio.micarassistant.ui.components.ListMaxHeight
import com.ldstudio.micarassistant.ui.components.LoadingBox
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.PanelShape
import com.ldstudio.micarassistant.ui.components.SegmentItem
import com.ldstudio.micarassistant.ui.components.SegmentedTabs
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
    var subTab by rememberSaveable { mutableStateOf(0) }
    Column(modifier = Modifier.fillMaxSize()) {
        if (!state.globalError.isNullOrBlank()) {
            ErrorBanner(
                state.globalError,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
        SegmentedTabs(
            tabs = listOf(
                SegmentItem("月度统计", Icons.Outlined.BarChart),
                SegmentItem("行程之最", Icons.Outlined.EmojiEvents)
            ),
            selected = subTab,
            onSelect = { subTab = it },
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
        )
        if (subTab == 0) {
            MonthlyStatsTab(data)
        } else {
            ExtremesTab(data, privacyMode = state.settings.privacyMode, onOpenTrip = onOpenTrip)
        }
    }
}

@Composable
private fun MonthlyStatsTab(data: EfficiencyData) {
    val monthsAsc = data.months.sortedBy { it.month }
    val bars = monthsAsc.map { m ->
        val label = if (m.month.length >= 6) "${m.month.substring(2, 4)}/${m.month.substring(4, 6)}" else m.month
        label to (m.monthMileage ?: 0.0)
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
            val monthsDesc = monthsAsc.sortedByDescending { it.month }
            item {
                ListCard(
                    title = "月度统计列表",
                    meta = "共 ${monthsDesc.size} 个月" + if (monthsDesc.size > 3) "，上下滑动查看" else ""
                ) {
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
        item {
            NoteText("接口保留约 14 个月；更早可导入网页版备份查看。")
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun ExtremesTab(data: EfficiencyData, privacyMode: Boolean, onOpenTrip: (String, String) -> Unit) {
    val ex = data.extremes
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (ex.items.isEmpty()) {
            item { EmptyBox("暂无可统计的行程之最，请先同步") }
        } else {
            item {
                MicarCard(modifier = Modifier.fillMaxWidth()) {
                    SectionTitle("行程之最", meta = "基于 ${ex.total} 条行程详情")
                    Spacer(Modifier.height(4.dp))
                    NoteText("仅统计 ${fmtNum(ex.speedMinKm, 0)} km 以上行程，避免 GPS 跳变")
                    Spacer(Modifier.height(10.dp))
                    ExtremeGroup("里程与时长", listOf("longest", "shortest", "longestTime", "shortestTime"), ex, privacyMode, onOpenTrip)
                    Spacer(Modifier.height(10.dp))
                    ExtremeGroup("出发与抵达", listOf("earliestStart", "latestStart", "earliestEnd", "latestEnd"), ex, privacyMode, onOpenTrip)
                    Spacer(Modifier.height(10.dp))
                    ExtremeGroup("速度与能耗", listOf("topSpeed", "fastestAvg", "maxEnergy", "minEnergy", "bestEfficiency", "worstEfficiency"), ex, privacyMode, onOpenTrip)
                    Spacer(Modifier.height(10.dp))
                    ExtremeGroup("驾驶评分", listOf("bestSafety", "bestEcoScore", "bestSmart"), ex, privacyMode, onOpenTrip)
                }
            }
            item {
                NoteText("点击卡片跳转对应行程并定位当天")
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun ExtremeGroup(
    title: String,
    keys: List<String>,
    ex: ExtremeResult,
    privacyMode: Boolean,
    onOpenTrip: (String, String) -> Unit
) {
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
                        privacyMode = privacyMode,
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
        Text(
            item.date,
            style = MaterialTheme.typography.labelSmall,
            color = c.muted,
            maxLines = 1
        )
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
                MonthStatCard(
                    label = "活跃天数",
                    value = fmtNum(m.availDays, 0),
                    unit = "天",
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                MonthStatCard(
                    label = "总耗电",
                    value = fmtNum(m.totalEnergyConsumption, 1),
                    unit = "kWh",
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                MonthStatCard(
                    label = "单次最远",
                    value = fmtNum(m.maxTripMileage, 1),
                    unit = "km",
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MonthStatCard(
                    label = "平均能耗",
                    value = fmtNum(m.avgEnergyConsumption, 1),
                    unit = "kWh/100km",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    stackUnit = true
                )
                MonthStatCard(
                    label = "最佳能耗",
                    value = fmtNum(m.bestEnergyConsumption, 1),
                    unit = "kWh/100km",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    stackUnit = true
                )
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
