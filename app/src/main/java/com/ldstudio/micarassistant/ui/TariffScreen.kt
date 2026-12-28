package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.domain.TariffConfig
import com.ldstudio.micarassistant.domain.TariffSlot
import com.ldstudio.micarassistant.domain.formatMinuteOfDay
import com.ldstudio.micarassistant.domain.formatSlotEnd
import com.ldstudio.micarassistant.domain.formatTariffPricePadded
import com.ldstudio.micarassistant.domain.hasTariffOverlap
import com.ldstudio.micarassistant.domain.padTariffPriceText
import com.ldstudio.micarassistant.domain.sanitizeTariffPriceInput
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.PanelShape
import com.ldstudio.micarassistant.ui.components.PrimaryButton
import com.ldstudio.micarassistant.ui.components.SecondaryButton
import com.ldstudio.micarassistant.ui.components.SectionTitle
import com.ldstudio.micarassistant.ui.components.SegmentItem
import com.ldstudio.micarassistant.ui.components.SegmentedTabs
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import kotlinx.coroutines.delay

private data class TimePickTarget(val index: Int, val isStart: Boolean, val initialMinute: Int)

/** 电价设置：为慢充 / 快充分别配置分时时段与电价，作为充电记录估算电费的默认值 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TariffScreen(state: AppUiState, vm: MainViewModel) {
    val c = LocalMicarColors.current
    val settings = state.settings
    var tab by rememberSaveable { mutableStateOf(0) } // 0=慢充 1=快充
    var slow by remember(settings.tariff) { mutableStateOf(settings.tariff.slow) }
    var dc by remember(settings.tariff) { mutableStateOf(settings.tariff.dc) }
    var error by remember { mutableStateOf<String?>(null) }
    var picker by remember { mutableStateOf<TimePickTarget?>(null) }
    val isDc = tab == 1
    val slots = if (isDc) dc else slow

    fun updateSlots(list: List<TariffSlot>) {
        if (isDc) dc = list else slow = list
        error = null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle(
                "分时电价",
                meta = if (slots.isEmpty()) "当前类型未配置" else "当前类型 ${slots.size} 段"
            )
            Spacer(Modifier.height(8.dp))
            NoteText("慢充/快充分时电价作为估算默认值；实际电费优先，结果精确到分。")
            Spacer(Modifier.height(10.dp))
            SegmentedTabs(
                tabs = listOf(SegmentItem("慢充"), SegmentItem("快充")),
                selected = tab,
                onSelect = {
                    tab = it
                    picker = null
                    error = null
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle(if (isDc) "快充电价时段" else "慢充电价时段", meta = "${slots.size} 条")
            Spacer(Modifier.height(8.dp))
            if (slots.isEmpty()) {
                NoteText("未设置时段，点击下方添加；未配置则不估算电费。")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    slots.forEachIndexed { idx, slot ->
                        key(idx, slot.startMinute, slot.endMinute) {
                            TariffSlotRow(
                                index = idx,
                                slot = slot,
                                onPickStart = { picker = TimePickTarget(idx, true, slot.startMinute) },
                                onPickEnd = { picker = TimePickTarget(idx, false, slot.endMinute) },
                                onPriceChange = { text ->
                                    val parsed = text.toDoubleOrNull()
                                    val updated = slots.toMutableList()
                                    if (idx in updated.indices) {
                                        updated[idx] = slot.copy(price = parsed ?: Double.NaN)
                                        updateSlots(updated)
                                    }
                                },
                                onDelete = { updateSlots(slots.filterIndexed { i, _ -> i != idx }) }
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                text = "＋ 添加时段",
                onClick = {
                    val last = slots.maxByOrNull { it.endAbsoluteMinute }
                    val start = if (last == null) 0 else last.endAbsoluteMinute % 1440
                    val end = (start + 120) % 1440
                    val price = last?.price?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.6
                    updateSlots(slots + TariffSlot(start, end, price))
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (!error.isNullOrBlank()) {
            Text(
                text = error ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = c.danger,
                modifier = Modifier.fillMaxWidth()
            )
        }

        PrimaryButton(
            text = "保存电价设置",
            onClick = {
                val invalidSlow = slow.firstOrNull { !it.valid }
                val invalidDc = dc.firstOrNull { !it.valid }
                val overlapSlow = hasTariffOverlap(slow)
                val overlapDc = hasTariffOverlap(dc)
                error = when {
                    invalidSlow != null -> "慢充 ${formatMinuteOfDay(invalidSlow.startMinute)}-${formatSlotEnd(invalidSlow)} 电价需在 0~100 元/kWh"
                    invalidDc != null -> "快充 ${formatMinuteOfDay(invalidDc.startMinute)}-${formatSlotEnd(invalidDc)} 电价需在 0~100 元/kWh"
                    overlapSlow -> "慢充时段重叠，请调整后再保存"
                    overlapDc -> "快充时段重叠，请调整后再保存"
                    else -> null
                }
                if (error == null) {
                    vm.saveTariff(
                        TariffConfig(
                            slow = slow.sortedBy { it.startMinute },
                            dc = dc.sortedBy { it.startMinute }
                        )
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        NoteText("结束不晚于开始视为次日（22:00-08:00）；电价 4 位小数，电费精确到分；时段不可重叠。")
        Spacer(Modifier.height(8.dp))
    }

    picker?.let { p ->
        key(p.index, p.isStart) {
            val initMinute = if (!p.isStart && p.initialMinute == 1440) 0 else p.initialMinute.coerceIn(0, 1439)
            val timeState = rememberTimePickerState(
                initialHour = initMinute / 60,
                initialMinute = initMinute % 60,
                is24Hour = true
            )
            AlertDialog(
                onDismissRequest = { picker = null },
                containerColor = c.surface,
                title = { Text(if (p.isStart) "选择开始时间" else "选择结束时间", color = c.text) },
                text = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        TimePicker(state = timeState)
                        if (!p.isStart) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "结束不晚于开始即次日（如 22:00-08:00）",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.muted,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val minute = timeState.hour * 60 + timeState.minute
                        val list = if (isDc) dc else slow
                        if (p.index in list.indices) {
                            val updated = list.toMutableList()
                            val old = updated[p.index]
                            updated[p.index] = if (p.isStart) {
                                old.copy(startMinute = minute.coerceIn(0, 1439))
                            } else {
                                old.copy(endMinute = minute)
                            }
                            updateSlots(updated)
                        }
                        picker = null
                    }) { Text("确定", color = c.accent) }
                },
                dismissButton = {
                    TextButton(onClick = { picker = null }) { Text("取消", color = c.muted) }
                }
            )
        }
    }
}

@Composable
private fun TariffSlotRow(
    index: Int,
    slot: TariffSlot,
    onPickStart: () -> Unit,
    onPickEnd: () -> Unit,
    onPriceChange: (String) -> Unit,
    onDelete: () -> Unit
) {
    val c = LocalMicarColors.current
    val focusManager = LocalFocusManager.current
    val bringIntoView = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    // 输入框获得焦点或输入法弹出/收起导致高度变化时，滚动到输入框可见位置，避免被键盘遮挡
    LaunchedEffect(focused, imeBottom) {
        if (focused) {
            delay(120)
            runCatching { bringIntoView.bringIntoView() }
        }
    }
    var priceText by remember(index, slot.startMinute, slot.endMinute) {
        mutableStateOf(formatTariffPricePadded(slot.price))
    }
    fun commitPriceText() {
        val padded = padTariffPriceText(priceText)
        if (padded != priceText) {
            priceText = padded
            onPriceChange(padded)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(c.surface2)
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("时段 ${index + 1}", style = MaterialTheme.typography.labelMedium, color = c.text2)
            IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除时段", tint = c.muted)
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TimeChip(text = formatMinuteOfDay(slot.startMinute), onClick = onPickStart, modifier = Modifier.weight(1f))
            Text("至", style = MaterialTheme.typography.bodySmall, color = c.muted)
            TimeChip(text = formatSlotEnd(slot), onClick = onPickEnd, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = priceText,
            onValueChange = { raw ->
                val cleaned = sanitizeTariffPriceInput(raw)
                priceText = cleaned
                onPriceChange(cleaned)
            },
            label = { Text("电价（元/kWh）") },
            placeholder = { Text("如 1.0000 / 0.3353", color = c.muted) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = {
                commitPriceText()
                focusManager.clearFocus()
            }),
            modifier = Modifier
                .fillMaxWidth()
                .bringIntoViewRequester(bringIntoView)
                .onFocusChanged { state ->
                    focused = state.isFocused
                    if (!state.isFocused) commitPriceText()
                },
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
    }
}

@Composable
private fun TimeChip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalMicarColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(c.surface)
            .border(1.dp, c.border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = if (text.length >= 6) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
            color = c.text,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

