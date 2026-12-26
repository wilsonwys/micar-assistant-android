package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.core.SyncPhases
import com.ldstudio.micarassistant.data.sync.SyncUiState
import com.ldstudio.micarassistant.data.sync.estimateRemainingMs
import com.ldstudio.micarassistant.data.sync.formatDurationMs
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import kotlinx.coroutines.delay

/** 同步进行中时每秒刷新一次当前时间，用于显示已用时长与预计剩余时间 */
@Composable
fun rememberSyncClock(active: Boolean): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active) {
        now = System.currentTimeMillis()
        while (active) {
            delay(1000L)
            now = System.currentTimeMillis()
        }
    }
    return now
}

/** 同步进度横幅：主界面顶栏下方展示，强调当前阶段、整体百分比与预计剩余 */
@Composable
fun SyncProgressBanner(
    sync: SyncUiState,
    now: Long,
    modifier: Modifier = Modifier
) {
    val c = LocalMicarColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = c.accentSoft,
        border = BorderStroke(1.dp, c.accent.copy(alpha = 0.35f))
    ) {
        SyncProgressContent(
            sync = sync,
            now = now,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
}

/**
 * 同步进度内容：阶段序号、当前阶段说明、进度条、阶段内计数、已用时间与预计剩余。
 * 用于主界面顶栏下方横幅与设置页同步卡片，长耗时同步时给出明确安抚与后台提示。
 */
@Composable
fun SyncProgressContent(
    sync: SyncUiState,
    now: Long,
    modifier: Modifier = Modifier
) {
    val c = LocalMicarColors.current
    val progress = sync.progress
    val fraction = progress.overall.coerceIn(0f, 1f)
    val elapsed = if (sync.startedAt > 0L) (now - sync.startedAt).coerceAtLeast(0L) else 0L
    val eta = estimateRemainingMs(progress, elapsed)
    val longRun = elapsed >= 20_000L || fraction >= 0.35f

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "正在同步",
                style = MaterialTheme.typography.labelLarge,
                color = c.accent,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = " · 第 ${progress.phaseNumber}/${progress.phaseCount} 阶段 · ${SyncPhases.label(sync.phase)}",
                style = MaterialTheme.typography.labelMedium,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${(fraction * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = c.accent,
                fontWeight = FontWeight.Bold
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(c.surface3)
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(3.dp))
                        .background(c.accent)
                )
            }
        }
        if (sync.message.isNotBlank()) {
            Text(
                text = sync.message,
                style = MaterialTheme.typography.bodySmall,
                color = c.text2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        val detail = buildString {
            if (progress.stepTotal > 0) append("阶段进度 ${progress.stepDone}/${progress.stepTotal} · ")
            append("已用 ${formatDurationMs(elapsed)}")
            when {
                eta != null -> append(" · 预计剩余约 ${formatDurationMs(eta)}")
                fraction >= 0.995f -> append(" · 即将完成")
                elapsed >= 5_000L -> append(" · 正在估算剩余时间")
            }
        }
        Text(
            text = detail,
            style = MaterialTheme.typography.labelSmall,
            color = c.muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (longRun) {
            Text(
                text = if (eta != null && eta >= 60_000L) {
                    "数据较多，预计还需几分钟；可切到后台等待，完成后会自动刷新数据"
                } else {
                    "同步耗时稍长，可切到后台等待，完成后会自动刷新数据"
                },
                style = MaterialTheme.typography.labelSmall,
                color = c.accent
            )
        }
    }
}
