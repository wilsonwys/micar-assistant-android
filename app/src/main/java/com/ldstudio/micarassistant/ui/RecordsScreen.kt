package com.ldstudio.micarassistant.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ldstudio.micarassistant.core.Sources
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.data.local.RawRecordEntity
import com.ldstudio.micarassistant.domain.IidProbe
import com.ldstudio.micarassistant.domain.IidProbeItem
import com.ldstudio.micarassistant.ui.components.EmptyBox
import com.ldstudio.micarassistant.ui.components.ErrorBanner
import com.ldstudio.micarassistant.ui.components.FilterChipButton
import com.ldstudio.micarassistant.ui.components.LoadingBox
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.SecondaryButton
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors

@Composable
fun RecordsScreen(state: AppUiState, vm: MainViewModel) {
    val c = LocalMicarColors.current
    var expandedId by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) {
        vm.loadRecords(state.recordSource)
    }
    Column(modifier = Modifier.fillMaxSize()) {
        if (!state.globalError.isNullOrBlank()) {
            ErrorBanner(state.globalError, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChipButton("全部接口", state.recordSource.isBlank(), { vm.loadRecords("") })
            Sources.all.forEach { src ->
                FilterChipButton(
                    text = src,
                    selected = state.recordSource == src,
                    onClick = { vm.loadRecords(src) }
                )
            }
        }
        Text(
            "共 ${state.recordTotal} 条，已加载 ${state.records.size} 条（按原格式保留，未裁剪字段）",
            style = MaterialTheme.typography.labelSmall,
            color = c.muted,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
        )
        if (state.recordSource == Sources.STATUS || state.recordSource.isBlank()) {
            IidProbePanel(
                state = state,
                vm = vm,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
            )
        }
        if (state.recordsLoading && state.records.isEmpty()) {
            LoadingBox("正在读取原始记录…")
        } else if (state.records.isEmpty()) {
            EmptyBox("暂无原始记录，请先同步或导入备份")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.records, key = { it.id }) { rec ->
                    RawRecordCard(
                        rec = rec,
                        expanded = expandedId == rec.id,
                        privacyMode = state.settings.privacyMode,
                        onToggle = { expandedId = if (expandedId == rec.id) null else rec.id }
                    )
                }
                if (state.records.size < state.recordTotal) {
                    item {
                        SecondaryButton(
                            text = if (state.recordsLoading) "加载中…" else "加载更多",
                            onClick = { vm.loadMoreRecords() },
                            enabled = !state.recordsLoading,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                item {
                    NoteText("用于核对与导出，普通查看请回总览或行程页")
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun RawRecordCard(rec: RawRecordEntity, expanded: Boolean, privacyMode: Boolean, onToggle: () -> Unit) {
    val c = LocalMicarColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val raw = rec.rawJson
    val truncated = expanded && raw.length > MAX_EXPANDED_CHARS
    val bodyText = when {
        expanded && truncated -> raw.take(MAX_EXPANDED_CHARS) + "\n…（内容较长，已展示前 $MAX_EXPANDED_CHARS 字符，共 ${raw.length} 字符）"
        expanded -> raw
        else -> raw.take(240) + if (raw.length > 240) "…" else ""
    }
    MicarCard(
        modifier = Modifier.fillMaxWidth(),
        padding = 12.dp,
        onClick = if (privacyMode) null else onToggle
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = rec.source,
                style = MaterialTheme.typography.labelMedium,
                color = c.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = rec.occurredOn ?: "—",
                style = MaterialTheme.typography.labelSmall,
                color = c.muted,
                maxLines = 1
            )
        }
        if (privacyMode) {
            // 原始 JSON 含车牌、地址、坐标等未脱敏字段，隐私模式下整体隐藏，避免展开或复制泄露
            Spacer(Modifier.height(6.dp))
            Text(
                text = "隐私模式已开启，原始记录已隐藏；关闭顶栏眼睛按钮查看。",
                style = MaterialTheme.typography.bodySmall,
                color = c.muted
            )
            return@MicarCard
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = rec.bizKey,
            style = MaterialTheme.typography.labelSmall,
            color = c.text2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(6.dp))
        SelectionContainer {
            Text(
                text = bodyText,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                ),
                color = c.muted,
                maxLines = if (expanded) 72 else 5,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (expanded) "点击收起" else "点击展开完整 JSON",
                style = MaterialTheme.typography.labelSmall,
                color = c.accent,
                maxLines = 1
            )
            if (expanded) {
                Text(
                    text = "复制完整 JSON",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.accent,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.accentSoft)
                        .clickable {
                            clipboard.setText(AnnotatedString(raw))
                            Toast.makeText(context, "已复制完整 JSON", Toast.LENGTH_SHORT).show()
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

/** refreshResults 的 iid 探测面板：构造范围请求未知 iid，仅展示不落库 */
@Composable
private fun IidProbePanel(state: AppUiState, vm: MainViewModel, modifier: Modifier = Modifier) {
    val c = LocalMicarColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var expanded by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("13.1.8-13.1.10") }
    val probe = state.iidProbe
    MicarCard(modifier = modifier.fillMaxWidth(), padding = 12.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "iid 探测",
                    style = MaterialTheme.typography.labelMedium,
                    color = c.accent
                )
                Text(
                    text = "refreshResults 只返回请求的 iid；可构造范围探测未接入的字段",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (expanded) "收起" else "展开",
                style = MaterialTheme.typography.labelSmall,
                color = c.accent,
                maxLines = 1
            )
        }
        if (!expanded) return@MicarCard
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = { Text("iid 或范围") },
            placeholder = { Text("例如 13.1.8-13.1.10，多个用逗号分隔") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IidProbe.PRESETS.forEach { (name, expr) ->
                FilterChipButton(
                    text = name,
                    selected = input == expr,
                    onClick = { input = expr }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        SecondaryButton(
            text = if (probe.loading) "探测中…" else "探测",
            onClick = { vm.probeIids(input) },
            enabled = !probe.loading,
            modifier = Modifier.fillMaxWidth()
        )
        probe.error?.let { err ->
            Spacer(Modifier.height(6.dp))
            Text(
                text = err,
                style = MaterialTheme.typography.labelSmall,
                color = c.danger
            )
        }
        if (probe.requested.isNotEmpty() && probe.error == null) {
            Spacer(Modifier.height(6.dp))
            if (state.settings.privacyMode) {
                Text(
                    text = "隐私模式已开启，探测结果已隐藏；关闭顶栏眼睛按钮查看。",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted
                )
            } else if (probe.items.isNotEmpty()) {
                Text(
                    text = "返回 ${probe.items.size}/${probe.requested.size} 项（未知且有值标为「新」）",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted
                )
                Spacer(Modifier.height(4.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    probe.items.forEach { item -> IidProbeRow(item) }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "复制结果 JSON",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.accent,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.accentSoft)
                        .clickable {
                            clipboard.setText(AnnotatedString(probe.rawJson))
                            Toast.makeText(context, "已复制探测结果 JSON", Toast.LENGTH_SHORT).show()
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            } else if (!probe.loading) {
                Text(
                    text = "接口未返回任何 iid（可能不存在、无权限或参数无效）",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted
                )
            }
        }
    }
}

@Composable
private fun IidProbeRow(item: IidProbeItem) {
    val c = LocalMicarColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = item.iid,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = if (item.known) c.text2 else c.accent,
            maxLines = 1,
            modifier = Modifier.width(70.dp)
        )
        Text(
            text = item.value,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = if (item.hasValue) c.text else c.muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!item.known) {
            Spacer(Modifier.width(4.dp))
            Text(
                text = if (item.hasValue) "新" else "未知",
                style = MaterialTheme.typography.labelSmall,
                color = if (item.hasValue) c.warn else c.muted,
                maxLines = 1
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = item.timestamp?.let { TimeUtil.hourMinute(it) } ?: "",
            style = MaterialTheme.typography.labelSmall,
            color = c.muted,
            maxLines = 1
        )
    }
}

private const val MAX_EXPANDED_CHARS = 6000
