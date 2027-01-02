package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DragIndicator
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.CardCatalog
import com.ldstudio.micarassistant.domain.CardDef
import com.ldstudio.micarassistant.domain.CardGridPlanner
import com.ldstudio.micarassistant.domain.CardHeight
import com.ldstudio.micarassistant.domain.CardWidth
import com.ldstudio.micarassistant.domain.LayoutCard
import com.ldstudio.micarassistant.domain.CardSize
import com.ldstudio.micarassistant.domain.DashboardInsights
import com.ldstudio.micarassistant.domain.LayoutConfig
import com.ldstudio.micarassistant.domain.LayoutDefaults
import com.ldstudio.micarassistant.domain.HeroSnap
import com.ldstudio.micarassistant.domain.LayoutGroup
import com.ldstudio.micarassistant.domain.LayoutModule
import com.ldstudio.micarassistant.domain.LayoutOps
import com.ldstudio.micarassistant.ui.components.EmptyBox
import com.ldstudio.micarassistant.ui.components.ErrorBanner
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.SecondaryButton
import com.ldstudio.micarassistant.ui.components.SectionTitle
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import kotlin.math.roundToInt

/**
 * 可定制模块页面：按布局配置渲染卡片组与卡片。
 * 编辑模式下保持与正常浏览一致的卡片外观，叠加可点击的卡片操作菜单与分组菜单，所见即所得：
 * - 长按卡片可跨卡片组拖动（虚线框占位，其余卡片/组自动重排）；
 * - 长按卡片组标题可模块内排序，拖到底部模块按钮上可跨模块移动该卡片组。
 */
