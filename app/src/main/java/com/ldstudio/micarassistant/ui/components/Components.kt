package com.ldstudio.micarassistant.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors

/** 统一卡片圆角（外层 MicarCard） */
val CardShape = RoundedCornerShape(16.dp)

/** 统一内嵌面板圆角（地图、图表、子卡片） */
val PanelShape = RoundedCornerShape(12.dp)

/** 列表卡片内部滚动区域统一最大高度 */
val ListMaxHeight = 360.dp

@Composable
fun MicarCard(
    modifier: Modifier = Modifier,
    padding: Dp = 12.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = LocalMicarColors.current
    val shape = CardShape
    if (onClick != null) {
        Surface(
            modifier = modifier.clip(shape).clickable(onClick = onClick),
            shape = shape,
            color = c.surface,
            border = BorderStroke(1.dp, c.border)
        ) {
            Column(modifier = Modifier.padding(padding), content = content)
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = c.surface,
            border = BorderStroke(1.dp, c.border)
        ) {
            Column(modifier = Modifier.padding(padding), content = content)
        }
    }
}

/** 列表类卡片：统一卡片内边距、标题行与标题下方 8dp 间距，列表内容超出一屏时在卡片内滚动 */
@Composable
fun ListCard(
    title: String,
    meta: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    MicarCard(modifier = modifier.fillMaxWidth(), padding = 12.dp) {
        SectionTitle(title, meta)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
fun SectionTitle(text: String, meta: String? = null, modifier: Modifier = Modifier) {
    val c = LocalMicarColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!meta.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * KPI 卡片（3 行信息：标题 / 数值 / 说明）。
 * 布局网格按实例尺寸渲染时：窄且低高度隐藏第 3 行（showSub=false）；
 * 全宽时把说明合并到数值同一行（inlineSub=true），数值、单位与说明按文字基线对齐。
 */
@Composable
fun KpiCard(
    label: String,
    value: String,
    unit: String = "",
    sub: String = "",
    modifier: Modifier = Modifier,
    dataAccent: Boolean = false,
    showSub: Boolean = true,
    inlineSub: Boolean = false,
    compact: Boolean = false,
    minHeight: Dp = 92.dp,
    /** 实时状态卡片标记：标题左侧显示绿色小圆点 */
    live: Boolean = false
) {
    val c = LocalMicarColors.current
    val subVisible = showSub && sub.isNotBlank()
    // 小卡片统一为模块内的浅面板样式（与 InfoCard 一致），外层由 KpiSection / MicarCard 提供模块标题
    Column(
        modifier = modifier
            .clip(PanelShape)
            .background(c.surface2)
            .heightIn(min = minHeight)
            .padding(
                horizontal = if (compact) 10.dp else 12.dp,
                vertical = if (compact) 9.dp else 12.dp
            ),
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (live) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(c.ok)
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .alignByBaseline()
                    .weight(1f, fill = inlineSub && subVisible)
            ) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .alignByBaseline()
                        .weight(1f, fill = false)
                )
                if (unit.isNotBlank() && value != "—") {
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.labelSmall,
                        color = c.muted,
                        maxLines = 1,
                        modifier = Modifier.alignByBaseline()
                    )
                }
            }
            if (inlineSub && subVisible) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = sub,
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.alignByBaseline()
                )
            }
        }
        if (subVisible && !inlineSub) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

data class KpiItem(
    val label: String,
    val value: String,
    val sub: String = "",
    val unit: String = "",
    /** 保留字段以兼容调用方；数值统一使用主文字色，减少颜色数量 */
    val dataAccent: Boolean = true
)

/** KPI 模块：带标题的卡片容器，内部小卡片统一归属该模块 */
@Composable
fun KpiSection(
    title: String,
    items: List<KpiItem>,
    meta: String? = null,
    modifier: Modifier = Modifier
) {
    MicarCard(modifier = modifier.fillMaxWidth()) {
        SectionTitle(title, meta)
        Spacer(Modifier.height(8.dp))
        KpiGrid(items = items)
    }
}

