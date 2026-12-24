package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ldstudio.micarassistant.core.Sources
import com.ldstudio.micarassistant.data.local.RawRecordEntity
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
                    NoteText("原始记录用于核对与导出备份；普通查看请使用总览、行程等页面。")
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun RawRecordCard(rec: RawRecordEntity, expanded: Boolean, onToggle: () -> Unit) {
    val c = LocalMicarColors.current
    MicarCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp, onClick = onToggle) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = rec.source,
                style = MaterialTheme.typography.labelMedium,
                color = c.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = rec.occurredOn ?: "—",
                style = MaterialTheme.typography.labelSmall,
                color = c.muted
            )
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
                text = if (expanded) rec.rawJson else rec.rawJson.take(240) + if (rec.rawJson.length > 240) "…" else "",
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                ),
                color = c.muted,
                maxLines = if (expanded) Int.MAX_VALUE else 5,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (expanded) "点击收起" else "点击展开完整 JSON",
            style = MaterialTheme.typography.labelSmall,
            color = c.accent
        )
    }
}
