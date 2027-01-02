package com.ldstudio.micarassistant.ui

import android.Manifest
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.ldstudio.micarassistant.R
import com.ldstudio.micarassistant.core.AppInfo
import com.ldstudio.micarassistant.core.KeepAliveSupport
import com.ldstudio.micarassistant.core.Sources
import com.ldstudio.micarassistant.core.SyncPhases
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.core.VehicleNotifications
import com.ldstudio.micarassistant.domain.AlertCategory
import com.ldstudio.micarassistant.domain.RealtimePolicy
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
private fun SettingsSwitchRow(
    title: String,
    desc: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    val c = LocalMicarColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) c.text else c.muted
            )
            NoteText(desc)
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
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

private fun formatSyncInterval(minutes: Long): String = when {
    minutes >= 60 && minutes % 60 == 0L -> "${minutes / 60} 小时"
    minutes >= 60 -> "${minutes / 60} 小时 ${minutes % 60} 分钟"
    else -> "$minutes 分钟"
}

/** 周期标题行：显示「刷新间隔 3秒」这类当前生效值，数值部分强调显示 */
@Composable
private fun IntervalCaption(label: String, value: Long, unit: String): AnnotatedString {
    val c = LocalMicarColors.current
    return buildAnnotatedString {
        withStyle(SpanStyle(color = c.muted)) { append("$label ") }
        withStyle(SpanStyle(color = c.text, fontWeight = FontWeight.SemiBold)) { append("$value") }
        withStyle(SpanStyle(color = c.muted)) { append(unit) }
    }
}

