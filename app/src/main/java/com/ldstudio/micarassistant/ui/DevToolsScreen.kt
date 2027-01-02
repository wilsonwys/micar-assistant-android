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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.domain.DevSimCars
import com.ldstudio.micarassistant.ui.components.InfoGrid
import com.ldstudio.micarassistant.ui.components.InfoItem
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.PrimaryButton
import com.ldstudio.micarassistant.ui.components.SecondaryButton
import com.ldstudio.micarassistant.ui.components.SectionTitle
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors

/**
 * 开发者调试界面：设置页关于卡片中的版本号连点 5 次进入。
 * 提供模拟第 2/3 辆车的新增/删除（直接写本地数据库，用于查看多车切换与按车隔离的页面数据），
 * 以及实时诊断日志查看/复制/清空和当前状态快照写入。
 */
@Composable
fun DevToolsScreen(
    state: AppUiState,
    vm: MainViewModel
) {
    val c = LocalMicarColors.current
    val dashboard = state.dashboard
    val vehicles = dashboard?.vehicles.orEmpty()
    val current = vehicles.firstOrNull()
    val simVids = vehicles.map { it.vid }.filter { DevSimCars.isSimVid(it) }.toSet()
    val lines by Diag.lines.collectAsState()
    val logScroll = rememberScrollState()
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(lines.size) {
        logScroll.scrollTo(Int.MAX_VALUE)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("模拟车辆（调试）")
            Spacer(Modifier.height(8.dp))
            InfoGrid(
                listOf(
                    InfoItem("当前车辆", current?.displayName ?: "—"),
                    InfoItem("可选车辆", "${vehicles.size} 辆"),
                    InfoItem("当前 vid", current?.vid?.ifBlank { "—" } ?: "—", maxLines = 2),
                    InfoItem("模拟车辆", "${simVids.size} 辆")
                )
            )
            Spacer(Modifier.height(8.dp))
            DevSimCars.cars.forEachIndexed { idx, car ->
                val exists = car.vid in simVids
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = car.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = c.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${car.model} · ${car.plate} · 电量 ${car.battery.toInt()}% · 续航 ${car.rangeKm.toInt()} km",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.muted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "vid ${car.vid}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = c.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (exists) {
                        SecondaryButton(
                            text = "删除",
                            onClick = { vm.removeDevVehicle(car.index) }
                        )
                    } else {
                        PrimaryButton(
                            text = "添加",
                            onClick = { vm.addDevVehicle(car.index) }
                        )
                    }
                }
                if (idx < DevSimCars.cars.lastIndex) {
                    Spacer(Modifier.height(2.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            NoteText("添加后在总览页顶部大框的车名右侧点击切换按钮即可切换车辆；各页面数据按车辆 vid 隔离。删除当前正在查看的模拟车会自动切回真实车辆；模拟数据仅存本机，不参与同步。")
        }

        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("调试操作")
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SecondaryButton(
                    text = "刷新当前数据",
                    onClick = { vm.devReloadAll() },
                    modifier = Modifier.weight(1f)
                )
                SecondaryButton(
                    text = "写入状态日志",
                    onClick = { vm.logDevSnapshot() },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            SecondaryButton(
                text = "模拟更新弹框",
                onClick = { vm.showSimulatedUpdateDialog() },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            NoteText("「写入状态日志」会把当前车辆、车况、行程数与日志条数追加到下方实时日志；「模拟更新弹框」无需 GitHub 发布 Release 即可预览更新框样式，三个按钮不会写入真实忽略/延后状态。")
        }

        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("实时日志", "共 ${lines.size} 条")
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SecondaryButton(
                    text = "复制日志",
                    onClick = {
                        val text = lines.joinToString("\n")
                        if (text.isNotBlank()) {
                            clipboard.setText(AnnotatedString(text))
                            vm.notify("已复制 ${lines.size} 条日志")
                        } else {
                            vm.notify("当前没有日志")
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                SecondaryButton(
                    text = "清空日志",
                    onClick = {
                        vm.clearDebugData()
                        vm.notify("已清空日志")
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            SelectionContainer {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 380.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.surface2)
                        .verticalScroll(logScroll)
                        .padding(10.dp)
                ) {
                    Text(
                        text = lines.joinToString("\n").ifBlank {
                            "暂无日志，添加/删除模拟车辆或切换页面后会实时输出。"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            lineHeight = 15.sp
                        ),
                        color = c.text2
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
