package com.ldstudio.micarassistant.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ldstudio.micarassistant.core.ToastRouter
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import kotlinx.coroutines.delay

/** 即时替换式提示条（约 1.6 秒）：新消息直接顶掉旧消息，无系统 Toast 排队 */
@Composable
fun BoxScope.AppToastHost() {
    val msg by ToastRouter.current.collectAsStateWithLifecycle()
    val c = LocalMicarColors.current
    val alpha by animateFloatAsState(
        targetValue = if (msg == null) 0f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "toastAlpha"
    )
    LaunchedEffect(msg?.seq) {
        val current = msg ?: return@LaunchedEffect
        delay(1600L)
        ToastRouter.clear(current.seq)
    }
    if (msg != null) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 28.dp, start = 24.dp, end = 24.dp)
                .graphicsLayer { this.alpha = alpha },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(c.text),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = msg!!.text,
                    color = c.bg,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
                )
            }
        }
    }
}
