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
                desc = "车辆、行程、轨迹、充电与统计只保存在本机应用私有目录，不上传云端或第三方服务器；无统计/广告 SDK，系统自动备份已关闭。"
            )
            AssuranceRow(
                badge = "加密",
                title = "登录凭据加密存储",
                desc = "小米账号凭据由 Android Keystore AES-GCM 加密，仅用于本机直连小米接口同步；不写入备份文件、日志或调试包。"
            )
            AssuranceRow(
                badge = "脱敏",
                title = "一键隐私模式",
                desc = "顶栏眼睛按钮可随时脱敏车牌与地址（如 皖A******、省市区****），仅影响界面显示，不改动本地数据与备份。"
            )
            AssuranceRow(
                badge = "调试",
                title = "调试信息导出前自动脱敏",
                desc = "调试 ZIP 打包前会把 token/cookie 仅保留长度、车牌保留前两位，手机号、身份证号、地址、坐标、VIN、高德 Key 等替换为 ****；本地日志仅保留最近 ${Constants.DIAG_RETENTION_DAYS} 天且有容量上限。可放心发给开发者定位问题。"
            )
        }
        if (showDebugNote) {
            Spacer(Modifier.height(8.dp))
            NoteText("遇到报错时可在「同步设置 → 调试信息」导出或分享 ZIP；文件仅在本机生成，导出时再次自动脱敏。")
        }
        if (showBackupTip) {
            Spacer(Modifier.height(8.dp))
            NoteText("卸载 App 会同时清除本地数据与日志，建议提前在设置中导出备份。")
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = "如仍担心包含不希望分享的内容，可先自行打开 ZIP 检查后再发送。",
            style = MaterialTheme.typography.labelSmall,
            color = c.muted
        )
    }
}
