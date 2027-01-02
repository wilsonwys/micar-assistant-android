package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ldstudio.micarassistant.domain.VehicleInfo
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import kotlin.math.roundToInt

/** 总览顶部车辆大框的固定高度（内容区上移时会逐渐遮挡它） */
val DashboardHeroHeight = 300.dp

/**
 * 总览页顶部车辆大框：
 * - 左上角为用户自定义车辆名称，多车时右侧显示切换按钮；
 * - 名称下方是动态续航大数字与电量条；
 * - 背景为夜色到暖色地平线的渐变，中间是 1:1 复刻参考图的车辆侧视轮廓线稿。
 * 该层固定不动，由滚动的内容区（带不透明背景与圆角上沿）从下往上逐渐遮挡。
 */
@Composable
fun DashboardHero(
    state: AppUiState,
    onSwitchCar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val dashboard = state.dashboard
    val vehicle = dashboard?.vehicle
    val vehicles = dashboard?.vehicles.orEmpty()
    val status = state.status
    var showPicker by remember { mutableStateOf(false) }

    val name = vehicle?.displayName ?: "我的车辆"
    val range = status?.remainingRange
    val battery = status?.batteryLevel?.coerceIn(0.0, 100.0)

    Box(modifier = modifier) {
        // 背景：深蓝夜空 → 暖色地平线 → 深色地面 + 地平线柔光
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to Color(0xFF0A1120),
                        0.40f to Color(0xFF1A2038),
                        0.58f to Color(0xFF3A3046),
                        0.69f to Color(0xFF8C5E56),
                        0.76f to Color(0xFFD79A6C),
                        0.83f to Color(0xFF2B2523),
                        1f to Color(0xFF131418)
                    )
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x66FFB27A), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.76f),
                    radius = size.width * 0.62f
                )
            )
        }

        // 车辆侧视轮廓线稿（固定置于大框中下部）
        HeroCarOutline(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(134.dp)
                .padding(horizontal = 14.dp, vertical = 6.dp)
        )

        // 左上角：车名 + 切换按钮，大号续航与电量条
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(start = 18.dp, top = 12.dp, end = 18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = name,
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (vehicles.size > 1) {
                    Spacer(Modifier.width(4.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { showPicker = true }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SwapHoriz,
                            contentDescription = "切换车辆",
                            tint = Color.White.copy(alpha = 0.94f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = range?.roundToInt()?.toString() ?: "—",
                    color = Color.White,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Light,
                    lineHeight = 44.sp
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "km",
                    color = Color.White.copy(alpha = 0.82f),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.22f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(((battery ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f))
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.94f))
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

/**
 * 车辆侧视轮廓线稿：按参考图在 1000×300 归一化坐标系里描出车顶弧线、引擎盖、尾部与腰线，
 * 绘制时等比缩放铺满画布，浅灰色圆角描边。
 */
@Composable
fun HeroCarOutline(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        fun pt(x: Float, y: Float) = Offset(x / 1000f * w, y / 300f * h)

        val stroke = Stroke(
            width = 2.2.dp.toPx() * (w / 360f).coerceIn(0.9f, 1.6f),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )

        // 主轮廓：车头 → 引擎盖 → 前风挡 → 车顶 → 后窗 → 尾箱 → 车尾
        val body = Path().apply {
            moveTo(pt(46f, 218f).x, pt(46f, 218f).y)
            cubicTo(pt(84f, 178f).x, pt(84f, 178f).y, pt(150f, 163f).x, pt(150f, 163f).y, pt(244f, 155f).x, pt(244f, 155f).y)
            cubicTo(pt(304f, 150f).x, pt(304f, 150f).y, pt(344f, 120f).x, pt(344f, 120f).y, pt(398f, 90f).x, pt(398f, 90f).y)
            cubicTo(pt(458f, 58f).x, pt(458f, 58f).y, pt(520f, 46f).x, pt(520f, 46f).y, pt(600f, 48f).x, pt(600f, 48f).y)
            cubicTo(pt(690f, 50f).x, pt(690f, 50f).y, pt(762f, 68f).x, pt(762f, 68f).y, pt(822f, 98f).x, pt(822f, 98f).y)
            cubicTo(pt(862f, 118f).x, pt(862f, 118f).y, pt(896f, 140f).x, pt(896f, 140f).y, pt(940f, 150f).x, pt(940f, 150f).y)
            cubicTo(pt(966f, 156f).x, pt(966f, 156f).y, pt(976f, 172f).x, pt(976f, 172f).y, pt(968f, 194f).x, pt(968f, 194f).y)
            cubicTo(pt(960f, 206f).x, pt(960f, 206f).y, pt(930f, 210f).x, pt(930f, 210f).y, pt(892f, 210f).x, pt(892f, 210f).y)
        }
        drawPath(path = body, color = Color.White.copy(alpha = 0.5f), style = stroke)

        // 侧窗上沿线
        val window = Path().apply {
            moveTo(pt(398f, 152f).x, pt(398f, 152f).y)
            cubicTo(pt(462f, 116f).x, pt(462f, 116f).y, pt(548f, 100f).x, pt(548f, 100f).y, pt(618f, 102f).x, pt(618f, 102f).y)
            cubicTo(pt(688f, 104f).x, pt(688f, 104f).y, pt(742f, 122f).x, pt(742f, 122f).y, pt(780f, 146f).x, pt(780f, 146f).y)
        }
        drawPath(path = window, color = Color.White.copy(alpha = 0.34f), style = stroke)

        // 腰线
        val belt = Path().apply {
            moveTo(pt(238f, 198f).x, pt(238f, 198f).y)
            cubicTo(pt(380f, 188f).x, pt(380f, 188f).y, pt(560f, 184f).x, pt(560f, 184f).y, pt(760f, 188f).x, pt(760f, 188f).y)
        }
        drawPath(path = belt, color = Color.White.copy(alpha = 0.3f), style = stroke)

        // 下裙线
        val rocker = Path().apply {
            moveTo(pt(150f, 232f).x, pt(150f, 232f).y)
            cubicTo(pt(330f, 242f).x, pt(330f, 242f).y, pt(620f, 242f).x, pt(620f, 242f).y, pt(860f, 228f).x, pt(860f, 228f).y)
        }
        drawPath(path = rocker, color = Color.White.copy(alpha = 0.18f), style = stroke)
    }
}