@Composable
fun LayoutModuleScreen(
    state: AppUiState,
    vm: MainViewModel,
    moduleId: String,
    editing: Boolean,
    onOpenSettings: () -> Unit,
    onOpenTrip: (String, String) -> Unit,
    chipBounds: Map<String, Rect> = emptyMap(),
    onGroupDropHover: (String?) -> Unit = {},
    onHeroProgress: (Float) -> Unit = {}
) {
    LaunchedEffect(Unit) {
        vm.ensureDashboard()
        vm.ensureStatus()
        vm.ensureEfficiency()
    }
    val layout = state.settings.layout
    val module = layout.modules.firstOrNull { it.id == moduleId }
    if (module == null) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
            EmptyBox("模块不存在或已删除")
        }
        return
    }
    val todayKey = TimeUtil.todayCst()
    val insights = remember(state.dashboard, todayKey) {
        DashboardInsights.of(state.dashboard, todayKey)
    }
    val env = LayoutCardEnv(
        state = state,
        privacyMode = state.settings.privacyMode,
        onOpenTrip = onOpenTrip,
        insights = insights
    )
    val c = LocalMicarColors.current
    val density = LocalDensity.current

    var renameGroupId by remember { mutableStateOf<String?>(null) }
    var pickerGroupId by remember { mutableStateOf<String?>(null) }
    // 重命名卡片：记录所属分组与卡片 id（同一卡片可出现在多个分组，实例独立命名）
    var renameCardTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    // 调整卡片尺寸：记录所属分组与卡片 id
    var resizeCardTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    // 菜单里的「移动到模块 / 移动到卡片组」选择弹窗目标
    var moveGroupPick by remember { mutableStateOf<String?>(null) }
    var moveCardPick by remember { mutableStateOf<Pair<String, String>?>(null) }

    // ---------- 拖拽状态（卡片跨组 / 卡片组排序与跨模块） ----------
    var containerRoot by remember { mutableStateOf(Offset.Zero) }
    var draggingCardId by remember(module.id) { mutableStateOf<String?>(null) }
    var dragCardPointer by remember { mutableStateOf(Offset.Zero) }
    var dragCardGrab by remember { mutableStateOf(Offset.Zero) }
    var dragCardSize by remember { mutableStateOf(IntSize.Zero) }
    var cardDragSettled by remember { mutableStateOf(true) }
    val cardBounds = remember(module.id) { mutableMapOf<String, Rect>() }
    val groupBounds = remember(module.id) { mutableMapOf<String, Rect>() }
    var draggingGroupId by remember(module.id) { mutableStateOf<String?>(null) }
    var groupPointer by remember { mutableStateOf(Offset.Zero) }
    var groupDragSettled by remember { mutableStateOf(true) }
    var groupHoverModule by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(module.groups) {
        if (draggingCardId == null) {
            val ids = module.groups.flatMap { it.cards }.map { it.id }.toSet()
            cardBounds.keys.retainAll(ids)
        }
        if (draggingGroupId == null) {
            val gids = module.groups.map { it.id }.toSet()
            groupBounds.keys.retainAll(gids)
        }
    }

    val onCardDragStart: (String, Offset, Offset, IntSize) -> Unit = { id, root, grab, size ->
        draggingCardId = id
        dragCardPointer = root
        dragCardGrab = grab
        dragCardSize = size
        cardDragSettled = true
        if (draggingGroupId != null) {
            draggingGroupId = null
            groupDragSettled = true
            if (groupHoverModule != null) {
                groupHoverModule = null
                onGroupDropHover(null)
            }
        }
    }
    val onCardDragMove: (Offset) -> Unit = { delta ->
        val id = draggingCardId
        if (id != null) {
            dragCardPointer += delta
            if (cardDragSettled) {
                val curModule = layout.modules.firstOrNull { it.id == moduleId }
                val curGroup = curModule?.groups?.firstOrNull { g -> g.cards.any { it.id == id } }
                val card = curGroup?.cards?.firstOrNull { it.id == id }
                if (curModule != null && curGroup != null && card != null) {
                    val pointer = dragCardPointer
                    // 优先命中其他卡片（同组即排序，跨组即移动插入到该卡片位置）
                    val hitCardId = cardBounds.entries
                        .firstOrNull { it.key != id && it.value.contains(pointer) }?.key
                    val hitGroupOfCard = hitCardId?.let { hid ->
                        curModule.groups.firstOrNull { g -> g.cards.any { it.id == hid } }
                    }
                    if (hitCardId != null && hitGroupOfCard != null) {
                        val targetIndex = hitGroupOfCard.cards.indexOfFirst { it.id == hitCardId }
                        if (hitGroupOfCard.id != curGroup.id) {
                            if (hitGroupOfCard.cards.none { it.key == card.key }) {
                                vm.saveLayout(
                                    LayoutOps.moveCardToGroup(
                                        layout, moduleId, curGroup.id, id,
                                        moduleId, hitGroupOfCard.id, targetIndex
                                    )
                                )
                                cardDragSettled = false
                            }
                        } else {
                            val fromIndex = curGroup.cards.indexOfFirst { it.id == id }
                            if (fromIndex >= 0 && targetIndex >= 0 && fromIndex != targetIndex) {
                                vm.saveLayout(
                                    LayoutOps.moveCardToGroup(
                                        layout, moduleId, curGroup.id, id,
                                        moduleId, hitGroupOfCard.id, targetIndex
                                    )
                                )
                                cardDragSettled = false
                            }
                        }
                    } else {
                        // 落在其他卡片组的空白区域：移动到该组末尾
                        val hitGroupId = groupBounds.entries
                            .firstOrNull { it.key != curGroup.id && it.value.contains(pointer) }?.key
                        val targetGroup = hitGroupId?.let { gid -> curModule.groups.firstOrNull { it.id == gid } }
                        if (targetGroup != null && targetGroup.cards.none { it.key == card.key }) {
                            vm.saveLayout(
                                LayoutOps.moveCardToGroup(
                                    layout, moduleId, curGroup.id, id,
                                    moduleId, targetGroup.id, targetGroup.cards.size
                                )
                            )
                            cardDragSettled = false
                        }
                    }
                }
            }
        }
    }
    val onCardDragEnd: () -> Unit = {
        draggingCardId = null
        cardDragSettled = true
    }
    val onCardDragCancel: () -> Unit = {
        draggingCardId = null
        cardDragSettled = true
    }

    val onGroupDragStart: (String, Offset) -> Unit = { gid, root ->
        draggingGroupId = gid
        groupPointer = root
        groupDragSettled = true
        groupHoverModule = null
        draggingCardId = null
    }
    val onGroupDragMove: (Offset) -> Unit = { delta ->
        val id = draggingGroupId
        if (id != null) {
            groupPointer += delta
            val pointer = groupPointer
            // 底部模块按钮作为跨模块放置目标（排除当前模块与固定内容模块）
            val chipHit = chipBounds.entries.firstOrNull { (mid, rect) ->
                mid != moduleId && rect.contains(pointer) &&
                    layout.modules.firstOrNull { it.id == mid }?.isFixedContent == false
            }
            if (chipHit != null) {
                if (groupHoverModule != chipHit.key) {
                    groupHoverModule = chipHit.key
                    onGroupDropHover(chipHit.key)
                }
            } else {
                if (groupHoverModule != null) {
                    groupHoverModule = null
                    onGroupDropHover(null)
                }
                if (groupDragSettled) {
                    val curModule = layout.modules.firstOrNull { it.id == moduleId }
                    val fromIndex = curModule?.groups?.indexOfFirst { it.id == id } ?: -1
                    val hit = groupBounds.entries.firstOrNull { it.key != id && it.value.contains(pointer) }?.key
                    if (curModule != null && fromIndex >= 0 && hit != null) {
                        val toIndex = curModule.groups.indexOfFirst { it.id == hit }
                        if (toIndex >= 0 && toIndex != fromIndex) {
                            vm.saveLayout(LayoutOps.reorderGroup(layout, moduleId, id, toIndex))
                            groupDragSettled = false
                        }
                    }
                }
            }
        }
    }
    val onGroupDragEnd: () -> Unit = {
        val id = draggingGroupId
        val targetId = groupHoverModule
        if (id != null && targetId != null) {
            val target = layout.modules.firstOrNull { it.id == targetId }
            val curModule = layout.modules.firstOrNull { it.id == moduleId }
            if (target != null && curModule != null &&
                curModule.groups.any { it.id == id } && !target.isFixedContent
            ) {
                vm.saveLayout(LayoutOps.moveGroupToModule(layout, moduleId, id, targetId))
                vm.notify("已移动到「${target.title}」")
            }
        }
        draggingGroupId = null
        groupDragSettled = true
        if (groupHoverModule != null) {
            groupHoverModule = null
            onGroupDropHover(null)
        }
    }
    val onGroupDragCancel: () -> Unit = {
        draggingGroupId = null
        groupDragSettled = true
        if (groupHoverModule != null) {
            groupHoverModule = null
            onGroupDropHover(null)
        }
    }

    val hasContent = module.groups.any { it.cards.isNotEmpty() }

    // 总览页顶部车辆大框：固定在底层不随滚动移动，向下滚动时淡出并收缩；
    // 滚动停止时按阈值自动吸附：上移超过大框高度 20% 收起，下拉超过 50% 展开。
    val showHero = moduleId == LayoutDefaults.DASHBOARD && !editing
    val scrollState = rememberScrollState()
    val heroPx = with(density) { DashboardHeroHeight.toPx() }.coerceAtLeast(1f)
    // 顶部状态栏 + 顶栏高度：大框从屏幕顶（含状态栏）开始绘制，顶栏透明叠在其上
    val heroTopInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + MicarTopBarHeight
    val heroTotalHeight = heroTopInset + DashboardHeroHeight
    var heroExpanded by remember(showHero) { mutableStateOf(true) }
    LaunchedEffect(showHero) {
        if (!showHero) {
            onHeroProgress(0f)
            return@LaunchedEffect
        }
        snapshotFlow { (scrollState.value / heroPx).coerceIn(0f, 1f) }
            .collect { onHeroProgress(it) }
    }
    LaunchedEffect(showHero) {
        if (!showHero) return@LaunchedEffect
        snapshotFlow { scrollState.isScrollInProgress }
            .collect { scrolling ->
                if (!scrolling) {
                    val v = scrollState.value
                    val collapseTarget = heroPx.roundToInt().coerceIn(0, scrollState.maxValue)
                    when {
                        v <= 0 -> heroExpanded = true
                        collapseTarget > 0 && v >= collapseTarget -> heroExpanded = false
                        else -> {
                            val target = HeroSnap.target(v, heroPx, collapseTarget, heroExpanded)
                            if (target != null) {
                                heroExpanded = target == 0
                                scrollState.animateScrollTo(target)
                            }
                        }
                    }
                }
            }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { containerRoot = it.positionInRoot() }
    ) {
        if (showHero) {
            DashboardHero(
                state = state,
                onSwitchCar = { vid -> vm.switchCar(vid) },
                topInset = heroTopInset,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroTotalHeight)
                    .graphicsLayer {
                        // 在绘制阶段读取滚动值，避免每帧滚动触发整页重组
                        val p = (scrollState.value / heroPx).coerceIn(0f, 1f)
                        val scale = 1f - 0.07f * p
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        alpha = 1f - p
                    }
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
        ) {
            if (showHero) Spacer(Modifier.height(heroTotalHeight))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (showHero) {
                            Modifier.drawBehind {
                                // 内容上沿向上羽化 40dp 融入大框底部，避免图片与页面背景生硬分割
                                val feather = 40.dp.toPx()
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(c.bgTop.copy(alpha = 0f), c.bgTop),
                                        startY = -feather,
                                        endY = 0f
                                    ),
                                    topLeft = Offset(0f, -feather),
                                    size = Size(size.width, feather)
                                )
                                drawRect(brush = Brush.verticalGradient(listOf(c.bgTop, c.bg)))
                            }
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
            if (!state.bound) {
                ErrorBanner(
                    message = "未登录仅查看本地数据，扫码后可继续同步",
                    onRetry = onOpenSettings,
                    actionText = "去设置"
                )
            }
            if (!state.globalError.isNullOrBlank()) {
                ErrorBanner(state.globalError)
            }
            if (editing && !module.isFixedContent) {
                NoteText("长按卡片可跨卡片组拖动；长按卡片组标题可排序，拖到底部模块上可移动到其他模块；点击卡片重命名或移除。")
            }
            if (module.isFixedContent) {
                if (editing) NoteText("该模块内容固定，可在底栏隐藏、排序。")
            } else if (module.groups.isEmpty()) {
                EmptyBox(if (editing) "还没有卡片组，点下方按钮添加" else "暂无内容，进入编辑模式添加卡片组")
            } else if (!editing && !hasContent) {
                EmptyBox("暂无内容，进入编辑模式添加卡片")
            } else {
                module.groups.forEachIndexed { index, group ->
                    key(group.id) {
                        if (editing || group.cards.isNotEmpty()) {
                            LayoutGroupView(
                                group = group,
                                index = index,
                                groupCount = module.groups.size,
                                env = env,
                                editing = editing,
                                draggingCardId = draggingCardId,
                                draggingGroupId = draggingGroupId,
                                onGroupBounds = { gid, rect ->
                                    groupBounds[gid] = rect
                                    if (draggingGroupId == gid) groupDragSettled = true
                                },
                                onCardBounds = { cid, rect -> cardBounds[cid] = rect },
                                onCardDragSettled = { if (draggingCardId != null) cardDragSettled = true },
                                onCardDragStart = onCardDragStart,
                                onCardDragMove = onCardDragMove,
                                onCardDragEnd = onCardDragEnd,
                                onCardDragCancel = onCardDragCancel,
                                onGroupDragStart = onGroupDragStart,
                                onGroupDragMove = onGroupDragMove,
                                onGroupDragEnd = onGroupDragEnd,
                                onGroupDragCancel = onGroupDragCancel,
                                onRename = { renameGroupId = group.id },
                                onMove = { delta -> vm.saveLayout(LayoutOps.moveGroup(layout, module.id, group.id, delta)) },
                                onDelete = { vm.saveLayout(LayoutOps.removeGroup(layout, module.id, group.id)) },
                                onMoveToModule = { moveGroupPick = group.id },
                                onAddCard = { pickerGroupId = group.id },
                                onCardMove = { cardId, delta ->
                                    vm.saveLayout(LayoutOps.moveCard(layout, module.id, group.id, cardId, delta))
                                },
                                onCardRemove = { cardId ->
                                    vm.saveLayout(LayoutOps.removeCard(layout, module.id, group.id, cardId))
                                },
                                onCardRename = { cardId -> renameCardTarget = group.id to cardId },
                                onCardMoveToGroup = { cardId -> moveCardPick = group.id to cardId },
                                onCardResize = { cardId -> resizeCardTarget = group.id to cardId }
                            )
                        }
                    }
                }
            }
            if (editing && !module.isFixedContent) {
                SecondaryButton(
                    text = "添加卡片组",
                    onClick = { vm.saveLayout(LayoutOps.addGroup(layout, module.id, "新卡片组")) },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Outlined.Add
                )
            }
            Spacer(Modifier.height(4.dp))
            }
        }

        // 拖动中的悬浮卡片：跟随手指，原位置/目标位置由虚线框占位
        val draggingCard = draggingCardId?.let { id ->
            module.groups.asSequence()
                .flatMap { it.cards.asSequence() }
                .firstOrNull { it.id == id }
        }
        if (editing && draggingCard != null && dragCardSize.width > 0 && dragCardSize.height > 0) {
            val wDp = with(density) { dragCardSize.width.toDp() }
            val hDp = with(density) { dragCardSize.height.toDp() }
            val pos = dragCardPointer - containerRoot - dragCardGrab
            Box(
                modifier = Modifier
                    .offset { IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) }
                    .width(wDp)
                    .height(hDp)
                    .graphicsLayer {
                        shadowElevation = 14.dp.toPx()
                        shape = RoundedCornerShape(20.dp)
                        clip = true
                        alpha = 0.96f
                    }
                    .background(c.surface, RoundedCornerShape(20.dp))
            ) {
                LayoutCardContent(
                    key = draggingCard.key,
                    env = env,
                    modifier = Modifier.fillMaxSize(),
                    titleOverride = draggingCard.displayTitle,
                    width = draggingCard.width,
                    height = draggingCard.height
                )
            }
        }

        // 拖动中的卡片组标题预览
        val draggingGroup = draggingGroupId?.let { id -> module.groups.firstOrNull { it.id == id } }
        if (editing && draggingGroup != null) {
            val x = groupPointer.x - containerRoot.x - with(density) { 56.dp.toPx() }
            val y = groupPointer.y - containerRoot.y - with(density) { 52.dp.toPx() }
            Row(
                modifier = Modifier
                    .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                    .graphicsLayer {
                        shadowElevation = 10.dp.toPx()
                        shape = RoundedCornerShape(999.dp)
                        clip = true
                    }
                    .background(c.surface)
                    .border(1.dp, c.accent, RoundedCornerShape(999.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Outlined.DragIndicator,
                    contentDescription = null,
                    tint = c.accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    draggingGroup.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = c.text,
                    maxLines = 1
                )
            }
        }
    }

    val renameGroup = renameGroupId?.let { id -> module.groups.firstOrNull { it.id == id } }
    if (renameGroup != null) {
        LayoutTextInputDialog(
            title = "重命名卡片组",
            initial = renameGroup.title,
            label = "卡片组标题",
            onDismiss = { renameGroupId = null },
            onConfirm = { value ->
                vm.saveLayout(LayoutOps.renameGroup(layout, module.id, renameGroup.id, value))
                renameGroupId = null
            }
        )
    }
    val pickerGroup = pickerGroupId?.let { id -> module.groups.firstOrNull { it.id == id } }
    if (pickerGroup != null) {
        CardPickerDialog(
            group = pickerGroup,
            module = module,
            layout = layout,
            env = env,
            onDismiss = { pickerGroupId = null },
            onApply = { selectedKeys ->
                vm.saveLayout(LayoutOps.applyCardSelection(layout, module.id, pickerGroup.id, selectedKeys))
                pickerGroupId = null
            }
        )
    }
    val renameCard = renameCardTarget?.let { (gid, cid) ->
        module.groups.firstOrNull { it.id == gid }
            ?.cards?.firstOrNull { it.id == cid }
            ?.let { gid to it }
    }
    if (renameCard != null) {
        val (gid, card) = renameCard
        LayoutTextInputDialog(
            title = "重命名卡片",
            initial = card.displayTitle,
            label = "卡片名称",
            onDismiss = { renameCardTarget = null },
            onConfirm = { value ->
                vm.saveLayout(LayoutOps.renameCard(layout, module.id, gid, card.id, value))
                renameCardTarget = null
            }
        )
    }
    val resizeCard = resizeCardTarget?.let { (gid, cid) ->
        module.groups.firstOrNull { it.id == gid }
            ?.cards?.firstOrNull { it.id == cid }
            ?.let { gid to it }
    }
    if (resizeCard != null) {
        val (gid, card) = resizeCard
        val def = CardCatalog.find(card.key)
        if (def != null) {
            CardSizeDialog(
                title = card.displayTitle,
                def = def,
                width = card.width,
                height = card.height,
                onDismiss = { resizeCardTarget = null },
                onConfirm = { w, h ->
                    vm.saveLayout(LayoutOps.setCardSize(layout, module.id, gid, card.id, w, h))
                    resizeCardTarget = null
                }
            )
        }
    }
    // 菜单：移动卡片组到其他模块
    val moveGroupTarget = moveGroupPick?.let { gid -> module.groups.firstOrNull { it.id == gid } }
    if (moveGroupTarget != null) {
        val targets = layout.modules.filter { it.id != module.id && !it.isFixedContent }
        SelectTargetDialog(
            title = "移动「${moveGroupTarget.title}」到模块",
            emptyText = "没有其他可编辑模块（行程与充电内容固定）",
            options = targets.map { it.id to it.title },
            onDismiss = { moveGroupPick = null },
            onPick = { targetId ->
                val target = layout.modules.firstOrNull { it.id == targetId }
                if (target != null) {
                    vm.saveLayout(LayoutOps.moveGroupToModule(layout, module.id, moveGroupTarget.id, targetId))
                    vm.notify("已移动到「${target.title}」")
                }
                moveGroupPick = null
            }
        )
    }
    // 菜单：移动卡片到当前模块的其他卡片组
    val moveCardTarget = moveCardPick?.let { (gid, cid) ->
        module.groups.firstOrNull { it.id == gid }
            ?.cards?.firstOrNull { it.id == cid }
            ?.let { gid to it }
    }
    if (moveCardTarget != null) {
        val (gid, card) = moveCardTarget
        val targets = module.groups.filter { it.id != gid }
        SelectTargetDialog(
            title = "移动「${card.displayTitle}」到卡片组",
            emptyText = "当前模块没有其他卡片组",
            options = targets.map { it.id to it.title },
            onDismiss = { moveCardPick = null },
            onPick = { targetId ->
                val target = module.groups.firstOrNull { it.id == targetId }
                if (target != null) {
                    if (target.cards.any { it.key == card.key }) {
                        vm.notify("目标卡片组已有该卡片")
                    } else {
                        vm.saveLayout(
                            LayoutOps.moveCardToGroup(
                                layout, module.id, gid, card.id,
                                module.id, targetId, target.cards.size
                            )
                        )
                        vm.notify("已移动到「${target.title}」")
                    }
                }
                moveCardPick = null
            }
        )
    }
}

