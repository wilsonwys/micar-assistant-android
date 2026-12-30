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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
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
 * 可拖拽排序的卡片网格：
 * - 编辑模式下长按任意卡片即可拖动，原位置变为虚线框占位；
 * - 拖过其他卡片时实时交换顺序，其余卡片自动重排；
 * - 松手后提交新顺序，普通模式仅按顺序静态渲染。
 */
@Composable
internal fun LayoutCardsGrid(
    group: LayoutGroup,
    env: LayoutCardEnv,
    editing: Boolean,
    onCardMove: (String, Int) -> Unit,
    onCardRemove: (String) -> Unit,
    onCardRename: (String) -> Unit,
    onCardReorder: (String, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMicarColors.current
    val density = LocalDensity.current
    var order by remember(group.id) { mutableStateOf(group.cards) }
    var dragId by remember { mutableStateOf<String?>(null) }
    var pointerRoot by remember { mutableStateOf(Offset.Zero) }
    var grabOffset by remember { mutableStateOf(Offset.Zero) }
    var dragSize by remember { mutableStateOf(IntSize.Zero) }
    var containerRoot by remember { mutableStateOf(Offset.Zero) }
    // 顺序交换后等待下一次布局完成，避免用旧位置连续换位导致抖动
    var reorderSettled by remember { mutableStateOf(true) }
    val bounds = remember(group.id) { mutableMapOf<String, Rect>() }
    val latestReorder by rememberUpdatedState(onCardReorder)
    val latestCards by rememberUpdatedState(group.cards)

    LaunchedEffect(group.cards) {
        if (dragId == null) {
            order = group.cards
            val ids = group.cards.map { it.id }.toSet()
            bounds.keys.retainAll(ids)
        }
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
                        if (hit != null) {
                            dragId = hit.key
                            reorderSettled = true
                            pointerRoot = root
                            grabOffset = root - hit.value.topLeft
                            dragSize = IntSize(
                                hit.value.width.roundToInt(),
                                hit.value.height.roundToInt()
                            )
                        }
                    },
                    onDrag = { change, dragAmount ->
                        val currentDrag = dragId
                        if (currentDrag != null) {
                            change.consume()
                            pointerRoot += dragAmount
                            val hovered = if (reorderSettled) {
                                bounds.entries.firstOrNull {
                                    it.key != currentDrag && it.value.contains(pointerRoot)
                                }
                            } else null
                            if (hovered != null) {
                                val from = order.indexOfFirst { it.id == currentDrag }
                                val to = order.indexOfFirst { it.id == hovered.key }
                                if (from >= 0 && to >= 0 && from != to) {
                                    val list = order.toMutableList()
                                    val item = list.removeAt(from)
                                    list.add(to, item)
                                    order = list
                                    reorderSettled = false
                                }
                            }
                        }
                    },
                    onDragEnd = {
                        val id = dragId
                        if (id != null) {
                            val target = order.indexOfFirst { it.id == id }
                            val original = latestCards.indexOfFirst { it.id == id }
                            if (target >= 0 && original >= 0 && target != original) {
                                latestReorder(id, target)
                            }
                        }
                        dragId = null
                    },
                    onDragCancel = { dragId = null }
                )
            }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            var i = 0
            while (i < order.size) {
                val card = order[i]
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
                                bounds[card.id] = it.boundsInRoot()
                                if (card.id == dragId) reorderSettled = true
                            }
                    ) {
                        GridCell(
                            card = card,
                            def = def,
                            env = env,
                            editing = editing,
                            placeholder = editing && card.id == dragId,
                            canMoveUp = i > 0,
                            canMoveDown = i < order.lastIndex,
                            onMoveUp = { onCardMove(card.id, -1) },
                            onMoveDown = { onCardMove(card.id, 1) },
                            onRename = { onCardRename(card.id) },
                            onRemove = { onCardRemove(card.id) }
                        )
                    }
                    i++
                } else {
                    val rowIdx = mutableListOf<Int>()
                    var j = i
                    while (j < order.size && rowIdx.size < 2) {
                        val d = CardCatalog.find(order[j].key) ?: break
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
                            val item = order[idx]
                            val d = CardCatalog.find(item.key) ?: return@forEach
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .onGloballyPositioned {
                                        bounds[item.id] = it.boundsInRoot()
                                        if (item.id == dragId) reorderSettled = true
                                    }
                            ) {
                                GridCell(
                                    card = item,
                                    def = d,
                                    env = env,
                                    editing = editing,
                                    placeholder = editing && item.id == dragId,
                                    canMoveUp = idx > 0,
                                    canMoveDown = idx < order.lastIndex,
                                    onMoveUp = { onCardMove(item.id, -1) },
                                    onMoveDown = { onCardMove(item.id, 1) },
                                    onRename = { onCardRename(item.id) },
                                    onRemove = { onCardRemove(item.id) }
                                )
                            }
                        }
                        if (rowIdx.size == 1) Spacer(Modifier.weight(1f))
                    }
                    i = j
                }
            }
        }

        // 拖动中的悬浮卡片：跟随手指，原位置由虚线框占位
        val dragging = dragId?.let { id -> order.firstOrNull { it.id == id } }
        if (editing && dragging != null && dragSize.width > 0 && dragSize.height > 0) {
            val wDp = with(density) { dragSize.width.toDp() }
            val hDp = with(density) { dragSize.height.toDp() }
            val pos = pointerRoot - containerRoot - grabOffset
            Box(
                modifier = Modifier
                    .offset { IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) }
                    .width(wDp)
                    .height(hDp)
                    .graphicsLayer {
                        shadowElevation = 14.dp.toPx()
                        shape = RoundedCornerShape(16.dp)
                        clip = true
                        alpha = 0.96f
                    }
                    .background(c.surface, RoundedCornerShape(16.dp))
            ) {
                LayoutCardContent(
                    key = dragging.key,
                    env = env,
                    modifier = Modifier.fillMaxSize(),
                    titleOverride = dragging.displayTitle
                )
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
    onRemove: () -> Unit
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

/** 编辑模式卡片外壳：保留真实卡片预览，透明点击层拦截卡片自身交互并弹出操作菜单；长按整卡可拖拽排序 */
@Composable
internal fun EditableCardWrap(
    title: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRename: () -> Unit,
    onRemove: () -> Unit,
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
