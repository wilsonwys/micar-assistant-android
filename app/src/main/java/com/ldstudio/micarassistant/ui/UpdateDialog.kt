package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.ldstudio.micarassistant.core.AppInfo
import com.ldstudio.micarassistant.domain.UpdateInfo
import com.ldstudio.micarassistant.ui.components.Pill
import com.ldstudio.micarassistant.ui.components.PrimaryButton
import com.ldstudio.micarassistant.ui.components.SecondaryButton
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors

/**
 * 发现新版本弹框：样式与 App 卡片一致（卡片渐变、细描边、强调色），自动跟随深浅色主题。
 * 底部操作：忽略本次更新（本版本不再提醒）/ 下次提醒（次日再检查并提醒）/ 更新（打开 GitHub Release 页）。
 */
@Composable
fun UpdateDialog(
    info: UpdateInfo,
    onIgnore: () -> Unit,
    onSnooze: () -> Unit,
    onUpdate: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = LocalMicarColors.current
    val shape = RoundedCornerShape(24.dp)
    val notes = info.notes.trim().ifBlank { "修复问题并优化体验" }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Brush.verticalGradient(listOf(c.cardTop, c.cardBottom)))
                .border(1.dp, c.border, shape)
                .padding(horizontal = 18.dp, vertical = 18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.accentSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SystemUpdate,
                        contentDescription = null,
                        tint = c.accent,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "发现新版本",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = c.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "新版本 v${info.version} 已发布",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill("当前 v${AppInfo.VERSION_NAME}", c.muted, c.surface2)
                Spacer(Modifier.width(6.dp))
                Pill("最新 v${info.version}", c.accent, c.accentSoft)
                if (info.simulated) {
                    Spacer(Modifier.width(6.dp))
                    Pill("模拟预览", c.muted, c.surface2)
                }
            }

            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(c.border)
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "更新内容",
                style = MaterialTheme.typography.titleSmall,
                color = c.text
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.surface2)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Text(
                    text = notes,
                    style = MaterialTheme.typography.bodySmall.copy(
                        lineHeight = 20.sp,
                        fontSize = 13.sp
                    ),
                    color = c.text2
                )
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SecondaryButton(
                    text = "忽略本次更新",
                    onClick = onIgnore,
                    modifier = Modifier.weight(1f)
                )
                SecondaryButton(
                    text = "下次提醒",
                    onClick = onSnooze,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            PrimaryButton(
                text = "更新",
                onClick = onUpdate,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