@Composable
private fun LayoutGroupView(
    group: LayoutGroup,
    index: Int,
    groupCount: Int,
    env: LayoutCardEnv,
    editing: Boolean,
    draggingCardId: String?,
    draggingGroupId: String?,
    onGroupBounds: (String, Rect) -> Unit,
    onCardBounds: (String, Rect) -> Unit,
    onCardDragSettled: (String) -> Unit,
    onCardDragStart: (String, Offset, Offset, IntSize) -> Unit,
    onCardDragMove: (Offset) -> Unit,
    onCardDragEnd: () -> Unit,
    onCardDragCancel: () -> Unit,
    onGroupDragStart: (String, Offset) -> Unit,
    onGroupDragMove: (Offset) -> Unit,
    onGroupDragEnd: () -> Unit,
    onGroupDragCancel: () -> Unit,
    onRename: () -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
    onMoveToModule: () -> Unit,
    onAddCard: () -> Unit,
    onCardMove: (String, Int) -> Unit,
    onCardRemove: (String) -> Unit,
    onCardRename: (String) -> Unit,
    onCardMoveToGroup: (String) -> Unit,
    onCardResize: (String) -> Unit
) {
    val c = LocalMicarColors.current
    var menu by remember { mutableStateOf(false) }
    var headerRoot by remember { mutableStateOf(Offset.Zero) }
    val latestGroupStart by rememberUpdatedState(onGroupDragStart)
    val latestGroupMove by rememberUpdatedState(onGroupDragMove)
    val latestGroupEnd by rememberUpdatedState(onGroupDragEnd)
    val latestGroupCancel by rememberUpdatedState(onGroupDragCancel)
    val dragging = editing && draggingGroupId == group.id

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { onGroupBounds(group.id, it.boundsInRoot()) }
    ) {
        MicarCard(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = if (dragging) 0.5f else 1f },
            padding = 11.dp
        ) {
            if (editing) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { headerRoot = it.positionInRoot() }
                        .pointerInput(editing, group.id) {
                            if (!editing) return@pointerInput
                            detectDragGesturesAfterLongPress(
                                onDragStart = { local -> latestGroupStart(group.id, headerRoot + local) },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    latestGroupMove(dragAmount)
                                },
                                onDragEnd = { latestGroupEnd() },
                                onDragCancel = { latestGroupCancel() }
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Outlined.DragIndicator,
                        contentDescription = "拖动卡片组",
                        tint = c.muted,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        group.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = c.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box {
                        IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Outlined.MoreVert,
                                contentDescription = "分组操作",
                                tint = c.text2,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("重命名") }, onClick = { menu = false; onRename() })
                            DropdownMenuItem(text = { Text("移动到模块…") }, onClick = { menu = false; onMoveToModule() })
                            DropdownMenuItem(
                                text = { Text("上移") },
                                enabled = index > 0,
                                onClick = { menu = false; onMove(-1) }
                            )
                            DropdownMenuItem(
                                text = { Text("下移") },
                                enabled = index < groupCount - 1,
                                onClick = { menu = false; onMove(1) }
                            )
                            DropdownMenuItem(
                                text = { Text("删除分组", color = c.danger) },
                                onClick = { menu = false; onDelete() }
                            )
                        }
                    }
                }
            } else {
                SectionTitle(group.title)
            }
            if (group.cards.isNotEmpty() || editing) {
                Spacer(Modifier.height(6.dp))
                if (group.cards.isEmpty()) {
                    NoteText("暂无卡片，可将卡片拖到这里")
                    Spacer(Modifier.height(6.dp))
                }
                LayoutCardsGrid(
                    group = group,
                    env = env,
                    editing = editing,
                    draggingCardId = draggingCardId,
                    onCardBounds = onCardBounds,
                    onDragSettled = onCardDragSettled,
                    onDragStart = onCardDragStart,
                    onDragMove = onCardDragMove,
                    onDragEnd = onCardDragEnd,
                    onDragCancel = onCardDragCancel,
                    onCardMove = onCardMove,
                    onCardRemove = onCardRemove,
                    onCardRename = onCardRename,
                    onCardMoveToGroup = onCardMoveToGroup,
                    onCardResize = onCardResize
                )
            }
            if (editing) {
                Spacer(Modifier.height(8.dp))
                SecondaryButton(
                    text = "添加卡片",
                    onClick = onAddCard,
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Outlined.Add
                )
            }
        }
    }
}

