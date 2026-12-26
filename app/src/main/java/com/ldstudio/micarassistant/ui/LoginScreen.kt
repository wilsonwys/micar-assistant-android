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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.R
import com.ldstudio.micarassistant.core.AppInfo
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
    val qr = state.qr
    var showDebug by remember { mutableStateOf(false) }
    val saveQr = rememberSaveQrAction { vm.saveQrToGallery() }
    val startQr = rememberQrStartAction(vm)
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
        Text("小米汽车个人数据台账，本地存储", style = MaterialTheme.typography.bodyMedium, color = c.muted)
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
                qr.qrUrl.isNotBlank() && qr.error.isNullOrBlank() -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        QrImageBox(qrUrl = qr.qrUrl)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "请用小米汽车 App 扫码，剩余 ${remain} 秒",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.muted
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "扫码后请在 App 内确认登录设备；切到小米汽车 App 时本应用会保持会话，请勿从最近任务划掉",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.data,
                            textAlign = TextAlign.Center
                        )
                        if (!qr.error.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            ErrorBanner(qr.error)
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SecondaryButton(
                                text = "保存二维码",
                                onClick = saveQr,
                                modifier = Modifier.weight(1f)
                            )
                            PrimaryButton(
                                text = "刷新二维码",
                                onClick = startQr,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton(
                            text = "取消",
                            onClick = { vm.cancelQr() },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (qr.error.isNullOrBlank() && qr.loginUrl.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            QrLoginLinkActions(
                                loginUrl = qr.loginUrl,
                                onOpen = { runCatching { uriHandler.openUri(qr.loginUrl) } }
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
                        text = if (!qr.error.isNullOrBlank()) "刷新二维码" else "生成登录二维码",
                        onClick = startQr,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        PrivacyAssuranceCard(title = "数据与隐私说明")
        Spacer(Modifier.height(12.dp))
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            Text("免责声明", style = MaterialTheme.typography.titleMedium, color = c.text)
            Spacer(Modifier.height(6.dp))
            NoteText(AppInfo.DISCLAIMER)
            Spacer(Modifier.height(6.dp))
            NoteText("详细隐私说明与更新日志可在设置 → 关于与更新日志查看。")
        }
        Spacer(Modifier.height(12.dp))
        Text("v${AppInfo.VERSION_NAME}", style = MaterialTheme.typography.labelSmall, color = c.muted)
        Spacer(Modifier.height(4.dp))
        NoteText("遇到登录/同步问题可查看调试信息；导出或分享前会自动脱敏，文件可放心发给开发者排查。")
        Spacer(Modifier.height(8.dp))
        SecondaryButton(text = "调试信息", onClick = { showDebug = true })

        if (showDebug) {
            DebugInfoDialog(state = state, vm = vm, onDismiss = { showDebug = false })
        }
        if (state.qr.awaitingDevice) {
            DeviceIdentityDialog(state = state, vm = vm, onDismiss = { vm.cancelQr() })
        }
    }
}
