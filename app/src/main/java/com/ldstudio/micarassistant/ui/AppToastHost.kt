package com.ldstudio.micarassistant.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ldstudio.micarassistant.R
import com.ldstudio.micarassistant.core.ToastRouter
import com.ldstudio.micarassistant.ui.components.CardShape
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import kotlinx.coroutines.delay

/**
 * 固定纵向位置（底部导航上方）的应用内即时替换式提示条：
 * 宽度按文字实际长度自适应，应用图标与文字居中；反差色外框在深/浅色背景下都清晰可辨。
 */
@Composable
fun BoxScope.AppToastHost() {
    val msg by ToastRouter.current.collectAsStateWithLifecycle()
    val c = LocalMicarColors.current
    val visible = msg != null
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 140),
        label = "toastAlpha"
    )
    val offsetY by animateFloatAsState(
        targetValue = if (visible) 0f else 8f,
        animationSpec = tween(durationMillis = 140),
        label = "toastOffsetY"
    )
    LaunchedEffect(msg?.seq) {
        val current = msg ?: return@LaunchedEffect
        delay(1800L)
        ToastRouter.clear(current.seq)
    }
    if (msg != null) {
        // 深色背景用浅色外框，浅色背景用深色外框，避免提示条与画布融为一片
        val borderColor = if (c.isDark) {
            Color.White.copy(alpha = 0.42f)
        } else {
            Color(0xFF101319).copy(alpha = 0.30f)
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                // 底部导航 56dp + 分割线 1dp + 15dp 留白；无底栏页面也保持相同纵向位置
                .padding(bottom = 72.dp, start = 24.dp, end = 24.dp)
                .graphicsLayer {
                    this.alpha = alpha
                    translationY = offsetY
                },
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .clip(CardShape)
                    .background(Brush.verticalGradient(listOf(c.cardTop, c.cardBottom)))
                    .border(1.5.dp, borderColor, CardShape)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (c.isDark) c.surface3 else c.surface2),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_new_preview),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
                Spacer(Modifier.width(9.dp))
                Text(
                    text = msg!!.text,
                    color = c.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
    }
}
