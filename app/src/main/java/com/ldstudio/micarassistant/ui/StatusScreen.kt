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
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.StatusCalculator
import com.ldstudio.micarassistant.domain.StatusInfo
import com.ldstudio.micarassistant.ui.components.EmptyBox
import com.ldstudio.micarassistant.ui.components.ErrorBanner
import com.ldstudio.micarassistant.ui.components.InfoCard
import com.ldstudio.micarassistant.ui.components.InfoTone
import com.ldstudio.micarassistant.ui.components.LoadingBox
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.PrimaryButton
import com.ldstudio.micarassistant.ui.components.SectionTitle
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors

private data class StatusCell(
    val label: String,
    val value: String,
    val unit: String = "",
    val tone: InfoTone = InfoTone.Normal
)

@Composable
fun StatusScreen(state: AppUiState, vm: MainViewModel) {
    LaunchedEffect(Unit) { vm.ensureStatus() }
    val c = LocalMicarColors.current
    val st = state.status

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
        if (st == null) {
            if (state.statusLoading) LoadingBox("正在读取车况…") else EmptyBox("同步后可查看实时车况")
            return@Column
        }
        if (!st.hasData) {
            EmptyBox("尚未获取实时车况，点击右上角同步按钮刷新")
            return@Column
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            PrimaryButton(
                text = if (state.syncState.running) "同步中…" else "刷新车况",
                onClick = { vm.syncNow() },
                enabled = !state.syncState.running,
                icon = Icons.Outlined.Sync,
                modifier = Modifier.fillMaxWidth()
            )
        }

        val gear = st.gearText
        val lockTone = when (st.lock) {
            2 -> InfoTone.Ok
            1 -> InfoTone.Warn
            else -> InfoTone.Normal
        }
        val trunkTone = if (st.trunk == 0) InfoTone.Normal else if (st.trunk == null) InfoTone.Normal else InfoTone.Warn
        fun winTone(v: Double?): InfoTone = if (v != null && v.toInt() != 0) InfoTone.Warn else InfoTone.Normal
        fun tireTone(v: Int?): InfoTone = if (StatusCalculator.tireWarn(v)) InfoTone.Warn else InfoTone.Normal

        StatusGroup(
            title = "电量与续航",
            meta = st.timestamp?.let { "数据时间 ${TimeUtil.formatDateTime(it)}" } ?: "",
            cells = listOf(
                StatusCell("剩余电量", fmtNum(st.batteryLevel, 0), "%", InfoTone.Data),
                StatusCell("预估续航", fmtNum(st.remainingRange, 0), "km"),
                StatusCell("累计里程", fmtNum(st.totalMileage, 0), "km"),
                StatusCell("当前车速", fmtNum(st.speed, 0), "km/h"),
                StatusCell("档位", gear)
            )
        )

        StatusGroup(
            title = "空调与座舱",
            cells = listOf(
                StatusCell("车内温度", fmtNum(st.inTemp, 0), "°C"),
                StatusCell("目标温度", fmtNum(st.targetTemp, 0), "°C"),
                StatusCell("空调", StatusCalculator.onOff(st.acOn), tone = if (st.acOn == 1) InfoTone.Ok else InfoTone.Normal),
                StatusCell("空调除霜", StatusCalculator.onOff(st.defrost), tone = if (st.defrost == 1) InfoTone.Ok else InfoTone.Normal),
                StatusCell("极速制冷", StatusCalculator.onOff(st.maxCool), tone = if (st.maxCool == 1) InfoTone.Ok else InfoTone.Normal),
                StatusCell("极速制热", StatusCalculator.onOff(st.maxHeat), tone = if (st.maxHeat == 1) InfoTone.Ok else InfoTone.Normal)
            )
        )

        StatusGroup(
            title = "车门与车窗",
            cells = listOf(
                StatusCell("车门锁", StatusCalculator.lockText(st.lock), tone = lockTone),
                StatusCell("电动后备箱", StatusCalculator.trunkText(st.trunk), tone = trunkTone),
                StatusCell("主驾车窗", StatusCalculator.windowText(st.windowFl), tone = winTone(st.windowFl)),
                StatusCell("副驾车窗", StatusCalculator.windowText(st.windowFr), tone = winTone(st.windowFr)),
                StatusCell("左后车窗", StatusCalculator.windowText(st.windowRl), tone = winTone(st.windowRl)),
                StatusCell("右后车窗", StatusCalculator.windowText(st.windowRr), tone = winTone(st.windowRr))
            )
        )

        StatusGroup(
            title = "胎压",
            meta = "低于 230 kPa 告警",
            cells = listOf(
                StatusCell("主驾胎压", fmtInt(st.tireFl), "kPa", tireTone(st.tireFl)),
                StatusCell("副驾胎压", fmtInt(st.tireFr), "kPa", tireTone(st.tireFr)),
                StatusCell("左后胎压", fmtInt(st.tireRl), "kPa", tireTone(st.tireRl)),
                StatusCell("右后胎压", fmtInt(st.tireRr), "kPa", tireTone(st.tireRr))
            )
        )

        StatusGroup(
            title = "车辆状态",
            cells = listOf(
                StatusCell(
                    "远程启动",
                    when (st.remoteStart) {
                        null -> "—"
                        0 -> "未启动"
                        else -> "已启动"
                    },
                    tone = if (st.remoteStart != null && st.remoteStart != 0) InfoTone.Warn else InfoTone.Normal
                ),
                StatusCell(
                    "上次远程启动",
                    st.lastRemoteStart?.let { TimeUtil.formatSync(it) } ?: "—"
                )
            )
        )

        NoteText("字段来自 refreshResults 的 iids 数组，每次同步刷新一次；仅展示含义已确认且有值的状态。")
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun StatusGroup(title: String, cells: List<StatusCell>, meta: String = "") {
    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(text = title, meta = meta.ifBlank { null })
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            cells.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { cell ->
                        InfoCard(
                            label = cell.label,
                            value = cell.value,
                            unit = cell.unit,
                            tone = cell.tone,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
