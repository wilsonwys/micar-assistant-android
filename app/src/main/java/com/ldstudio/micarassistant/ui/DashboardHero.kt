package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ldstudio.micarassistant.R
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import kotlin.math.roundToInt

/** 总览顶部车辆大框本体高度（不含状态栏与顶栏，约占旧版 300dp 的 90%） */
val DashboardHeroHeight = 270.dp

/**
 * 总览页顶部车辆大框：
 * - 背景为车辆实拍图（压缩 WebP），顶部叠加暗色渐变保证顶栏按钮可读，底部羽化到页面背景色；
 * - 车辆名与多车切换按钮由顶栏统一展示（左上车名）；
 * - 名称下方是动态续航大数字与电量条；
 * - 该层固定不动，由下方滚动内容从下往上逐渐遮挡，滚动停止时按阈值自动吸附展开或收起。
 */
@Composable
fun DashboardHero(
    state: AppUiState,
    topInset: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val status = state.status
    val c = LocalMicarColors.current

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
                brush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0f to Color.Black.copy(alpha = 0.34f),
                        0.55f to Color.Transparent
                    ),
                    startX = 0f,
                    endX = size.width
                )
            )
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to Color.Black.copy(alpha = 0.46f),
                        0.30f to Color.Black.copy(alpha = 0.22f),
                        0.50f to Color.Transparent,
                        0.74f to Color.Transparent,
                        0.88f to c.bgTop.copy(alpha = 0.55f),
                        1f to c.bgTop
                    )
                )
            )
        }

        // 顶栏下方：大号续航与电量条
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(start = 18.dp, top = topInset + 2.dp, end = 18.dp)
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = range?.roundToInt()?.toString() ?: "—",
                    color = Color.White,
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Light,
                    lineHeight = 42.sp
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "km",
                    color = Color.White.copy(alpha = 0.82f),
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
                    .background(Color.White.copy(alpha = 0.24f))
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
}
