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
import com.ldstudio.micarassistant.ui.components.InfoGrid
import com.ldstudio.micarassistant.ui.components.InfoItem
import com.ldstudio.micarassistant.ui.components.InfoTone
import com.ldstudio.micarassistant.ui.components.LoadingBox
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.SectionTitle

private data class StatusCell(
    val label: String,
    val value: String,
    val unit: String = "",
    val tone: InfoTone = InfoTone.Normal
)

@Composable
fun StatusScreen(state: AppUiState, vm: MainViewModel) {
    LaunchedEffect(Unit) { vm.ensureStatus() }
    val st = state.status

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!state.globalError.isNullOrBlank()) {
            ErrorBanner(state.globalError)
        }
        if (st == null) {
            if (state.statusLoading) LoadingBox("正在读取车况…") else EmptyBox("同步后可查看实时车况")
            return@Column
        }
        if (!st.hasData) {
            EmptyBox("尚未获取实时车况，点击右上角刷新按钮刷新")
            return@Column
        }

        val lockTone = when (st.lock) {
            2 -> InfoTone.Ok
            1 -> InfoTone.Warn
            else -> InfoTone.Normal
        }
        // 门舱/充电口：1=已打开（告警），0/2=已关闭（正常）
        fun closedTone(v: Int?): InfoTone = when (v) {
            1 -> InfoTone.Warn
            0, 2 -> InfoTone.Ok
            else -> InfoTone.Normal
        }
        fun winTone(v: Double?): InfoTone = if (v != null && v.toInt() != 0) InfoTone.Warn else InfoTone.Normal
        fun onTone(v: Int?): InfoTone = if (v == 1) InfoTone.Warn else InfoTone.Normal
        fun tireTone(v: Int?): InfoTone = if (StatusCalculator.tireWarn(v)) InfoTone.Warn else InfoTone.Data

        // 重要门舱状态优先靠前，随后为空调座舱、远程与定时、电量续航、胎压
        StatusGroup(
            title = "门舱与锁闭",
            meta = st.timestamp?.let { "数据时间 ${TimeUtil.formatDateTime(it)}" } ?: "",
            cells = listOf(
                StatusCell("车锁", StatusCalculator.lockText(st.lock), tone = lockTone),
                StatusCell("前备箱", StatusCalculator.openCloseText(st.frunk), tone = closedTone(st.frunk)),
                StatusCell("后备箱", StatusCalculator.trunkText(st.trunk), tone = closedTone(st.trunk)),
                StatusCell("主驾车窗", StatusCalculator.windowText(st.windowFl), tone = winTone(st.windowFl)),
                StatusCell("副驾车窗", StatusCalculator.windowText(st.windowFr), tone = winTone(st.windowFr)),
                StatusCell("左后车窗", StatusCalculator.windowText(st.windowRl), tone = winTone(st.windowRl)),
                StatusCell("右后车窗", StatusCalculator.windowText(st.windowRr), tone = winTone(st.windowRr))
            )
        )

        StatusGroup(
            title = "空调与座舱",
            cells = listOf(
                StatusCell("空调", StatusCalculator.onOff(st.acOn), tone = onTone(st.acOn)),
                StatusCell("空调温度", fmtNum(st.targetTemp, 0), "°C", InfoTone.Data),
                StatusCell("车内温度", fmtNum(st.inTemp, 0), "°C", InfoTone.Data),
                StatusCell("前挡除雾", StatusCalculator.onOff(st.defrost), tone = onTone(st.defrost)),
                StatusCell("后档加热", StatusCalculator.onOff(st.rearDefrost), tone = onTone(st.rearDefrost)),
                StatusCell("极速制冷", StatusCalculator.onOff(st.maxCool), tone = onTone(st.maxCool)),
                StatusCell("极速制热", StatusCalculator.onOff(st.maxHeat), tone = onTone(st.maxHeat))
            )
        )

        StatusGroup(
            title = "远程与定时",
            cells = listOf(
                StatusCell(
                    "远程启动",
                    when (st.remoteStart) {
                        null -> "—"
                        0 -> "关闭"
                        else -> "开启"
                    },
                    tone = onTone(st.remoteStart)
                ),
                StatusCell("远程启动时间", st.lastRemoteStart?.let { TimeUtil.formatSync(it) } ?: "—"),
                StatusCell(
                    "哨兵模式",
                    StatusCalculator.sentryText(st.sentry),
                    tone = when (st.sentry) {
                        null, 0 -> InfoTone.Normal
                        else -> InfoTone.Warn
                    }
                ),
                StatusCell("定时充电", StatusCalculator.onOff(st.scheduledCharge), tone = if (st.scheduledCharge == 1) InfoTone.Ok else InfoTone.Normal),
                StatusCell("定时充电开始", st.scheduledStart ?: "—"),
                StatusCell("定时充电结束", st.scheduledEnd ?: "—")
            )
        )

        StatusGroup(
            title = "电量、续航与充电",
            cells = listOf(
                StatusCell("剩余电量", fmtNum(st.batteryLevel, 0), "%", InfoTone.Data),
                StatusCell("续航(CLTC)", fmtNum(st.cltcRange, 0), "km", InfoTone.Data),
                StatusCell("续航(WLTC)", fmtNum(st.wltcRange, 0), "km", InfoTone.Data),
                StatusCell("累计里程", fmtNum(st.totalMileage, 0), "km", InfoTone.Data),
                StatusCell("当前车速", fmtNum(st.speed, 0), "km/h", InfoTone.Data),
                StatusCell("档位", st.gearText),
                StatusCell("充电口", StatusCalculator.openCloseText(st.chargePort), tone = closedTone(st.chargePort))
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

        NoteText("字段来自 refreshResults 的 iids 数组，每次同步刷新一次；仅展示含义已确认且有值的状态，可在设置页「调试信息」导出 iid 原始数据核对。")
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun StatusGroup(title: String, cells: List<StatusCell>, meta: String = "") {
    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(text = title, meta = meta.ifBlank { null })
        Spacer(Modifier.height(8.dp))
        InfoGrid(
            items = cells.map { cell ->
                InfoItem(
                    label = cell.label,
                    value = cell.value,
                    unit = cell.unit,
                    tone = cell.tone
                )
            }
        )
    }
}
