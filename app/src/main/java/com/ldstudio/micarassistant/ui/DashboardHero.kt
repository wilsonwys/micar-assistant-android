package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ldstudio.micarassistant.R
import com.ldstudio.micarassistant.domain.VehicleInfo
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import kotlin.math.roundToInt

/** 总览顶部车辆大框本体高度（不含状态栏与顶栏，约占旧版 300dp 的 90%） */
val DashboardHeroHeight = 270.dp

/**
 * 总览页顶部车辆大框：
 * - 背景为车辆实拍图（压缩 WebP），顶部叠加暗色渐变保证标题/按钮可读，底部羽化到页面背景色；
 * - 左上角（顶栏下方）为用户自定义车辆名称，多车时右侧显示切换按钮；
 * - 名称下方是动态续航大数字与电量条；
 * - 该层固定不动，由下方滚动内容从下往上逐渐遮挡，滚动停止时按阈值自动吸附展开或收起。
 */
@Composable
fun DashboardHero(
    state: AppUiState,
    onSwitchCar: (String) -> Unit,
    topInset: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val dashboard = state.dashboard
    val vehicle = dashboard?.vehicle
    val vehicles = dashboard?.vehicles.orEmpty()
    val status = state.status
    var showPicker by remember { mutableStateOf(false) }
    val c = LocalMicarColors.current

    val name = vehicle?.displayName ?: "我的车辆"
    val range = status?.remainingRange
    val battery = status?.batteryLevel?.coerceIn(0.0, 100.0)

    Box(modifier = modifier) {
        // 车辆实拍图：铺满大框，等比裁切
        Image(
            painter = painterResource(R.drawable.hero_car),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        // 叠加层：左侧压暗保证文字可读，顶部压暗适配透明白色顶栏，底部渐隐到页面背景色实现融合
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0f to androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.34f),
                        0.55f to androidx.compose.ui.graphics.Color.Transparent
                    ),
                    startX = 0f,
                    endX = size.width
                )
            )
            drawRect(
                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.46f),
                        0.30f to androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.22f),
                        0.50f to androidx.compose.ui.graphics.Color.Transparent,
                        0.74f to androidx.compose.ui.graphics.Color.Transparent,
                        0.88f to c.bgTop.copy(alpha = 0.55f),
                        1f to c.bgTop
                    )
                )
            )
        }

        // 左上角：车名 + 切换按钮，大号续航与电量条（位于顶栏下方）
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(start = 18.dp, top = topInset + 2.dp, end = 18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = name,
                    color = androidx.compose.ui.graphics.Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (vehicles.size > 1) {
                    Spacer(Modifier.width(6.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.16f))
                            .border(
                                1.dp,
                                androidx.compose.ui.graphics.Color.White.copy(alpha = 0.22f),
                                RoundedCornerShape(999.dp)
                            )
                            .clickable { showPicker = true }
                            .padding(horizontal = 7.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SwapHoriz,
                            contentDescription = "切换车辆",
                            tint = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.96f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = range?.roundToInt()?.toString() ?: "—",
                    color = androidx.compose.ui.graphics.Color.White,
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Light,
                    lineHeight = 42.sp
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "km",
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.82f),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 7.dp)
                )
            }
            Spacer(Modifier.height(5.dp))
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.24f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(((battery ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f))
                        .clip(RoundedCornerShape(2.dp))
                        .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.94f))
                )
            }
        }
    }

    if (showPicker) {
        VehicleSwitchDialog(
            vehicles = vehicles,
            currentVid = vehicle?.vid.orEmpty(),
            onDismiss = { showPicker = false },
            onPick = { vid ->
                showPicker = false
                onSwitchCar(vid)
            }
        )
    }
}

/** 多车切换弹窗：列出账号下全部已绑定车辆，当前车高亮并打勾 */
@Composable
private fun VehicleSwitchDialog(
    vehicles: List<VehicleInfo>,
    currentVid: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit
) {
    val c = LocalMicarColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = { Text("切换车辆") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                vehicles.forEach { v ->
                    val selected = v.vid == currentVid
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) c.accentSoft else c.surface2)
                            .clickable { onPick(v.vid) }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DirectionsCar,
                            contentDescription = null,
                            tint = if (selected) c.accent else c.muted,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = v.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.text,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (v.carModel.isNotBlank() && v.carModel != v.displayName) {
                                Text(
                                    text = v.carModel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (selected) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = "当前车辆",
                                tint = c.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}
