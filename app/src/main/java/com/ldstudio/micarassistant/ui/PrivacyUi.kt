package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.core.Constants
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.SectionTitle
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors

@Composable
private fun AssuranceRow(badge: String, title: String, desc: String) {
    val c = LocalMicarColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(c.accentSoft)
                .padding(horizontal = 7.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall,
                color = c.accent,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = c.text
            )
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = c.muted
            )
        }
    }
}

/**
 * 数据与隐私说明卡片：以要点形式说明本地离线保存、凭据加密、隐私模式与调试信息脱敏，
 * 让用户放心；登录页与设置页共用。
 */
@Composable
fun PrivacyAssuranceCard(
    modifier: Modifier = Modifier,
    title: String = "数据与隐私",
    showBackupTip: Boolean = true,
    showDebugNote: Boolean = false
) {
    val c = LocalMicarColors.current
    MicarCard(modifier = modifier.fillMaxWidth()) {
        SectionTitle(title)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            AssuranceRow(
                badge = "本机",
                title = "数据本地离线保存",
                desc = "数据仅存本机私有目录，不上传云端；无统计/广告 SDK，备份已关闭。"
            )
            AssuranceRow(
                badge = "加密",
                title = "登录凭据加密存储",
                desc = "凭据用 Android Keystore AES-GCM 加密，仅本机同步使用，不入备份与日志。"
            )
            AssuranceRow(
                badge = "脱敏",
                title = "一键隐私模式",
                desc = "顶栏眼睛按钮一键脱敏车牌与地址，仅改显示，不动数据。"
            )
            AssuranceRow(
                badge = "调试",
                title = "调试信息导出前自动脱敏",
                desc = "导出前脱敏 token、车牌、手机号、地址、坐标、VIN 等；备份导出可选脱敏分析版（不可导入恢复）；日志仅留最近 ${Constants.DIAG_RETENTION_DAYS} 天。"
            )
        }
        if (showDebugNote) {
            Spacer(Modifier.height(8.dp))
            NoteText("报错可在「同步设置 → 调试信息」导出脱敏 ZIP。")
        }
        if (showBackupTip) {
            Spacer(Modifier.height(8.dp))
            NoteText("卸载会清除本地数据与日志，请先导出备份。")
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = "不放心可先打开 ZIP 检查后再发送。",
            style = MaterialTheme.typography.labelSmall,
            color = c.muted
        )
    }
}
