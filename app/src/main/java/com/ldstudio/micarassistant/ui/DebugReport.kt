package com.ldstudio.micarassistant.ui

import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ldstudio.micarassistant.core.AppInfo
import com.ldstudio.micarassistant.core.DebugArchive
import com.ldstudio.micarassistant.core.Diag
import com.ldstudio.micarassistant.data.remote.XiaomiAuth
import com.ldstudio.micarassistant.ui.components.PrimaryButton
import com.ldstudio.micarassistant.ui.components.SecondaryButton
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun briefField(v: String): String =
    if (v.isBlank()) "空" else "${v.take(4)}…(${v.length})"

/** 生成脱敏后的登录/同步调试信息：凭据只输出长度与前 4 位，可直接复制给开发者排查 */
fun formatDebugReport(state: AppUiState, auth: XiaomiAuth?): String {
    val sb = StringBuilder()
    val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
    sb.appendLine("=== 米车助手调试信息 ===")
    sb.appendLine("时间: $time")
    sb.appendLine("版本: v${AppInfo.VERSION_NAME} (build ${AppInfo.VERSION_CODE})")
    sb.appendLine("系统: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) / ${Build.MANUFACTURER} ${Build.MODEL}")
    sb.appendLine("绑定状态: ${state.bound} / 本地数据: ${state.hasLocalData}")
    val progress = state.syncState.progress
    sb.appendLine(
        "同步: running=${state.syncState.running} phase=${state.syncState.phase} " +
            "第${progress.phaseNumber}/${progress.phaseCount}阶段 整体${(progress.overall * 100).toInt()}% " +
            "records=${state.syncState.records} lastError=${state.syncState.lastError ?: "无"}"
    )
    sb.appendLine("全局错误: ${state.globalError ?: "无"}")
    sb.appendLine(
        "二维码: active=${state.qr.active} loading=${state.qr.loading} " +
            "hasQr=${state.qr.qrUrl.isNotBlank()} hasLoginUrl=${state.qr.loginUrl.isNotBlank()} " +
            "error=${state.qr.error ?: "无"}"
    )
    sb.appendLine("--- 凭据摘要（已脱敏，仅长度/前缀）---")
    if (auth == null) {
        sb.appendLine("无本地凭据")
    } else {
        sb.appendLine("apiProfile: ${auth.apiProfile.ifBlank { "web(默认)" }}")
        sb.appendLine("serviceToken: ${briefField(auth.serviceToken)}")
        sb.appendLine("passToken: ${briefField(auth.passToken)}")
        sb.appendLine("cUserId: ${briefField(auth.cUserId)}")
        sb.appendLine("xiaomiUserId: ${briefField(auth.xiaomiUserId)}")
        sb.appendLine("cUserIdAlt: ${auth.cUserIdAlt.size} 个 ${auth.cUserIdAlt.map { briefField(it) }}")
        sb.appendLine("deviceId: ${briefField(auth.deviceId)}")
        sb.appendLine("eui: ${if (auth.eui.isBlank()) "空" else "已配置(${auth.eui.length})"}")
        sb.appendLine("mobileId: ${briefField(auth.mobileId)}")
        sb.appendLine("ph=${auth.ph.length} slh=${auth.slh.length} ssecurity=${auth.ssecurity.length} userId=${auth.userId.length}")
        sb.appendLine("历史字段: phoneDeviceId=${briefField(auth.phoneDeviceId)} deviceRegistered=${auth.deviceRegistered}")
    }
    sb.appendLine("--- 诊断日志（最近 200 条）---")
    sb.appendLine(Diag.text().ifBlank { "暂无日志" })
    sb.appendLine("--- 最近异常（${Diag.errors.value.size} 条，脱敏堆栈）---")
    sb.appendLine(Diag.errorsText())
    sb.appendLine("--- 本地日志与请求统计 ---")
    sb.appendLine(com.ldstudio.micarassistant.core.DiagLogFiles.statsText())
    sb.appendLine(com.ldstudio.micarassistant.core.ApiTrace.summaryText())
    return sb.toString().trimEnd()
}

/** 登录/同步调试信息弹窗：可复制/分享脱敏文本，或将调试信息、快照、日志、异常栈压缩为脱敏 ZIP 导出/分享 */
@Composable
fun DebugInfoDialog(
    state: AppUiState,
    vm: MainViewModel,
    onDismiss: () -> Unit
) {
    val c = LocalMicarColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val diagLines by Diag.lines.collectAsState()
    val diagErrors by Diag.errors.collectAsState()
    var report by remember { mutableStateOf("正在收集调试信息…") }
    var showSnapshot by remember { mutableStateOf(false) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) vm.exportDebugBundle(uri)
    }
    LaunchedEffect(state, diagLines.size, showSnapshot) {
        report = withContext(Dispatchers.IO) {
            if (showSnapshot) vm.buildDataSnapshot() else vm.buildDebugReport()
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = c.surface,
            border = BorderStroke(1.dp, c.border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    if (showSnapshot) "本地字段快照" else "调试信息",
                    style = MaterialTheme.typography.titleMedium,
                    color = c.text
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (showSnapshot) "包含车辆状态 iid、统计字段与行程详情字段，用于核对指标口径；导出 ZIP 时会再次脱敏车牌、地址、坐标、手机号等敏感信息。"
                    else "token 等敏感字段已脱敏（最近异常 ${diagErrors.size} 条）。本地日志仅保留最近 3 天（容量有上限）；可复制/分享文本，或导出 ZIP：包含问题速览、调试报告、同步进度与游标、接口请求/限流追踪、字段快照、最近日志与异常堆栈，导出前会再次自动脱敏，可放心发给开发者定位问题。",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted
                )
                Spacer(Modifier.height(10.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .clip(RoundedCornerShape(10.dp)),
                    color = c.surface2
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp)
                    ) {
                        SelectionContainer {
                            Text(
                                text = report,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                color = c.text2
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SecondaryButton(
                        text = if (showSnapshot) "登录调试" else "数据快照",
                        onClick = { showSnapshot = !showSnapshot },
                        modifier = Modifier.weight(1.2f)
                    )
                    SecondaryButton(
                        text = "清空日志",
                        onClick = { vm.clearDebugData() },
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryButton(
                        text = "关闭",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SecondaryButton(
                        text = "复制全部",
                        onClick = {
                            clipboard.setText(AnnotatedString(report))
                            Toast.makeText(context, "调试信息已复制", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryButton(
                        text = "分享文本",
                        onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "米车助手调试信息")
                                putExtra(Intent.EXTRA_TEXT, report)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(intent, "分享调试信息"))
                            }.onFailure {
                                Toast.makeText(context, "无法打开分享面板", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PrimaryButton(
                        text = "导出 ZIP",
                        onClick = { exportLauncher.launch(DebugArchive.fileName()) },
                        enabled = state.busyMessage == null,
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryButton(
                        text = "分享 ZIP",
                        onClick = { vm.shareDebugBundle() },
                        enabled = state.busyMessage == null,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
