package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.domain.CardCatalog
import com.ldstudio.micarassistant.domain.CardDef
import com.ldstudio.micarassistant.domain.CardGridPlanner
import com.ldstudio.micarassistant.domain.CardHeight
import com.ldstudio.micarassistant.domain.CardSize
import com.ldstudio.micarassistant.domain.CardWidth
import com.ldstudio.micarassistant.domain.LayoutCard
import com.ldstudio.micarassistant.domain.LayoutGroup
import com.ldstudio.micarassistant.ui.components.FilterChipButton
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.dashedPlaceholder
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import kotlin.math.roundToInt

/**
 * 可拖拽排序的卡片网格（受控模式）：
 * - 编辑模式下长按任意卡片开始拖动，位置与命中计算交给页面统一处理，因此卡片可跨卡片组拖动；
 * - 拖动中的卡片在原位置显示虚线框占位，跨组后占位出现在目标组；
 * - 本组件只负责渲染、上报卡片 bounds 与转交手势，普通模式仅按顺序静态渲染。
 */
@Composable
internal fun LayoutCardsGrid(
    group: LayoutGroup,
    env: LayoutCardEnv,
    editing: Boolean,
    draggingCardId: String?,
    onCardBounds: (String, Rect) -> Unit,
    onDragSettled: (String) -> Unit,
    onDragStart: (String, Offset, Offset, IntSize) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onCardMove: (String, Int) -> Unit,
    onCardRemove: (String) -> Unit,
    onCardRename: (String) -> Unit,
    onCardMoveToGroup: (String) -> Unit,
    onCardResize: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var containerRoot by remember { mutableStateOf(Offset.Zero) }
    var dragging by remember { mutableStateOf(false) }
    val bounds = remember(group.id) { mutableMapOf<String, Rect>() }
    val latestStart by rememberUpdatedState(onDragStart)
    val latestCards by rememberUpdatedState(group.cards)
    val latestMove by rememberUpdatedState(onDragMove)
    val latestEnd by rememberUpdatedState(onDragEnd)
    val latestCancel by rememberUpdatedState(onDragCancel)

    // 卡片跨组移出后清理旧坐标，避免下次长按命中已不存在的卡片
    LaunchedEffect(group.cards) {
        val ids = group.cards.map { it.id }.toSet()
        bounds.keys.retainAll(ids)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { containerRoot = it.positionInRoot() }
            .pointerInput(editing, group.id) {
                if (!editing) return@pointerInput
                detectDragGesturesAfterLongPress(
                    onDragStart = { local ->
                        val root = containerRoot + local
                        val hit = bounds.entries.firstOrNull { it.value.contains(root) }
                        if (hit != null && latestCards.any { it.id == hit.key }) {
                            dragging = true
                            latestStart(
                                hit.key,
                                root,
                                root - hit.value.topLeft,
                                IntSize(hit.value.width.roundToInt(), hit.value.height.roundToInt())
                            )
                        }
                    },
                    onDrag = { change, dragAmount ->
                        if (dragging) {
                            change.consume()
                            latestMove(dragAmount)
                        }
                    },
                    onDragEnd = {
                        if (dragging) {
                            dragging = false
                            latestEnd()
                        }
                    },
                    onDragCancel = {
                        if (dragging) {
                            dragging = false
                            latestCancel()
                        }
                    }
                )
            }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val cards = group.cards
            val rows = remember(cards) { CardGridPlanner.plan(cards) }
            rows.forEach { rowPlan ->
                if (rowPlan.wide) {
                    val cell = rowPlan.cells.first()
                    val card = cards[cell.index]
                    val def = CardCatalog.find(card.key) ?: return@forEach
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned {
                                val rect = it.boundsInRoot()
                                bounds[card.id] = rect
                                onCardBounds(card.id, rect)
                                if (card.id == draggingCardId) onDragSettled(card.id)
                            }
                    ) {
                        GridCell(
                            card = card,
                            def = def,
                            env = env,
                            editing = editing,
                            placeholder = editing && card.id == draggingCardId,
                            width = cell.width,
                            height = cell.contentHeight,
                            canMoveUp = cell.index > 0,
                            canMoveDown = cell.index < cards.lastIndex,
                            onMoveUp = { onCardMove(card.id, -1) },
                            onMoveDown = { onCardMove(card.id, 1) },
                            onRename = { onCardRename(card.id) },
                            onRemove = { onCardRemove(card.id) },
                            onMoveToGroup = { onCardMoveToGroup(card.id) },
                            onResize = { onCardResize(card.id) }
                        )
                    }
                } else {
                    val rowHeightMode = rowPlan.rowHeight ?: CardHeight.Low
                    val rowHeight = cardHeightDp(rowHeightMode)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rowHeight),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        rowPlan.cells.forEach { cell ->
                            val card = cards[cell.index]
                            val def = CardCatalog.find(card.key) ?: return@forEach
                            val cellModifier = if (cell.height == rowHeightMode) {
                                Modifier.weight(1f).fillMaxHeight()
                            } else {
                                Modifier.weight(1f).height(cardHeightDp(cell.height))
                            }
                            Box(
                                modifier = cellModifier.onGloballyPositioned {
                                    val rect = it.boundsInRoot()
                                    bounds[card.id] = rect
                                    onCardBounds(card.id, rect)
                                    if (card.id == draggingCardId) onDragSettled(card.id)
                                }
                            ) {
                                GridCell(
                                    card = card,
                                    def = def,
                                    env = env,
                                    editing = editing,
                                    placeholder = editing && card.id == draggingCardId,
                                    width = cell.width,
                                    height = cell.contentHeight,
                                    canMoveUp = cell.index > 0,
                                    canMoveDown = cell.index < cards.lastIndex,
                                    onMoveUp = { onCardMove(card.id, -1) },
                                    onMoveDown = { onCardMove(card.id, 1) },
                                    onRename = { onCardRename(card.id) },
                                    onRemove = { onCardRemove(card.id) },
                                    onMoveToGroup = { onCardMoveToGroup(card.id) },
                                    onResize = { onCardResize(card.id) }
                                )
                            }
                        }
                        if (rowPlan.cells.size == 1 && rowPlan.cells.first().width == CardWidth.Half) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/** 小卡片标准高度档位：低 = 2 行，高 = 3 行，超高 = 停车地图的双倍 3 行高度 */
internal val CardHeightLow = 72.dp
internal val CardHeightHigh = 96.dp
internal val CardHeightTall = 192.dp

internal fun cardHeightDp(height: CardHeight) = when (height) {
    CardHeight.Auto, CardHeight.Low -> CardHeightLow
    CardHeight.High -> CardHeightHigh
    CardHeight.Tall -> CardHeightTall
}

@Composable
private fun GridCell(
    card: LayoutCard,
    def: CardDef,
    env: LayoutCardEnv,
    editing: Boolean,
    placeholder: Boolean,
    width: CardWidth,
    height: CardHeight,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRename: () -> Unit,
    onRemove: () -> Unit,
    onMoveToGroup: () -> Unit,
    onResize: () -> Unit
) {
    val title = card.displayTitle
    val contentModifier = if (def.size == CardSize.Wide) Modifier.fillMaxWidth() else Modifier.fillMaxSize()
    when {
        !editing -> {
            LayoutCardContent(
                key = card.key,
                env = env,
                modifier = contentModifier,
                titleOverride = title,
                width = width,
                height = height
            )
        }
        placeholder -> {
            val c = LocalMicarColors.current
            Box(modifier = contentModifier) {
                // 用真实卡片占位保持与拖动前一致的高度与圆角，内容透明仅显示虚线框
                LayoutCardContent(
                    key = card.key,
                    env = env,
                    modifier = contentModifier.graphicsLayer { alpha = 0f },
                    titleOverride = title,
                    width = width,
                    height = height
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .dashedPlaceholder(c.accent, radius = 16.dp)
                )
            }
        }
        else -> {
            EditableCardWrap(
                title = title,
                canMoveUp = canMoveUp,
                canMoveDown = canMoveDown,
                onMoveUp = onMoveUp,
                onMoveDown = onMoveDown,
                onRename = onRename,
                onRemove = onRemove,
                onMoveToGroup = onMoveToGroup,
                onResize = if (CardCatalog.supportsResize(def)) onResize else null,
                modifier = contentModifier
            ) {
                LayoutCardContent(
                    key = card.key,
                    env = env,
                    modifier = contentModifier,
                    titleOverride = title,
                    width = width,
                    height = height
                )
            }
        }
    }
}

/** 卡片尺寸设置对话框：宽度「自适应 / 窄 / 宽」、高度「自适应 / 低 / 高」（停车地图低 = 标准 3 行、高 = 双倍 3 行） */
@Composable
internal fun CardSizeDialog(
    title: String,
    def: CardDef,
    width: CardWidth,
    height: CardHeight,
    onDismiss: () -> Unit,
    onConfirm: (CardWidth, CardHeight) -> Unit
) {
    val c = LocalMicarColors.current
    var selectedWidth by remember(width) { mutableStateOf(width) }
    var selectedHeight by remember(height) { mutableStateOf(height) }
    val heightOptions = CardCatalog.heightOptions(def)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = { Text("调整尺寸") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "「$title」",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                SizeOptionRow(
                    label = "宽度",
                    options = listOf(
                        "自适应" to CardWidth.Auto,
                        "窄" to CardWidth.Half,
                        "宽" to CardWidth.Full
                    ),
                    selected = selectedWidth,
                    onSelect = { selectedWidth = it }
                )
                SizeOptionRow(
                    label = "高度",
                    options = heightOptions.map { option ->
                        val label = when (option) {
                            CardHeight.Auto -> "自适应"
                            CardHeight.Low -> "低"
                            CardHeight.High -> if (def.key == CardCatalog.PARKING_MAP_KEY) "低" else "高"
                            CardHeight.Tall -> "高"
                        }
                        label to option
                    },
                    selected = selectedHeight,
                    onSelect = { selectedHeight = it }
                )
                NoteText(
                    "自适应宽度在独占一行时铺满全宽，自适应高度与同一行最高的卡片对齐。" + if (def.key == CardCatalog.PARKING_MAP_KEY) {
                        "低为标准 3 行高度，高为双倍 3 行高度。"
                    } else {
                        "全宽时第二、三行合并到同一行，自适应高度自动按两行显示；窄且低高度会隐藏第三行信息。"
                    }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selectedWidth, selectedHeight) }) {
                Text("完成", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = c.muted) }
        }
    )
}

