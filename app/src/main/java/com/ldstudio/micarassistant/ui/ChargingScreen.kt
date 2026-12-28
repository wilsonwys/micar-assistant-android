package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.ChargeCost
import com.ldstudio.micarassistant.domain.ChargeCostCalculator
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
fun ChargingScreen(state: AppUiState, vm: MainViewModel, onOpenTariff: () -> Unit) {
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
    ChargingContent(state = state, vm = vm, data = data, onOpenTariff = onOpenTariff)
}

@Composable
private fun ChargingContent(state: AppUiState, vm: MainViewModel, data: ChargingData, onOpenTariff: () -> Unit) {
    val c = LocalMicarColors.current
    var filter by rememberSaveable { mutableStateOf("all") }
    var editing by remember { mutableStateOf<ChargeRecord?>(null) }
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
    val tariff = state.settings.tariff
    val actualFees = state.settings.actualFees
    val costByKey = remember(shown, tariff, actualFees) {
        shown.associate { rec ->
            ChargeCostCalculator.keyOf(rec) to ChargeCostCalculator.resolve(rec, tariff, actualFees)
        }
    }
    val actualCount = shown.count { costByKey[ChargeCostCalculator.keyOf(it)]?.isActual == true }
    val estimatedCount = shown.count {
        val cost = costByKey[ChargeCostCalculator.keyOf(it)]
        cost != null && cost.amount != null && !cost.isActual
    }
    val costedCount = actualCount + estimatedCount
    val costTotal = if (costedCount > 0) {
        shown.sumOf { costByKey[ChargeCostCalculator.keyOf(it)]?.amount ?: 0.0 }
    } else null
    val costedEnergy = shown.sumOf { rec ->
        val cost = costByKey[ChargeCostCalculator.keyOf(rec)]
        if (cost?.amount != null) rec.energy else 0.0
    }
    val avgPrice = if (costTotal != null && costedEnergy > 0.0) costTotal / costedEnergy else null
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
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChipButton("全部记录", filter == "all", { filter = "all" })
                    FilterChipButton("快充", filter == "DC", { filter = "DC" })
                    FilterChipButton("慢充", filter == "AC", { filter = "AC" })
                }
                // 右上角入口：分时电价设置（慢充/快充时段与电价）
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.accentSoft)
                        .clickable(onClick = onOpenTariff)
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = null,
                        tint = c.accent,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "电价设置",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.accent,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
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
                    KpiItem("入电池电量", fmtNum(batteryEnergy, 1), "充入电池合计", "kWh"),
                    KpiItem(
                        "累计电费",
                        costTotal?.let { fmtNum(it, 2) } ?: "—",
                        if (costTotal == null) "未配置分时电价，点击记录可设实际电费"
                        else "实际 $actualCount 条 · 估算 $estimatedCount 条",
                        "元",
                        dataAccent = true
                    ),
                    KpiItem(
                        "平均电价",
                        avgPrice?.let { fmtNum(it, 2) } ?: "—",
                        "按有电费记录的电量计算",
                        "元/kWh",
                        dataAccent = false
                    )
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
                            ChargeCard(
                                x = rec,
                                cost = costByKey[ChargeCostCalculator.keyOf(rec)] ?: ChargeCost(),
                                onClick = { editing = rec }
                            )
                        }
                    }
                }
            }
        }
        item {
            NoteText("充电记录由小米接口返回，实测仅保留约 5 个月；更早记录可在导入网页版备份后查看。点击记录可设置实际电费，未设置时按「电价设置」估算，统计时实际电费优先。")
            Spacer(Modifier.height(6.dp))
        }
    }

    editing?.let { rec ->
        val key = ChargeCostCalculator.keyOf(rec)
        val current = state.settings.actualFees[key]
        val estimate = remember(rec, tariff) { ChargeCostCalculator.estimate(rec, tariff) }
        var feeInput by remember(rec, current) {
            mutableStateOf(current?.let { fmtNum(it, 2).trimEnd('0').trimEnd('.') } ?: "")
        }
        var feeError by remember(rec) { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { editing = null },
            containerColor = c.surface,
            title = { Text("设置实际电费", color = c.text) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()).imePadding(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${TimeUtil.formatDay(TimeUtil.dayKey(rec.startTime).ifBlank { rec.date })} · " +
                            "${if (rec.isDc) "快充" else "慢充"} · ${fmtNum(rec.energy, 1)} kWh",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.text2
                    )
                    Text(
                        text = if (estimate != null) {
                            "按分时电价估算：${fmtNum(estimate, 2)} 元"
                        } else {
                            "未配置${if (rec.isDc) "快充" else "慢充"}分时电价，无法估算"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = c.muted
                    )
                    OutlinedTextField(
                        value = feeInput,
                        onValueChange = { raw ->
                            feeInput = raw.filter { it.isDigit() || it == '.' }.take(9)
                            feeError = null
                        },
                        label = { Text("实际电费（元）") },
                        placeholder = { Text("例如 35.60", color = c.muted) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = c.accent,
                            unfocusedBorderColor = c.border,
                            focusedTextColor = c.text,
                            unfocusedTextColor = c.text,
                            cursorColor = c.accent,
                            focusedLabelColor = c.accent,
                            unfocusedLabelColor = c.muted
                        )
                    )
                    if (!feeError.isNullOrBlank()) {
                        Text(
                            text = feeError ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.danger
                        )
                    }
                    NoteText("保存后统计优先使用实际电费；清除后回退按分时电价估算。")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val amount = feeInput.trim().toDoubleOrNull()
                    if (amount == null || !amount.isFinite() || amount < 0.0 || amount > 100000.0) {
                        feeError = "请输入有效的实际电费金额"
                    } else {
                        vm.setActualFee(key, amount)
                        editing = null
                    }
                }) { Text("保存", color = c.accent) }
            },
            dismissButton = {
                Row {
                    if (current != null) {
                        TextButton(onClick = {
                            vm.setActualFee(key, null)
                            editing = null
                        }) { Text("清除", color = c.danger) }
                    }
                    TextButton(onClick = { editing = null }) { Text("取消", color = c.muted) }
                }
            }
        )
    }
}

@Composable
private fun ChargeCard(x: ChargeRecord, cost: ChargeCost, onClick: () -> Unit) {
    val c = LocalMicarColors.current
    MicarCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp, onClick = onClick) {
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
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val costText = when {
                cost.amount == null -> "电费未估算（未配置电价）"
                cost.isActual -> "实际电费 ${fmtNum(cost.amount, 2)} 元"
                else -> "估算电费 ${fmtNum(cost.amount, 2)} 元"
            }
            Text(
                text = costText,
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    cost.isActual -> c.accent
                    cost.amount != null -> c.data
                    else -> c.muted
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (cost.amount == null) "点击设置实际电费" else "点击修改",
                style = MaterialTheme.typography.labelSmall,
                color = c.muted,
                maxLines = 1
            )
        }
    }
}
