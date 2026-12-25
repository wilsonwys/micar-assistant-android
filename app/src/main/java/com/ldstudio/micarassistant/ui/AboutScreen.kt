package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.ldstudio.micarassistant.ui.components.ListCard
import com.ldstudio.micarassistant.ui.components.ListMaxHeight
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.Pill
import com.ldstudio.micarassistant.ui.components.SectionTitle
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors

@Composable
fun AboutScreen() {
    val c = LocalMicarColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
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

        ListCard(
            title = "更新日志",
            meta = "共 ${AppInfo.changelog.size} 个版本" + if (AppInfo.changelog.size > 2) "，上下滑动查看" else ""
        ) {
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
        }

        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("免责声明")
            Spacer(Modifier.height(8.dp))
            NoteText(AppInfo.DISCLAIMER)
        }
        Spacer(Modifier.height(8.dp))
    }
}
