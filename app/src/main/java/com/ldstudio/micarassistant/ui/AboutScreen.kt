package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.ArrowDropUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.R
import com.ldstudio.micarassistant.core.AppInfo
import com.ldstudio.micarassistant.ui.components.InfoGrid
import com.ldstudio.micarassistant.ui.components.InfoItem
import com.ldstudio.micarassistant.ui.components.ListMaxHeight
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.Pill
import com.ldstudio.micarassistant.ui.components.SecondaryButton
import com.ldstudio.micarassistant.ui.components.SectionTitle
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors

@Composable
fun AboutScreen(
    onShareApk: () -> Unit = {},
    checkingUpdate: Boolean = false,
    onCheckUpdate: () -> Unit = {}
) {
    val c = LocalMicarColors.current
    var showChangelog by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_foreground),
                        contentDescription = null,
                        modifier = Modifier.size(54.dp),
                        contentScale = ContentScale.Fit
                    )
                }
                Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(AppInfo.APP_NAME, style = MaterialTheme.typography.headlineSmall, color = c.text, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(2.dp))
                    Text("v${AppInfo.VERSION_NAME}（build ${AppInfo.VERSION_CODE}）", style = MaterialTheme.typography.bodySmall, color = c.muted)
                    Spacer(Modifier.height(2.dp))
                    Text(AppInfo.PACKAGE_NAME, style = MaterialTheme.typography.labelSmall, color = c.muted)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("本地存储", c.accent, c.accentSoft)
                Pill("只读模式", c.text2, c.surface2)
                Pill("非官方工具", c.warn, c.warn.copy(alpha = 0.14f))
            }
        }

        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("应用介绍")
            Spacer(Modifier.height(8.dp))
            NoteText(AppInfo.INTRO)
            Spacer(Modifier.height(8.dp))
            NoteText(AppInfo.FEATURE_SUMMARY)
        }

        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("隐私与安全")
            Spacer(Modifier.height(8.dp))
            NoteText(AppInfo.PRIVACY)
        }

        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("版本信息")
            Spacer(Modifier.height(8.dp))
            InfoGrid(
                listOf(
                    InfoItem("版本号", AppInfo.VERSION_NAME),
                    InfoItem("版本码", AppInfo.VERSION_CODE.toString()),
                    InfoItem("数据来源", "小米汽车接口（直连）"),
                    InfoItem("数据位置", "本机 Room 数据库")
                )
            )
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                text = "分享米车助手 APK",
                onClick = onShareApk,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            SecondaryButton(
                text = if (checkingUpdate) "正在检查更新…" else "检查更新",
                onClick = onCheckUpdate,
                enabled = !checkingUpdate,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            NoteText("分享当前安装包：米车助手-v${AppInfo.VERSION_NAME}.apk；检查更新会读取 GitHub 最新正式版，有新版本时弹出更新提示。")
        }

        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("免责声明")
            Spacer(Modifier.height(8.dp))
            NoteText(AppInfo.DISCLAIMER)
        }

        // 更新日志放在关于页最下方，默认收起，点击后展开
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showChangelog = !showChangelog }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "更新日志",
                        style = MaterialTheme.typography.titleMedium,
                        color = c.text
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "共 ${AppInfo.changelog.size} 个版本 · 点击${if (showChangelog) "收起" else "展开"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.muted
                    )
                }
                Spacer(Modifier.height(1.dp))
                Icon(
                    imageVector = if (showChangelog) Icons.Outlined.ArrowDropUp else Icons.Outlined.ArrowDropDown,
                    contentDescription = null,
                    tint = c.accent,
                    modifier = Modifier.size(24.dp)
                )
            }
            if (showChangelog) {
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = ListMaxHeight)
                        .verticalScroll(rememberScrollState())
                ) {
                    AppInfo.changelog.forEachIndexed { idx, entry ->
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "v${entry.version}",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = c.text,
                                    fontWeight = FontWeight.Bold
                                )
                                Pill(entry.date, c.muted, c.surface2)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "commit ${entry.commit}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = c.accent
                            )
                            Spacer(Modifier.height(6.dp))
                            entry.changes.forEach { change ->
                                Row(modifier = Modifier.padding(vertical = 2.dp)) {
                                    Text("· ", color = c.accent, style = MaterialTheme.typography.bodyMedium)
                                    Text(change, style = MaterialTheme.typography.bodyMedium, color = c.text2)
                                }
                            }
                            if (idx < AppInfo.changelog.lastIndex) {
                                Spacer(Modifier.height(12.dp))
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