@Composable
private fun <T> SizeOptionRow(
    label: String,
    options: List<Pair<String, T>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    val c = LocalMicarColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (text, value) ->
                FilterChipButton(
                    text = text,
                    selected = value == selected,
                    onClick = { onSelect(value) }
                )
            }
        }
    }
}

/** 编辑模式卡片外壳：保留真实卡片预览，透明点击层拦截卡片自身交互并弹出操作菜单；长按整卡可拖拽 */
@Composable
internal fun EditableCardWrap(
    title: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRename: () -> Unit,
    onRemove: () -> Unit,
    onMoveToGroup: (() -> Unit)? = null,
    onResize: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val c = LocalMicarColors.current
    var expanded by remember { mutableStateOf(false) }
    Box(
        modifier = modifier.border(1.dp, c.accent.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
    ) {
        content()
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(16.dp))
                .clickable { expanded = true }
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(c.accent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Outlined.MoreVert,
                contentDescription = "卡片操作",
                tint = c.accentInk,
                modifier = Modifier.size(14.dp)
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = {
                    Text(
                        title,
                        style = MaterialTheme.typography.labelSmall,
                        color = c.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                enabled = false,
                onClick = {}
            )
            DropdownMenuItem(
                text = { Text("重命名") },
                onClick = { expanded = false; onRename() }
            )
            if (onResize != null) {
                DropdownMenuItem(
                    text = { Text("调整尺寸") },
                    onClick = { expanded = false; onResize() }
                )
            }
            if (onMoveToGroup != null) {
                DropdownMenuItem(
                    text = { Text("移动到卡片组…") },
                    onClick = { expanded = false; onMoveToGroup() }
                )
            }
            DropdownMenuItem(
                text = { Text("上移") },
                enabled = canMoveUp,
                onClick = { expanded = false; onMoveUp() }
            )
            DropdownMenuItem(
                text = { Text("下移") },
                enabled = canMoveDown,
                onClick = { expanded = false; onMoveDown() }
            )
            DropdownMenuItem(
                text = { Text("移除", color = c.danger) },
                onClick = { expanded = false; onRemove() }
            )
        }
    }
}