@Composable
fun SettingsScreen(
    state: AppUiState,
    vm: MainViewModel,
    onOpenRecords: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenDevTools: () -> Unit = {},
    checkingUpdate: Boolean = false,
    onCheckUpdate: () -> Unit = {}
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
    var versionTapCount by remember { mutableStateOf(0) }
    var versionTapAt by remember { mutableStateOf(0L) }
    var showManualConfig by remember { mutableStateOf(false) }
    // 输入框始终回显当前生效间隔；切换预设、应用自定义值或恢复设置后同步刷新
    var customSyncInput by remember(settings.syncIntervalMinutes) { mutableStateOf(settings.syncIntervalMinutes.toString()) }
    var customRealtimeInput by remember(settings.realtimeIntervalSeconds) { mutableStateOf(settings.realtimeIntervalSeconds.toString()) }
    var notifGranted by remember { mutableStateOf(KeepAliveSupport.notificationsGranted(context)) }
    var batteryIgnored by remember { mutableStateOf(KeepAliveSupport.isIgnoringBatteryOptimizations(context)) }
    var headsUpGranted by remember { mutableStateOf(VehicleNotifications.headsUpAllowed(context)) }
    var pendingHeadsUp by remember { mutableStateOf(false) }
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        notifGranted = KeepAliveSupport.notificationsGranted(context)
        headsUpGranted = VehicleNotifications.headsUpAllowed(context)
        if (pendingHeadsUp) {
            pendingHeadsUp = false
            if (notifGranted) KeepAliveSupport.openHeadsUpSettings(context)
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notifGranted = KeepAliveSupport.notificationsGranted(context)
                headsUpGranted = VehicleNotifications.headsUpAllowed(context)
                batteryIgnored = KeepAliveSupport.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    fun requestNotificationAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            KeepAliveSupport.openNotificationSettings(context)
        }
    }
    fun requestHeadsUpAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingHeadsUp = true
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!notifGranted) {
            KeepAliveSupport.openNotificationSettings(context)
        } else {
            KeepAliveSupport.openHeadsUpSettings(context)
        }
    }
    var showExportPassword by remember { mutableStateOf(false) }
    var exportPassword by remember { mutableStateOf("") }
    var exportSanitized by remember { mutableStateOf(false) }
    var pendingExportPassword by remember { mutableStateOf<String?>(null) }
    var pendingExportSanitized by remember { mutableStateOf(false) }
    var importPassword by remember { mutableStateOf("") }
    val saveQr = rememberSaveQrAction { vm.saveQrToGallery() }
    val startQr = rememberQrStartAction(vm)
    val maxDialogHeight = (LocalConfiguration.current.screenHeightDp * 0.86f).dp

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) vm.exportTo(uri, pendingExportPassword, pendingExportSanitized)
        pendingExportPassword = null
        pendingExportSanitized = false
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
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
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
                    "凭据本机加密保存，不进入备份与日志；其他端扫码可能顶替登录态。"
                } else {
                    "未登录也可查看本地数据，扫码后恢复同步；凭据仅本机加密保存。"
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
            NoteText("扫码后选择常用设备；留空沿用上次设备号。手动配置需填 deviceId 与 EUI，报错可在「调试信息」导出脱敏 ZIP。")
        }

        // 同步
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("同步设置")
            Spacer(Modifier.height(8.dp))
            InfoGrid(
                listOf(
                    InfoItem("最后同步", fmtShortDateTime(state.syncState.lastOk ?: dashboard?.cursor?.lastOk)),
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
                    NoteText("周期同步，省电策略下可能延后")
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
            Text(
                IntervalCaption("自动同步周期", settings.syncIntervalMinutes, "分钟"),
                style = MaterialTheme.typography.labelMedium
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScrollCompat(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    15L to "15 分钟", 30L to "30 分钟", 60L to "1 小时", 120L to "2 小时",
                    180L to "3 小时", 360L to "6 小时", 720L to "12 小时", 1440L to "24 小时"
                ).forEach { (min, label) ->
                    FilterChipButton(
                        text = label,
                        selected = settings.syncIntervalMinutes == min,
                        onClick = { vm.setSyncIntervalMinutes(min) }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = customSyncInput,
                    onValueChange = { customSyncInput = it.filter { ch -> ch.isDigit() }.take(5) },
                    label = { Text("自定义分钟") },
                    placeholder = { Text("15–1440", color = c.muted) },
                    suffix = { Text("分钟", color = c.muted) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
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
                SecondaryButton(
                    text = "应用",
                    enabled = customSyncInput.isNotBlank(),
                    onClick = {
                        val v = customSyncInput.trim().toLongOrNull()
                        if (v == null || v !in RealtimePolicy.SYNC_MIN_INTERVAL_MINUTES..RealtimePolicy.SYNC_MAX_INTERVAL_MINUTES) {
                            vm.notify("请输入 ${RealtimePolicy.SYNC_MIN_INTERVAL_MINUTES}–${RealtimePolicy.SYNC_MAX_INTERVAL_MINUTES} 分钟")
                        } else {
                            vm.setSyncIntervalMinutes(v)
                        }
                    }
                )
            }
            Spacer(Modifier.height(4.dp))
            NoteText("当前每 ${formatSyncInterval(settings.syncIntervalMinutes)} 全量同步；系统后台任务最低 15 分钟，最长 24 小时。")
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
            NoteText("请求自动节流、限流后等待重试；进度可切后台等待。")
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

        // 实时状态
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("实时状态")
            Spacer(Modifier.height(8.dp))
            SettingsSwitchRow(
                title = "实时状态轮询",
                desc = "一次请求全部车况 iid（含电量、车速、门窗、胎压、空调与哨兵等），不触发全量同步",
                checked = settings.realtimeEnabled,
                onCheckedChange = { vm.setRealtimeEnabled(it) }
            )
            Spacer(Modifier.height(8.dp))
            Text(
                IntervalCaption("刷新间隔", settings.realtimeIntervalSeconds, "秒"),
                style = MaterialTheme.typography.labelMedium
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScrollCompat(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    1L to "1 秒", 5L to "5 秒", 10L to "10 秒", 30L to "30 秒",
                    60L to "1 分钟", 300L to "5 分钟", 600L to "10 分钟"
                ).forEach { (sec, label) ->
                    FilterChipButton(
                        text = label,
                        selected = settings.realtimeIntervalSeconds == sec,
                        onClick = { vm.setRealtimeIntervalSeconds(sec) }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = customRealtimeInput,
                    onValueChange = { customRealtimeInput = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text("自定义秒数") },
                    placeholder = { Text("1–3600", color = c.muted) },
                    suffix = { Text("秒", color = c.muted) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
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
                SecondaryButton(
                    text = "应用",
                    enabled = customRealtimeInput.isNotBlank(),
                    onClick = {
                        val v = customRealtimeInput.trim().toLongOrNull()
                        if (v == null || v !in RealtimePolicy.MIN_INTERVAL_SECONDS..RealtimePolicy.MAX_INTERVAL_SECONDS) {
                            vm.notify("请输入 ${RealtimePolicy.MIN_INTERVAL_SECONDS}–${RealtimePolicy.MAX_INTERVAL_SECONDS} 秒")
                        } else {
                            vm.setRealtimeIntervalSeconds(v)
                        }
                    }
                )
            }
            Spacer(Modifier.height(8.dp))
            InfoGrid(
                listOf(
                    InfoItem(
                        "最近刷新",
                        fmtShortDateTimeWithSeconds(state.realtime.lastSuccessAt ?: state.status?.timestamp)
                    ),
                    InfoItem(
                        "轮询状态",
                        when {
                            !settings.realtimeEnabled -> "已关闭"
                            state.realtime.polling -> "刷新中…"
                            !state.realtime.lastError.isNullOrBlank() -> "异常"
                            state.realtime.lastSuccessAt != null -> "正常"
                            else -> "等待刷新"
                        }
                    ),
                    InfoItem(
                        "生效周期",
                        "${state.realtime.effectiveIntervalSeconds} 秒" +
                            if (settings.realtimeEnabled && state.realtime.inBackground) "（后台）" else ""
                    )
                )
            )
            if (!state.realtime.lastError.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                ErrorBanner("实时刷新异常：${state.realtime.lastError}")
            }
            Spacer(Modifier.height(6.dp))
            NoteText("最低 1 秒；一次请求全部车况 iid，所有实时状态卡片同步刷新。切到后台后自动按设置值与 60 秒取较大值轮询，回到前台恢复设置值。频率越高越耗电与流量，遇接口限流会自动退避。检测到 D 档→P 档或充电口关闭时，会自动补拉行程/充电数据。")
        }

        // 异常提醒
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("车辆异常提醒")
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("通知权限", style = MaterialTheme.typography.titleMedium, color = c.text)
                    NoteText(if (notifGranted) "已授予，可接收异常提醒" else "未授予，异常提醒不会显示")
                }
                SecondaryButton(
                    text = if (notifGranted) "通知设置" else "授权通知",
                    onClick = { requestNotificationAccess() }
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("悬浮通知权限", style = MaterialTheme.typography.titleMedium, color = c.text)
                    NoteText(
                        when {
                            !notifGranted -> "未授予通知权限，无法发送提醒"
                            headsUpGranted -> "已开启，异常提醒将以悬浮通知弹出"
                            else -> "未开启，异常提醒将以普通通知显示"
                        }
                    )
                }
                SecondaryButton(
                    text = if (headsUpGranted) "悬浮通知设置" else "申请悬浮通知",
                    onClick = { requestHeadsUpAccess() }
                )
            }
            Spacer(Modifier.height(8.dp))
            SettingsSwitchRow(
                title = "异常通知总开关",
                desc = "未锁车、门舱/车窗未关、胎压异常时发送通知",
                checked = settings.notifyEnabled,
                onCheckedChange = { checked ->
                    vm.setNotifyEnabled(checked)
                    if (checked && !notifGranted) requestNotificationAccess()
                }
            )
            Spacer(Modifier.height(4.dp))
            SettingsSwitchRow(
                title = "未锁车",
                desc = "驻车解锁持续超过 5 分钟",
                checked = settings.notifyLock,
                enabled = settings.notifyEnabled,
                onCheckedChange = { vm.setNotifyCategory(AlertCategory.LOCK, it) }
            )
            SettingsSwitchRow(
                title = "车门/舱盖未关",
                desc = "前备箱或后备箱打开超过 3 分钟",
                checked = settings.notifyDoor,
                enabled = settings.notifyEnabled,
                onCheckedChange = { vm.setNotifyCategory(AlertCategory.DOOR, it) }
            )
            SettingsSwitchRow(
                title = "车窗未关",
                desc = "驻车车窗打开超过 5 分钟",
                checked = settings.notifyWindow,
                enabled = settings.notifyEnabled,
                onCheckedChange = { vm.setNotifyCategory(AlertCategory.WINDOW, it) }
            )
            SettingsSwitchRow(
                title = "胎压异常",
                desc = "任一胎压低于 230 kPa 持续 10 秒",
                checked = settings.notifyTire,
                enabled = settings.notifyEnabled,
                onCheckedChange = { vm.setNotifyCategory(AlertCategory.TIRE, it) }
            )
            Spacer(Modifier.height(4.dp))
            NoteText("同一异常只在达到阈值时提醒一次，状态恢复后自动消失；关闭总开关或对应分类后不再提醒。")
        }

        // 后台保活
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("后台保活")
            Spacer(Modifier.height(8.dp))
            SettingsSwitchRow(
                title = "后台保活",
                desc = "使用前台服务常驻，保持实时轮询与异常提醒；会增加耗电",
                checked = settings.keepAliveEnabled,
                onCheckedChange = { checked ->
                    vm.setKeepAliveEnabled(checked)
                    if (checked && !notifGranted) requestNotificationAccess()
                }
            )
            Spacer(Modifier.height(8.dp))
            InfoGrid(
                listOf(
                    InfoItem("电池优化", if (batteryIgnored) "已忽略" else "未忽略"),
                    InfoItem("通知权限", if (notifGranted) "已授予" else "未授予"),
                    InfoItem("悬浮通知", if (headsUpGranted) "已开启" else "未开启")
                )
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(
                    text = "忽略电池优化",
                    onClick = { KeepAliveSupport.requestIgnoreBatteryOptimization(context) },
                    modifier = Modifier.weight(1f)
                )
                SecondaryButton(
                    text = "自启动设置",
                    onClick = { KeepAliveSupport.openAutoStartSettings(context) },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(6.dp))
            NoteText("各机型自启动/后台无限制入口不同，若无法跳转请到系统应用详情中手动允许；开启保活并允许自启动、忽略电池优化后，后台提醒更可靠。")
        }

        // 数据与隐私
        PrivacyAssuranceCard(showBackupTip = false, showDebugNote = true)

        // 备份与数据
        MicarCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("备份与数据")
            Spacer(Modifier.height(8.dp))
            NoteText("导出 zip（可选密码加密），含全部记录与本地设置（电价、实际电费、图标、布局等，不含登录凭据）；导出时可选择是否脱敏（脱敏版仅供开发者分析，不能导入恢复）；导入按记录去重合并并恢复设置。")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(
                    text = "导出备份",
                    onClick = {
                        exportPassword = ""
                        exportSanitized = false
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
                    NoteText("关闭后不显示行程与足迹地图")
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
                NoteText("需创建高德 Android Key 并绑定下方包名与 SHA1；Key 仅存本机。")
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
                        NoteText("启用前需同意高德 SDK 隐私声明，否则用公开瓦片。")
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
                    NoteText("沿轨迹逐点回放选中行程")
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
                        painter = painterResource(R.drawable.ic_launcher_new_preview),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
                Spacer(Modifier.height(1.dp))
                Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(AppInfo.APP_NAME, style = MaterialTheme.typography.titleMedium, color = c.text)
                    Text(
                        "v${AppInfo.VERSION_NAME} (${AppInfo.VERSION_CODE})",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.muted,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                val now = System.currentTimeMillis()
                                if (now - versionTapAt > 1500L) versionTapCount = 0
                                versionTapAt = now
                                versionTapCount++
                                if (versionTapCount >= 5) {
                                    versionTapCount = 0
                                    onOpenDevTools()
                                } else if (versionTapCount == 3) {
                                    vm.notify("再点 ${5 - versionTapCount} 次打开开发者调试")
                                }
                            }
                            .padding(vertical = 2.dp, horizontal = 2.dp)
                    )
                }
                SecondaryButton(text = "关于与更新日志", onClick = onOpenAbout)
            }
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                text = "分享米车助手 APK",
                onClick = { vm.shareApk() },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            SecondaryButton(
                text = if (checkingUpdate) "正在检查更新…" else "检查更新",
                onClick = onCheckUpdate,
                enabled = !checkingUpdate,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            NoteText("系统分享当前安装包：米车助手-v${AppInfo.VERSION_NAME}.apk；检查更新会读取 GitHub 最新正式版，有新版本时弹出更新提示。")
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
                        "将清除全部本地同步数据与游标，保留账号绑定；不可恢复，建议先导出备份。",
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
                        "压缩为 zip，含全部记录与本地设置（不含登录凭据）；可设解压密码（AES-256），留空不加密。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.text2
                    )
                    SettingsSwitchRow(
                        title = "脱敏导出",
                        desc = if (exportSanitized) {
                            "仅用于提供给开发者分析问题，不能导入恢复"
                        } else {
                            "关闭：导出可再次导入恢复的完整备份"
                        },
                        checked = exportSanitized,
                        onCheckedChange = { exportSanitized = it }
                    )
                    if (exportSanitized) {
                        NoteText(
                            "脱敏内容：车牌保留省份与字母；VIN、车架标识、设备号、车辆与用户标识匿名化；" +
                                "行程地址仅保留省市区；轨迹与起终点坐标平移为相对位置；停车位与实时定位隐藏；" +
                                "高德 Key 隐藏。里程、时长、速度、能耗等分析字段保留。"
                        )
                    }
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
                    NoteText("密码遗忘无法恢复导入，请牢记")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val pwd = exportPassword.takeIf { it.isNotBlank() }
                    val masked = exportSanitized
                    showExportPassword = false
                    pendingExportPassword = pwd
                    pendingExportSanitized = masked
                    exportPassword = ""
                    exportSanitized = false
                    val date = TimeUtil.todayCst().replace("-", "")
                    val name = if (masked) "micar-backup-masked-$date.zip" else "micar-backup-$date.zip"
                    exportLauncher.launch(name)
                }) {
                    Text(
                        when {
                            exportSanitized -> "导出脱敏备份"
                            exportPassword.isNotBlank() -> "加密导出"
                            else -> "导出（不加密）"
                        },
                        color = c.accent
                    )
                }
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
                        "请输入导出时设置的解压密码",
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