/** 通用单选目标对话框：用于「移动到模块」「移动到卡片组」 */
@Composable
private fun SelectTargetDialog(
    title: String,
    emptyText: String,
    options: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit
) {
    val c = LocalMicarColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = {
            Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        text = {
            if (options.isEmpty()) {
                Text(emptyText, style = MaterialTheme.typography.bodyMedium, color = c.muted)
            } else {
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    options.forEach { (id, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onPick(id) }
                                .padding(horizontal = 8.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyMedium, color = c.text)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

/** 卡片在添加选择器中的归属状态：卡组内 / 待添加 / 待移除 / 本模块其他卡组 / 其他模块（全局） */
private enum class PickerCardStatus(val label: String) {
    NONE("未添加"),
    IN_GROUP("卡组已添加"),
    PENDING_ADD("将添加"),
    PENDING_REMOVE("将移除"),
    IN_MODULE("模块已有"),
    IN_GLOBAL("全局已有")
}

/**
 * 卡片选择器：按来源分组，以真实卡片外观展示；点击卡片切换选中状态（再点一次取消），
 * 点「完成」统一应用（添加选中、移除取消的卡片），点「取消」不保存任何改动。
 */
@Composable
private fun CardPickerDialog(
    group: LayoutGroup,
    module: LayoutModule,
    layout: LayoutConfig,
    env: LayoutCardEnv,
    onDismiss: () -> Unit,
    onApply: (Set<String>) -> Unit
) {
    val c = LocalMicarColors.current
    val originalKeys = remember(group.cards) { group.cards.map { it.key }.toSet() }
    val moduleKeys = remember(module.groups) { module.groups.flatMap { it.cards }.map { it.key }.toSet() }
    val globalKeys = remember(layout.modules) {
        layout.modules.flatMap { it.groups }.flatMap { it.cards }.map { it.key }.toSet()
    }
    var selectedKeys by remember(group.cards) { mutableStateOf(originalKeys) }
    fun statusOf(key: String): PickerCardStatus = when {
        key in originalKeys && key in selectedKeys -> PickerCardStatus.IN_GROUP
        key in originalKeys && key !in selectedKeys -> PickerCardStatus.PENDING_REMOVE
        key in selectedKeys -> PickerCardStatus.PENDING_ADD
        key in moduleKeys -> PickerCardStatus.IN_MODULE
        key in globalKeys -> PickerCardStatus.IN_GLOBAL
        else -> PickerCardStatus.NONE
    }
    fun toggle(key: String) {
        selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = {
            Text(
                "添加卡片到「${group.title}」",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 500.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item(key = "picker_hint") {
                    NoteText("点击卡片切换添加或取消添加，点「完成」后生效；点「取消」不会保存。")
                }
                CardCatalog.grouped().forEach { (category, defs) ->
                    item(key = "header_$category") {
                        Text(
                            category,
                            style = MaterialTheme.typography.labelMedium,
                            color = c.muted,
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                        )
                    }
                    var i = 0
                    while (i < defs.size) {
                        val def = defs[i]
                        if (def.size == CardSize.Wide) {
                            item(key = "card_${def.key}") {
                                PickerCardPreview(
                                    def = def,
                                    env = env,
                                    status = statusOf(def.key),
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { toggle(def.key) }
                                )
                            }
                            i += 1
                        } else {
                            val rowDefs = mutableListOf<CardDef>()
                            while (i < defs.size && rowDefs.size < 2 && defs[i].size != CardSize.Wide) {
                                rowDefs += defs[i]
                                i += 1
                            }
                            item(key = "row_${rowDefs.joinToString("_") { it.key }}") {
                                val synthetic = rowDefs.map { LayoutCard(id = it.key, key = it.key) }
                                val rowPlan = CardGridPlanner.plan(synthetic).firstOrNull()
                                val rowHeight = cardHeightDp(rowPlan?.rowHeight ?: CardHeight.Low)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(rowHeight),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    rowDefs.forEachIndexed { idx, d ->
                                        val cell = rowPlan?.cells?.getOrNull(idx)
                                        PickerCardPreview(
                                            def = d,
                                            env = env,
                                            status = statusOf(d.key),
                                            width = cell?.width ?: CardWidth.Auto,
                                            height = cell?.contentHeight ?: CardHeight.Auto,
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                            onClick = { toggle(d.key) }
                                        )
                                    }
                                    if (rowPlan?.cells?.size == 1 && rowPlan.cells.first().width == CardWidth.Half) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(selectedKeys) }) {
                Text("完成", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = c.muted) }
        }
    )
}

/** 选择器中的单张卡片：按真实布局样式渲染，右上角显示添加/移除状态，整卡点击切换选中 */
@Composable
private fun PickerCardPreview(
    def: CardDef,
    env: LayoutCardEnv,
    status: PickerCardStatus,
    modifier: Modifier = Modifier,
    width: CardWidth = CardWidth.Auto,
    height: CardHeight = CardHeight.Auto,
    onClick: () -> Unit
) {
    val c = LocalMicarColors.current
    val shape = RoundedCornerShape(20.dp)
    val contentModifier = if (def.size == CardSize.Wide) Modifier.fillMaxWidth() else Modifier.fillMaxSize()
    val borderColor = when (status) {
        PickerCardStatus.PENDING_ADD -> c.accent
        PickerCardStatus.IN_GROUP -> c.accent.copy(alpha = 0.45f)
        PickerCardStatus.PENDING_REMOVE -> c.border
        else -> c.accent.copy(alpha = 0.28f)
    }
    val borderWidth = if (status == PickerCardStatus.PENDING_ADD) 2.dp else 1.dp
    val contentAlpha = if (status == PickerCardStatus.PENDING_REMOVE) 0.45f else 1f
    Box(
        modifier = modifier
            .clip(shape)
            .border(borderWidth, borderColor, shape)
    ) {
        Box(modifier = Modifier.graphicsLayer { alpha = contentAlpha }) {
            LayoutCardContent(
                key = def.key,
                env = env,
                modifier = contentModifier,
                titleOverride = def.title,
                width = width,
                height = height
            )
        }
        // 透明点击层覆盖在卡片上方，拦截卡片内部交互（图表、地图等），点击整卡切换添加/取消
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(shape)
                .clickable { onClick() }
        )
        val badgeColor = when (status) {
            PickerCardStatus.NONE, PickerCardStatus.PENDING_ADD -> c.accent
            PickerCardStatus.IN_GROUP -> c.muted
            PickerCardStatus.PENDING_REMOVE -> c.danger
            PickerCardStatus.IN_MODULE, PickerCardStatus.IN_GLOBAL -> c.data
        }
        Text(
            status.label,
            style = MaterialTheme.typography.labelSmall,
            color = badgeColor,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(c.surface.copy(alpha = 0.92f))
                .border(1.dp, c.border, RoundedCornerShape(999.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