/** KPI 卡片网格：两列布局，同一行卡片按内容取最大高度并拉伸等高，避免高度参差 */
@Composable
fun KpiGrid(items: List<KpiItem>, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { item ->
                    KpiCard(
                        label = item.label,
                        value = item.value,
                        unit = item.unit,
                        sub = item.sub,
                        dataAccent = item.dataAccent,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

enum class InfoTone { Normal, Data, Ok, Warn, Danger }

data class InfoItem(
    val label: String,
    val value: String,
    val unit: String = "",
    val tone: InfoTone = InfoTone.Normal,
    val maxLines: Int = 1
)

@Composable
fun InfoCard(
    label: String,
    value: String,
    unit: String = "",
    tone: InfoTone = InfoTone.Normal,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    /** 实时状态卡片标记：标题左侧显示绿色小圆点 */
    live: Boolean = false
) {
    val c = LocalMicarColors.current
    // 颜色收敛为中性 + 三种语义状态：数值统一主文字色，仅正常/提醒/异常着色
    val valueColor = when (tone) {
        InfoTone.Normal, InfoTone.Data -> c.text
        InfoTone.Ok -> c.ok
        InfoTone.Warn -> c.warn
        InfoTone.Danger -> c.danger
    }
    Column(
        modifier = modifier
            .clip(PanelShape)
            .background(c.surface2)
            .heightIn(min = 58.dp)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.Center
    ) {
        // 与 KpiCard 保持一致的标题字号与行间距（2 行 / 3 行卡片视觉节奏统一）
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (live) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(c.ok)
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
        Spacer(Modifier.height(3.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = value.ifBlank { "—" },
                style = MaterialTheme.typography.headlineSmall,
                color = valueColor,
                maxLines = maxLines,
                // 单行长文本（如跨年日期时间）自动缩小字号以完整显示，短文本保持 20sp
                autoSize = if (maxLines == 1) {
                    TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = 20.sp, stepSize = 1.sp)
                } else {
                    null
                },
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .alignByBaseline()
                    .weight(1f, fill = false)
            )
            if (unit.isNotBlank() && value.isNotBlank() && value != "—") {
                Spacer(Modifier.width(3.dp))
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted,
                    maxLines = 1,
                    modifier = Modifier.alignByBaseline()
                )
            }
        }
    }
}

@Composable
fun InfoGrid(items: List<InfoItem>, modifier: Modifier = Modifier, live: Boolean = false) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { item ->
                    InfoCard(
                        label = item.label,
                        value = item.value,
                        unit = item.unit,
                        tone = item.tone,
                        maxLines = item.maxLines,
                        live = live,
                        modifier = (if (row.size == 1) Modifier.fillMaxWidth() else Modifier.weight(1f)).fillMaxHeight()
                    )
                }
            }
        }
    }
}

@Composable
fun Pill(text: String, color: Color, background: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(background)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        maxLines = 1
    )
}

@Composable
fun FilterChipButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMicarColors.current
    val bg = if (selected) c.accent else c.surface2
    val fg = if (selected) c.accentInk else c.text2
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = fg,
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        maxLines = 1
    )
}

data class SegmentItem(val label: String, val icon: ImageVector? = null)

/** 页面内分段标签：用于行程/足迹、月度统计/行程之最等二级分类 */
@Composable
fun SegmentedTabs(
    tabs: List<SegmentItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMicarColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(c.surface2)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabs.forEachIndexed { idx, tab ->
            val sel = selected == idx
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (sel) c.accent else Color.Transparent)
                    .clickable { onSelect(idx) }
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (tab.icon != null) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        tint = if (sel) c.accentInk else c.muted,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (sel) c.accentInk else c.text2,
                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun EmptyBox(message: String, modifier: Modifier = Modifier) {
    val c = LocalMicarColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("◌", fontSize = 30.sp, color = c.muted)
        Spacer(Modifier.height(8.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = TextAlign.Center)
    }
}

@Composable
fun LoadingBox(message: String = "正在加载…", modifier: Modifier = Modifier) {
    val c = LocalMicarColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(color = c.accent, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(10.dp))
        Text(message, style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}

@Composable
fun ErrorBanner(
    message: String,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    actionText: String = "重试"
) {
    val c = LocalMicarColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(c.danger.copy(alpha = 0.12f))
            .border(1.dp, c.danger.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = c.danger,
            modifier = Modifier.weight(1f)
        )
        if (onRetry != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = actionText,
                style = MaterialTheme.typography.labelMedium,
                color = c.danger,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val c = LocalMicarColors.current
    val bg = if (enabled) c.accent else c.surface3
    val fg = if (enabled) c.accentInk else c.muted
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelMedium, color = fg, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val c = LocalMicarColors.current
    val fg = if (enabled) c.text else c.muted
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(c.surface2)
            .border(1.dp, c.border, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelMedium, color = fg)
    }
}

@Composable
fun DividerLine(modifier: Modifier = Modifier) {
    val c = LocalMicarColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(c.borderSoft)
    )
}

@Composable
fun NoteText(text: String, modifier: Modifier = Modifier) {
    val c = LocalMicarColors.current
    Text(text = text, style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = modifier)
}

@Composable
fun ScreenPadding(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(PaddingValues(horizontal = 14.dp, vertical = 10.dp)),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}
