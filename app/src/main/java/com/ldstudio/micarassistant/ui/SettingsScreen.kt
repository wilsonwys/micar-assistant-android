package com.ldstudio.micarassistant.ui

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.ArrowDropUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.ldstudio.micarassistant.R
import com.ldstudio.micarassistant.core.AppInfo
import com.ldstudio.micarassistant.core.Sources
import com.ldstudio.micarassistant.core.SyncPhases
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.ui.components.EmptyBox
import com.ldstudio.micarassistant.ui.components.ErrorBanner
import com.ldstudio.micarassistant.ui.components.FilterChipButton
import com.ldstudio.micarassistant.ui.components.InfoCard
import com.ldstudio.micarassistant.ui.components.InfoGrid
import com.ldstudio.micarassistant.ui.components.InfoItem
import com.ldstudio.micarassistant.ui.components.LoadingBox
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.PrimaryButton
import com.ldstudio.micarassistant.ui.components.SecondaryButton
import com.ldstudio.micarassistant.ui.components.SectionTitle
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import java.security.MessageDigest
import java.util.Locale

@Composable
fun SettingsScreen(
    state: AppUiState,
    vm: MainViewModel,
    onOpenRecords: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenTariff: () -> Unit
) {
    LaunchedEffect(Unit) { vm.ensureDashboard() }
    val c = LocalMicarColors.current
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val syncClock = rememberSyncClock(state.syncState.running)
    val settings = state.settings
    val dashboard = state.dashboard
    var amapKeyInput by remember(settings.amapKey) { mutableStateOf(settings.amapKey) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var clearConfirmInput by remember { mutableStateOf("") }
    var showSourceCounts by remember { mutableStateOf(false) }
    var showDebug by remember { mutableStateOf(false) }
    var showManualConfig by remember { mutableStateOf(false) }
    var showExportPassword by remember { mutableStateOf(false) }
    var exportPassword by remember { mutableStateOf("") }
    var pendingExportPassword by remember { mutableStateOf<String?>(null) }
    var importPassword by remember { mutableStateOf("") }
    val saveQr = rememberSaveQrAction { vm.saveQrToGallery() }
    val startQr = rememberQrStartAction(vm)
    val maxDialogHeight = (LocalConfiguration.current.screenHeightDp * 0.86f).dp

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) vm.exportTo(uri, pendingExportPassword)
        pendingExportPassword = null
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importFrom(uri)
    }

    LaunchedEffect(state.qr.scanned) {
        if (state.qr.scanned) vm.cancelQr()
    }
    LaunchedEffect(state.importPasswordPrompt) {
        if (state.importPasswordPrompt) importPassword = ""
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!state.globalError.isNullOrBlank()) {
            ErrorBanner(state.globalError)
        }
        if (!state.busyMessage.isNullOrBlank()) {
            MicarCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    androidx.compose.material3.CircularProgressIndicator(
                        color = c.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(state.busyMessage, style = MaterialTheme.typography.bodyMedium, color = c.text)
                }
            }
        }

        // 账号绑定
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("小米账号绑定")
            Spacer(Modifier.height(8.dp))
            InfoGrid(
                listOf(
                    InfoItem("绑定状态", if (state.bound) "已绑定" else "未绑定"),
                    InfoItem("登录态", if (state.bound) "本地加密存储" else if (state.hasLocalData) "仅查看本地数据" else "—")
                )
            )
            Spacer(Modifier.height(8.dp))
            NoteText(
                if (state.bound) {
                    "凭据使用 Android Keystore AES-GCM 加密后保存在本机，不进入备份文件、日志或 git。其他端重新扫码可能顶替 passToken，失效时在此重新绑定。"
                } else {
                    "当前未登录：本地历史数据仍可正常查看；重新扫码绑定后可继续同步新数据。凭据使用 Android Keystore AES-GCM 加密存储，不进入备份文件、日志或 git。"
                }
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton(
                    text = if (state.bound) "重新扫码绑定" else "扫码绑定",
                    onClick = startQr,
                    modifier = Modifier.weight(1f)
                )
                SecondaryButton(
                    text = "退出登录",
                    onClick = { vm.logout() },
                    enabled = state.bound,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                text = "手动配置设备",
                onClick = { showManualConfig = true },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            NoteText(
                "扫码成功后优先列出常用设备供选择；留空沿用上次设备号，仅首次无历史设备号时自动生成。" +
                    "非扫码手动配置需填写 deviceId 与 EUI；遇到登录、同步或其他功能报错时，可在「调试信息」中导出或分享脱敏调试 ZIP" +
                    "（含问题速览、同步进度与游标、接口限流追踪、字段快照、最近 3 天本地日志与异常堆栈；导出前自动脱敏）。"
            )
        }

        // 同步
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("同步设置")
            Spacer(Modifier.height(8.dp))
            InfoGrid(
                listOf(
                    InfoItem("最后同步", TimeUtil.formatSync(state.syncState.lastOk ?: dashboard?.cursor?.lastOk)),
                    InfoItem("当前阶段", SyncPhases.label(state.syncState.phase.ifBlank { dashboard?.cursor?.phase })),
                    InfoItem("原始记录", "${dashboard?.counts?.sumOf { it.second } ?: 0} 条")
                )
            )
            if (state.syncState.running) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = c.surface2
                ) {
                    SyncProgressContent(
                        sync = state.syncState,
                        now = syncClock,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)
                    )
                }
            }
            if (!state.syncState.lastError.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                ErrorBanner("同步异常：${state.syncState.lastError}")
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("自动同步", style = MaterialTheme.typography.titleMedium, color = c.text)
                    NoteText("使用 WorkManager 周期同步，系统省电策略下可能延后")
                }
                Switch(
                    checked = settings.autoSyncEnabled,
                    onCheckedChange = { vm.setAutoSyncEnabled(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = c.accentInk,
                        checkedTrackColor = c.accent,
                        uncheckedThumbColor = c.muted,
                        uncheckedTrackColor = c.surface3,
                        uncheckedBorderColor = c.border
                    )
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScrollCompat(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(15L to "15 分钟", 30L to "30 分钟", 60L to "1 小时", 180L to "3 小时", 360L to "6 小时").forEach { (min, label) ->
                    FilterChipButton(
                        text = label,
                        selected = settings.syncIntervalMinutes == min,
                        onClick = { vm.setSyncIntervalMinutes(min) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton(
                text = when {
                    state.syncState.running -> "同步中…"
                    !state.bound -> "扫码绑定后同步"
                    else -> "立即同步"
                },
                onClick = { if (!state.bound) startQr() else vm.syncNow() },
                enabled = !state.syncState.running,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            NoteText(
                "同步默认按请求间隔节流，每累计一批请求会主动暂停片刻；遇到接口限流会逐步降低请求频率并等待后自动重试。" +
                    "数据较多时顶部会显示阶段进度与预计剩余时间，可切到后台等待，完成后自动刷新。"
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(
                    text = "调试信息",
                    onClick = { showDebug = true },
                    modifier = Modifier.weight(1f)
                )
                SecondaryButton(
                    text = "原始记录浏览器",
                    onClick = onOpenRecords,
                    modifier = Modifier.weight(1f)
                )
            }
            if (!dashboard?.counts.isNullOrEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showSourceCounts = !showSourceCounts }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "各接口原始记录（${dashboard?.counts?.size ?: 0} 类）",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.text2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (showSourceCounts) "收起" else "展开",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.accent,
                        maxLines = 1
                    )
                    Icon(
                        imageVector = if (showSourceCounts) Icons.Outlined.ArrowDropUp else Icons.Outlined.ArrowDropDown,
                        contentDescription = null,
                        tint = c.accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (showSourceCounts) {
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        dashboard?.counts?.chunked(2)?.forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                row.forEach { (src, n) ->
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            src,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = c.muted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("$n", style = MaterialTheme.typography.labelSmall, color = c.text2, maxLines = 1)
                                    }
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // 数据与隐私
        PrivacyAssuranceCard(showBackupTip = false, showDebugNote = true)

        // 备份与数据
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("备份与数据")
            Spacer(Modifier.height(8.dp))
            NoteText("导出为与网页版兼容的 JSON 并压缩为 zip；可输入解压密码使用 AES-256 加密（留空则仅压缩不加密）。导入支持 zip（加密包会提示输入密码）与旧版 JSON，按 (source, biz_key) 幂等合并。")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(
                    text = "导出备份",
                    onClick = {
                        exportPassword = ""
                        showExportPassword = true
                    },
                    modifier = Modifier.weight(1f)
                )
                SecondaryButton(
                    text = "导入备份",
                    onClick = {
                        importLauncher.launch(
                            arrayOf(
                                "application/zip",
                                "application/x-zip-compressed",
                                "application/json",
                                "text/plain",
                                "*/*"
                            )
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                text = "清空本地数据",
                onClick = {
                    clearConfirmInput = ""
                    showClearConfirm = true
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 地图
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("地图设置")
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("显示地图", style = MaterialTheme.typography.titleMedium, color = c.text)
                    NoteText("关闭后行程与足迹页不显示地图")
                }
                Switch(
                    checked = settings.mapEnabled,
                    onCheckedChange = { vm.setMapEnabled(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = c.accentInk,
                        checkedTrackColor = c.accent,
                        uncheckedThumbColor = c.muted,
                        uncheckedTrackColor = c.surface3,
                        uncheckedBorderColor = c.border
                    )
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScrollCompat(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChipButton("高德公开瓦片（免 Key）", settings.mapProvider != "amap", { vm.setMapProvider("tiles") })
                FilterChipButton("高德官方 SDK + Key", settings.mapProvider == "amap", { vm.setMapProvider("amap") })
            }
            Spacer(Modifier.height(8.dp))
            if (settings.mapProvider == "amap") {
                NoteText("官方 SDK 需要在高德开放平台创建 Android 平台 Key，并绑定下方包名与 SHA1。Key 只保存在本机设置中。")
                Spacer(Modifier.height(6.dp))
                InfoCard("包名", context.packageName, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                InfoCard("签名 SHA1", signatureSha1(context), modifier = Modifier.fillMaxWidth(), maxLines = 2)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = amapKeyInput,
                    onValueChange = { amapKeyInput = it },
                    label = { Text("高德 Key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = c.accent,
                        unfocusedBorderColor = c.border,
                        focusedTextColor = c.text,
                        unfocusedTextColor = c.text,
                        cursorColor = c.accent,
                        focusedLabelColor = c.accent,
                        unfocusedLabelColor = c.muted
                    )
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = settings.amapPrivacyAgreed,
                        onCheckedChange = { vm.setAmapPrivacyAgreed(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = c.accentInk,
                            checkedTrackColor = c.accent,
                            uncheckedThumbColor = c.muted,
                            uncheckedTrackColor = c.surface3,
                            uncheckedBorderColor = c.border
                        )
                    )
                    Spacer(Modifier.height(1.dp))
                    Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                        Text("同意高德 SDK 隐私合规声明", style = MaterialTheme.typography.bodyMedium, color = c.text)
                        NoteText("启用官方 SDK 前需同意高德地图 SDK 的隐私政策；不同意则继续使用公开瓦片。")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton(
                        text = "保存 Key",
                        onClick = { vm.setAmapKey(amapKeyInput.trim()); vm.setMapProvider("amap") },
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryButton(
                        text = "清空 Key",
                        onClick = { amapKeyInput = ""; vm.setAmapKey("") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("轨迹回放", style = MaterialTheme.typography.titleMedium, color = c.text)
                    NoteText("在地图上沿轨迹逐点回放选中行程")
                }
                Switch(
                    checked = settings.replayEnabled,
                    onCheckedChange = { vm.setReplayEnabled(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = c.accentInk,
                        checkedTrackColor = c.accent,
                        uncheckedThumbColor = c.muted,
                        uncheckedTrackColor = c.surface3,
                        uncheckedBorderColor = c.border
                    )
                )
            }
        }

        // 电价设置
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("电价设置", meta = settings.tariff.summary())
            Spacer(Modifier.height(8.dp))
            NoteText("为慢充、快充分别配置分时时段与电价，作为充电记录估算电费的默认值；点击单条充电记录可设置实际电费，统计时实际电费优先。")
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                text = "配置分时电价",
                onClick = onOpenTariff,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 主题
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("外观主题")
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScrollCompat(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChipButton("跟随系统", settings.theme == "system", { vm.setTheme("system") })
                FilterChipButton("深色", settings.theme == "dark", { vm.setTheme("dark") })
                FilterChipButton("浅色", settings.theme == "light", { vm.setTheme("light") })
            }
        }

        // 关于
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("关于")
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_foreground),
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        contentScale = ContentScale.Fit
                    )
                }
                Spacer(Modifier.height(1.dp))
                Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(AppInfo.APP_NAME, style = MaterialTheme.typography.titleMedium, color = c.text)
                    Text("v${AppInfo.VERSION_NAME} (${AppInfo.VERSION_CODE})", style = MaterialTheme.typography.labelSmall, color = c.muted)
                }
                SecondaryButton(text = "关于与更新日志", onClick = onOpenAbout)
            }
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                text = "分享米车助手 APK",
                onClick = { vm.shareApk() },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            NoteText("通过系统分享面板发送当前安装包，文件名为「米车助手-v${AppInfo.VERSION_NAME}.apk」。")
        }

        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("免责声明")
            Spacer(Modifier.height(6.dp))
            NoteText(AppInfo.DISCLAIMER)
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showClearConfirm) {
        val confirmPhrase = "确认清空本地数据"
        val canClear = clearConfirmInput.trim() == confirmPhrase
        AlertDialog(
            onDismissRequest = {
                showClearConfirm = false
                clearConfirmInput = ""
            },
            containerColor = c.surface,
            title = { Text("清空本地数据", color = c.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "将删除全部已同步的原始记录、车辆快照与同步游标，保留小米账号绑定。此操作不可恢复，建议先导出备份。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.text2
                    )
                    Text(
                        "请输入「$confirmPhrase」以确认：",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.muted
                    )
                    OutlinedTextField(
                        value = clearConfirmInput,
                        onValueChange = { clearConfirmInput = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(confirmPhrase, color = c.muted) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = c.danger,
                            unfocusedBorderColor = c.border,
                            focusedTextColor = c.text,
                            unfocusedTextColor = c.text,
                            cursorColor = c.danger,
                            focusedLabelColor = c.danger,
                            unfocusedLabelColor = c.muted
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = canClear,
                    onClick = {
                        showClearConfirm = false
                        clearConfirmInput = ""
                        vm.clearData()
                    }
                ) {
                    Text(
                        "确认清空",
                        color = if (canClear) c.danger else c.muted.copy(alpha = 0.5f)
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    clearConfirmInput = ""
                }) { Text("取消", color = c.muted) }
            }
        )
    }

    if (state.qr.active || state.qr.qrUrl.isNotBlank() || !state.qr.error.isNullOrBlank()) {
        Dialog(
            onDismissRequest = { vm.cancelQr() },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 360.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = c.surface,
                border = BorderStroke(1.dp, c.border)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxDialogHeight)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "扫码绑定小米账号",
                        style = MaterialTheme.typography.titleLarge,
                        color = c.text,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(14.dp))
                    when {
                        state.qr.loading -> LoadingBox("正在获取二维码…")
                        state.qr.qrUrl.isNotBlank() && state.qr.error.isNullOrBlank() -> {
                            QrImageBox(qrUrl = state.qr.qrUrl)
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "用小米汽车 App 扫码并确认设备",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.muted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (!state.qr.error.isNullOrBlank()) {
                                Spacer(Modifier.height(8.dp))
                                ErrorBanner(state.qr.error)
                            }
                            Spacer(Modifier.height(12.dp))
                            SecondaryButton(
                                text = "保存二维码到相册",
                                onClick = saveQr,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (state.qr.error.isNullOrBlank() && state.qr.loginUrl.isNotBlank()) {
                                Spacer(Modifier.height(10.dp))
                                QrLoginLinkActions(
                                    loginUrl = state.qr.loginUrl,
                                    onOpen = { runCatching { uriHandler.openUri(state.qr.loginUrl) } }
                                )
                            }
                        }
                        !state.qr.error.isNullOrBlank() -> {
                            ErrorBanner(state.qr.error)
                            Spacer(Modifier.height(10.dp))
                            SecondaryButton(
                                text = "查看调试信息",
                                onClick = { showDebug = true },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        else -> NoteText("准备中…")
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SecondaryButton(
                            text = "关闭",
                            onClick = { vm.cancelQr() },
                            modifier = Modifier.weight(1f)
                        )
                        PrimaryButton(
                            text = "刷新二维码",
                            onClick = startQr,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    if (showDebug) {
        DebugInfoDialog(state = state, vm = vm, onDismiss = { showDebug = false })
    }
    if (showManualConfig) {
        ManualConfigDialog(state = state, vm = vm, onDismiss = { showManualConfig = false })
    }
    if (state.qr.awaitingDevice) {
        DeviceIdentityDialog(state = state, vm = vm, onDismiss = { vm.cancelQr() })
    }

    if (showExportPassword) {
        AlertDialog(
            onDismissRequest = {
                showExportPassword = false
                exportPassword = ""
            },
            containerColor = c.surface,
            title = { Text("导出备份", color = c.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "备份 JSON 会压缩为 zip 文件。设置解压密码后使用 AES-256 加密，导入时需要输入同一密码；留空则仅普通压缩、不加密。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.text2
                    )
                    OutlinedTextField(
                        value = exportPassword,
                        onValueChange = { exportPassword = it },
                        label = { Text("解压密码（可留空）") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = c.accent,
                            unfocusedBorderColor = c.border,
                            focusedTextColor = c.text,
                            unfocusedTextColor = c.text,
                            cursorColor = c.accent,
                            focusedLabelColor = c.accent,
                            unfocusedLabelColor = c.muted
                        )
                    )
                    NoteText("留空导出后不可再设置密码；如已填写请牢记，忘记密码将无法导入该备份。")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val pwd = exportPassword.takeIf { it.isNotBlank() }
                    showExportPassword = false
                    pendingExportPassword = pwd
                    exportPassword = ""
                    val name = "micar-backup-" + TimeUtil.todayCst().replace("-", "") + ".zip"
                    exportLauncher.launch(name)
                }) { Text(if (exportPassword.isNotBlank()) "加密导出" else "导出（不加密）", color = c.accent) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showExportPassword = false
                    exportPassword = ""
                }) { Text("取消", color = c.muted) }
            }
        )
    }

    if (state.importPasswordPrompt) {
        val busy = state.busyMessage != null
        AlertDialog(
            onDismissRequest = { if (!busy) vm.cancelImportPassword() },
            containerColor = c.surface,
            title = { Text("输入解压密码", color = c.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "该备份压缩包已加密，请输入导出时设置的解压密码。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.text2
                    )
                    if (!state.importPasswordError.isNullOrBlank()) {
                        ErrorBanner(state.importPasswordError)
                    }
                    OutlinedTextField(
                        value = importPassword,
                        onValueChange = { importPassword = it },
                        label = { Text("解压密码") },
                        singleLine = true,
                        enabled = !busy,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = c.accent,
                            unfocusedBorderColor = c.border,
                            focusedTextColor = c.text,
                            unfocusedTextColor = c.text,
                            cursorColor = c.accent,
                            focusedLabelColor = c.accent,
                            unfocusedLabelColor = c.muted
                        )
                    )
                    if (busy) NoteText("正在解密并导入…")
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = { vm.submitImportPassword(importPassword) }
                ) { Text("解压并导入", color = if (busy) c.muted.copy(alpha = 0.5f) else c.accent) }
            },
            dismissButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        importPassword = ""
                        vm.cancelImportPassword()
                    }
                ) { Text("取消", color = c.muted) }
            }
        )
    }
}

@Composable
private fun Modifier.horizontalScrollCompat(): Modifier = this.then(
    Modifier.horizontalScroll(rememberScrollState())
)

private fun signatureSha1(context: Context): String {
    return runCatching {
        val pm = context.packageManager
        val signature = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            info.signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            @Suppress("DEPRECATION")
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            info.signatures?.firstOrNull()
        }
        signature?.let {
            MessageDigest.getInstance("SHA-1").digest(it.toByteArray()).joinToString(":") { b ->
                String.format(Locale.US, "%02X", b)
            }
        } ?: "—"
    }.getOrDefault("—")
}
