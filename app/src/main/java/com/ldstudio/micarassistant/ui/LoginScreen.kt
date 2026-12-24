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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ldstudio.micarassistant.R
import com.ldstudio.micarassistant.core.AppInfo
import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.ui.components.ErrorBanner
import com.ldstudio.micarassistant.ui.components.LoadingBox
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.PrimaryButton
import com.ldstudio.micarassistant.ui.components.SecondaryButton
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import kotlinx.coroutines.delay

@Composable
fun LoginScreen(state: AppUiState, vm: MainViewModel) {
    val c = LocalMicarColors.current
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val qr = state.qr
    var showDiag by remember { mutableStateOf(false) }
    val diagLines by Diag.lines.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(qr.expiresAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val remain = if (qr.expiresAt > 0) ((qr.expiresAt - now) / 1000).coerceAtLeast(0) else 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(c.accent),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(72.dp),
                contentScale = ContentScale.Fit
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(AppInfo.APP_NAME, style = MaterialTheme.typography.displaySmall, color = c.text, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text("小米汽车个人数据台账 · 本地存储", style = MaterialTheme.typography.bodyMedium, color = c.muted)
        Spacer(Modifier.height(22.dp))

        MicarCard(modifier = Modifier.fillMaxWidth()) {
            Text("扫码绑定小米账号", style = MaterialTheme.typography.titleLarge, color = c.text)
            Spacer(Modifier.height(8.dp))
            NoteText("1. 点击下方按钮生成登录二维码")
            NoteText("2. 打开手机上的「小米汽车」App 扫码，并确认登录设备")
            NoteText("3. 绑定成功后会自动开始同步车辆数据")
            Spacer(Modifier.height(14.dp))

            when {
                qr.scanned -> {
                    LoadingBox("绑定成功，正在同步数据…")
                }
                qr.loading -> {
                    LoadingBox("正在获取二维码…")
                }
                qr.qrUrl.isNotBlank() -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(220.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White)
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = qr.qrUrl,
                                contentDescription = "小米登录二维码",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "请用小米汽车 App 扫码 · 剩余 ${remain}s",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.muted
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "扫码后请在 App 内确认登录设备",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.data,
                            textAlign = TextAlign.Center
                        )
                        if (!qr.error.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            ErrorBanner(qr.error)
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PrimaryButton(text = "刷新二维码", onClick = { vm.startQr() })
                            SecondaryButton(text = "取消", onClick = { vm.cancelQr() })
                        }
                        if (qr.loginUrl.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            SecondaryButton(
                                text = "无法扫码？打开登录链接",
                                onClick = { runCatching { uriHandler.openUri(qr.loginUrl) } },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                else -> {
                    if (!qr.error.isNullOrBlank()) {
                        ErrorBanner(qr.error, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(10.dp))
                    }
                    PrimaryButton(
                        text = "生成登录二维码",
                        onClick = { vm.startQr() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            Text("关于数据与安全", style = MaterialTheme.typography.titleMedium, color = c.text)
            Spacer(Modifier.height(6.dp))
            NoteText(AppInfo.PRIVACY)
            Spacer(Modifier.height(6.dp))
            NoteText(AppInfo.DISCLAIMER)
        }
        Spacer(Modifier.height(12.dp))
        Text("v${AppInfo.VERSION_NAME}", style = MaterialTheme.typography.labelSmall, color = c.muted)
        Spacer(Modifier.height(8.dp))
        SecondaryButton(text = "诊断日志", onClick = { showDiag = true })

        if (showDiag) {
            AlertDialog(
                onDismissRequest = { showDiag = false },
                title = { Text("诊断日志（含敏感信息已脱敏）") },
                text = {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        SelectionContainer {
                            Text(
                                text = diagLines.joinToString("\n").ifBlank { "暂无日志" },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = c.text2
                            )
                        }
                    }
                },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(Diag.text()))
                        }) { Text("复制") }
                        TextButton(onClick = { showDiag = false }) { Text("关闭") }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { Diag.clear() }) { Text("清空") }
                }
            )
        }
    }
}
