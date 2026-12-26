package com.ldstudio.micarassistant.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.ldstudio.micarassistant.ui.components.ErrorBanner
import com.ldstudio.micarassistant.ui.components.PrimaryButton
import com.ldstudio.micarassistant.ui.components.SecondaryButton
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors

/** 二维码图片容器：白底、圆角、居中适配，登录页与设置页扫码弹窗共用 */
@Composable
fun QrImageBox(qrUrl: String, modifier: Modifier = Modifier, size: Dp = 220.dp) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = qrUrl,
            contentDescription = "小米登录二维码",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit
        )
    }
}

/** 无法扫码时的链接登录入口：打开登录链接 / 复制链接到其他设备打开 */
@Composable
fun QrLoginLinkActions(
    loginUrl: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (loginUrl.isBlank()) return
    val c = LocalMicarColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "无法扫码？可在浏览器打开登录链接，或复制链接到其他设备打开",
            style = MaterialTheme.typography.bodySmall,
            color = c.muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SecondaryButton(
                text = "打开登录链接",
                onClick = onOpen,
                modifier = Modifier.weight(1f)
            )
            SecondaryButton(
                text = "复制链接",
                onClick = {
                    clipboard.setText(AnnotatedString(loginUrl))
                    Toast.makeText(context, "登录链接已复制", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * 统一扫码入口：Android 13+ 先按需申请通知权限（拒绝也不阻断），再启动扫码会话。
 * 点击回调仍在前台执行，保证前台保活服务能从界面操作时启动。
 */
@Composable
fun rememberQrStartAction(vm: MainViewModel): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        vm.startQr()
    }
    return {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            vm.startQr()
        }
    }
}

/** 保存二维码到相册：Android 10+ 直接写入 MediaStore；Android 8/9 先申请存储权限 */
@Composable
fun rememberSaveQrAction(onSave: () -> Unit): () -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (pending) {
            pending = false
            if (granted) {
                onSave()
            } else {
                Toast.makeText(context, "未授予存储权限，无法保存到相册", Toast.LENGTH_SHORT).show()
            }
        }
    }
    return {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            onSave()
        } else {
            pending = true
            launcher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
}

/**
 * 扫码成功后的设备身份选择弹窗：
 * 优先列出账号常用设备（选择与当前登录小米汽车 App 一致的手机），否则手动填写抓包得到的 deviceId；
 * 留空则沿用上次设备号，仅在没有历史设备号时才使用本次生成的设备号。
 */
@Composable
fun DeviceIdentityDialog(
    state: AppUiState,
    vm: MainViewModel,
    onDismiss: () -> Unit
) {
    val c = LocalMicarColors.current
    val qr = state.qr
    var manualDeviceId by remember { mutableStateOf(state.settings.loginDeviceId) }
    val busy = qr.deviceListLoading
    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = c.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, c.border)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("选择登录设备身份", style = MaterialTheme.typography.titleMedium, color = c.text)
                Spacer(Modifier.height(6.dp))
                Text(
                    "请选择当前登录小米汽车 App 的那台手机，以同一设备身份绑定，避免互相挤下线。若列表未带出，可手动填写抓包得到的 deviceId；留空则沿用上次设备号，不再随机换号。",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                if (!qr.deviceSelectError.isNullOrBlank()) {
                    ErrorBanner(qr.deviceSelectError)
                    Spacer(Modifier.height(10.dp))
                }
                if (qr.deviceOptions.isNotEmpty()) {
                    Text(
                        "账号常用设备（${qr.deviceOptions.size}）",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.accent,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        qr.deviceOptions.forEach { opt ->
                            val current = opt.deviceId == qr.pendingAuth?.deviceId
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.dp, if (current) c.accent else c.border, RoundedCornerShape(10.dp))
                                    .background(if (current) c.accentSoft else c.surface2)
                                    .clickable(enabled = !busy) { vm.confirmDeviceIdentity(opt.deviceId) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        opt.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = c.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (opt.online) {
                                        Spacer(Modifier.width(6.dp))
                                        Text("在线", style = MaterialTheme.typography.labelSmall, color = c.accent)
                                    }
                                    if (current) {
                                        Spacer(Modifier.width(6.dp))
                                        Text("本次扫码", style = MaterialTheme.typography.labelSmall, color = c.muted)
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "deviceId: ${opt.deviceId.take(6)}…${opt.deviceId.takeLast(4)} (${opt.deviceId.length})" +
                                        if (opt.model.isNotBlank() && opt.model != opt.name) " · ${opt.model}" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("或手动填写 deviceId", style = MaterialTheme.typography.labelMedium, color = c.muted, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                }
                OutlinedTextField(
                    value = manualDeviceId,
                    onValueChange = { manualDeviceId = it },
                    label = { Text("deviceId（可选）") },
                    placeholder = { Text("an_... 或抓包获取的设备号") },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    qr.pendingAuth?.deviceId?.let { id ->
                        if (id.length > 10) "留空沿用上次设备号：${id.take(6)}…${id.takeLast(4)}"
                        else if (id.isNotBlank()) "留空沿用上次设备号：$id"
                        else "留空沿用上次设备号（首次使用自动生成）"
                    } ?: "留空沿用上次设备号",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton(
                        text = "沿用上次设备",
                        onClick = { vm.skipDeviceIdentity() },
                        enabled = !busy,
                        modifier = Modifier.weight(1f)
                    )
                    PrimaryButton(
                        text = if (manualDeviceId.isBlank()) "完成绑定" else "用此 ID 绑定",
                        onClick = { vm.confirmDeviceIdentity(manualDeviceId) },
                        enabled = !busy,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                SecondaryButton(
                    text = "取消绑定",
                    onClick = onDismiss,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** 非扫码手动配置：需要 deviceId 与 EUI；两项留空则清除显式配置、沿用上次设备号 */
@Composable
fun ManualConfigDialog(
    state: AppUiState,
    vm: MainViewModel,
    onDismiss: () -> Unit
) {
    val c = LocalMicarColors.current
    var deviceId by remember { mutableStateOf(state.settings.loginDeviceId) }
    var eui by remember { mutableStateOf(state.settings.loginEui) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = c.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, c.border)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text("手动配置设备身份（非扫码）", style = MaterialTheme.typography.titleMedium, color = c.text)
                Spacer(Modifier.height(6.dp))
                Text(
                    "非扫码方式需同时填写 deviceId 与 EUI（通过 Reqable 抓 serviceLoginTicketAuth 请求获取）。两项留空并保存则清除配置，沿用上次设备号、不发送 EUI。",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = deviceId,
                    onValueChange = { deviceId = it },
                    label = { Text("deviceId") },
                    placeholder = { Text("Cookies 中的 deviceId") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = eui,
                    onValueChange = { eui = it },
                    label = { Text("EUI") },
                    placeholder = { Text("Headers 中的 EUI") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton(text = "取消", onClick = onDismiss, modifier = Modifier.weight(1f))
                    PrimaryButton(
                        text = "保存并应用",
                        onClick = {
                            vm.applyManualConfig(deviceId, eui)
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
