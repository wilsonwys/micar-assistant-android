package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.ChargeRecord
import com.ldstudio.micarassistant.domain.ChargingData
import com.ldstudio.micarassistant.ui.components.BarChart
import com.ldstudio.micarassistant.ui.components.EmptyBox
import com.ldstudio.micarassistant.ui.components.ErrorBanner
import com.ldstudio.micarassistant.ui.components.FilterChipButton
import com.ldstudio.micarassistant.ui.components.KpiItem
import com.ldstudio.micarassistant.ui.components.KpiSection
import com.ldstudio.micarassistant.ui.components.ListCard
import com.ldstudio.micarassistant.ui.components.ListMaxHeight
import com.ldstudio.micarassistant.ui.components.LoadingBox
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.Pill
import com.ldstudio.micarassistant.ui.components.SectionTitle
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors

@Composable
fun ChargingScreen(state: AppUiState, vm: MainViewModel) {
    LaunchedEffect(Unit) { vm.ensureCharging() }
    val c = LocalMicarColors.current
    val data = state.charging
    if (data == null) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!state.globalError.isNullOrBlank()) ErrorBanner(state.globalError)
            if (state.chargingLoading) LoadingBox("正在读取充电记录…") else EmptyBox("暂无充电记录，请先同步")
        }
        return
    }
    ChargingContent(state = state, data = data)
}

@Composable
private fun ChargingContent(state: AppUiState, data: ChargingData) {
    val c = LocalMicarColors.current
    var filter by rememberSaveable { mutableStateOf("all") }
    val shown = remember(data, filter) {
        data.records.filter { x ->
            when (filter) {
                "DC" -> x.isDc
                "AC" -> !x.isDc
                else -> true
            }
        }
    }
    val totalEnergy = shown.sumOf { it.energy }
    val totalDuration = shown.sumOf { it.durationSec }
    val batteryEnergy = shown.sumOf { it.batteryEnergy }
    val dcCount = shown.count { it.isDc }
    val byMonth = remember(shown) {
        val m = LinkedHashMap<String, Double>()
        for (r in shown) {
            val key = r.date.take(7)
            if (key.length == 7) m[key] = (m[key] ?: 0.0) + r.energy
        }
        m.entries.sortedBy { it.key }.map { (k, v) ->
            val label = if (k.length >= 7) "${k.substring(2, 4)}/${k.substring(5, 7)}" else k
            label to v
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!state.globalError.isNullOrBlank()) {
            item { ErrorBanner(state.globalError) }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChipButton("全部记录", filter == "all", { filter = "all" })
                FilterChipButton("快充", filter == "DC", { filter = "DC" })
                FilterChipButton("慢充", filter == "AC", { filter = "AC" })
            }
        }
        item {
            KpiSection(
                title = "充电统计",
                meta = "随筛选更新",
                items = listOf(
                    KpiItem("充电次数", shown.size.toString(), "快充 $dcCount 次 · 慢充 ${shown.size - dcCount} 次", "次"),
                    KpiItem("总充电电量", fmtNum(totalEnergy, 1), "所选记录合计", "kWh", dataAccent = true),
                    KpiItem("累计充电时长", fmtNum(totalDuration / 3600.0, 1), "按充电时长汇总", "小时"),
                    KpiItem("入电池电量", fmtNum(batteryEnergy, 1), "充入电池合计", "kWh")
                )
            )
        }
        item {
            MicarCard(modifier = Modifier.fillMaxWidth()) {
                SectionTitle("月度充电电量（kWh）")
                Spacer(Modifier.height(8.dp))
                BarChart(items = byMonth, unit = " kWh")
            }
        }
        item {
            ListCard(
                title = "充电记录",
                meta = if (shown.isEmpty()) null else "共 ${shown.size} 条" + if (shown.size > 4) "，上下滑动查看" else ""
            ) {
                if (shown.isEmpty()) {
                    NoteText("暂无充电记录，请先同步")
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = ListMaxHeight),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(shown, key = { it.chargeId.ifBlank { "${it.startTime}_${it.energy}" } }) { rec ->
                            ChargeCard(rec)
                        }
                    }
                }
            }
        }
        item {
            NoteText("充电记录由小米接口返回，实测仅保留约 5 个月；更早记录可在导入网页版备份后查看。")
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun ChargeCard(x: ChargeRecord) {
    val c = LocalMicarColors.current
    MicarCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = TimeUtil.formatDay(TimeUtil.dayKey(x.startTime).ifBlank { x.date }),
                    style = MaterialTheme.typography.titleMedium,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val end = x.endTime
                Text(
                    text = "${TimeUtil.hourMinute(x.startTime?.toString())}" +
                        if (end != null) " - ${TimeUtil.hourMinute(end.toString())}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                    maxLines = 1
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${fmtNum(x.energy, 1)} kWh",
                style = MaterialTheme.typography.titleLarge,
                color = c.data,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (x.isDc) {
                Pill("快充", c.data, c.dataSoft)
            } else {
                Pill("慢充", c.text2, c.surface2)
            }
            Text(
                "入电池 ${fmtNum(x.batteryEnergy, 1)} kWh",
                style = MaterialTheme.typography.bodySmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("时长 ${fmtChargeDuration(x.durationSec)}", style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1)
            Spacer(Modifier.width(8.dp))
            Text(
                "充电效率 ${x.efficiencyPercent?.let { fmtNum(it, 0) + "%" } ?: "—"}",
                style = MaterialTheme.typography.bodySmall,
                color = c.muted,
                maxLines = 1
            )
        }
    }
}
