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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.domain.CardCatalog
import com.ldstudio.micarassistant.domain.CardSize
import com.ldstudio.micarassistant.domain.LayoutCard
import com.ldstudio.micarassistant.domain.LayoutGroup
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
            var i = 0
            while (i < cards.size) {
                val card = cards[i]
                val def = CardCatalog.find(card.key)
                if (def == null) {
                    i++
                    continue
                }
                if (def.size == CardSize.Wide) {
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
                            canMoveUp = i > 0,
                            canMoveDown = i < cards.lastIndex,
                            onMoveUp = { onCardMove(card.id, -1) },
                            onMoveDown = { onCardMove(card.id, 1) },
                            onRename = { onCardRename(card.id) },
                            onRemove = { onCardRemove(card.id) },
                            onMoveToGroup = { onCardMoveToGroup(card.id) }
                        )
                    }
                    i++
                } else {
                    val rowIdx = mutableListOf<Int>()
                    var j = i
                    while (j < cards.size && rowIdx.size < 2) {
                        val d = CardCatalog.find(cards[j].key) ?: break
                        if (d.size == CardSize.Wide) break
                        rowIdx += j
                        j++
                    }
                    if (rowIdx.isEmpty()) {
                        i++
                        continue
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowIdx.forEach { idx ->
                            val item = cards[idx]
                            val d = CardCatalog.find(item.key) ?: return@forEach
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .onGloballyPositioned {
                                        val rect = it.boundsInRoot()
                                        bounds[item.id] = rect
                                        onCardBounds(item.id, rect)
                                        if (item.id == draggingCardId) onDragSettled(item.id)
                                    }
                            ) {
                                GridCell(
                                    card = item,
                                    def = d,
                                    env = env,
                                    editing = editing,
                                    placeholder = editing && item.id == draggingCardId,
                                    canMoveUp = idx > 0,
                                    canMoveDown = idx < cards.lastIndex,
                                    onMoveUp = { onCardMove(item.id, -1) },
                                    onMoveDown = { onCardMove(item.id, 1) },
                                    onRename = { onCardRename(item.id) },
                                    onRemove = { onCardRemove(item.id) },
                                    onMoveToGroup = { onCardMoveToGroup(item.id) }
                                )
                            }
                        }
                        if (rowIdx.size == 1) Spacer(Modifier.weight(1f))
                    }
                    i = j
                }
            }
        }
    }
}

@Composable
private fun GridCell(
    card: LayoutCard,
    def: com.ldstudio.micarassistant.domain.CardDef,
    env: LayoutCardEnv,
    editing: Boolean,
    placeholder: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRename: () -> Unit,
    onRemove: () -> Unit,
    onMoveToGroup: () -> Unit
) {
    val title = card.displayTitle
    val contentModifier = if (def.size == CardSize.Wide) Modifier.fillMaxWidth() else Modifier.fillMaxSize()
    when {
        !editing -> {
            LayoutCardContent(
                key = card.key,
                env = env,
                modifier = contentModifier,
                titleOverride = title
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
                    titleOverride = title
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
                modifier = contentModifier
            ) {
                LayoutCardContent(
                    key = card.key,
                    env = env,
                    modifier = contentModifier,
                    titleOverride = title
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
