package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.CardCatalog
import com.ldstudio.micarassistant.domain.CardSize
import com.ldstudio.micarassistant.domain.DashboardInsights
import com.ldstudio.micarassistant.domain.LayoutGroup
import com.ldstudio.micarassistant.domain.LayoutOps
import com.ldstudio.micarassistant.ui.components.EmptyBox
import com.ldstudio.micarassistant.ui.components.ErrorBanner
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.SecondaryButton
import com.ldstudio.micarassistant.ui.components.SectionTitle
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors

/**
 * 可定制模块页面：按布局配置渲染卡片组与卡片。
 * 编辑模式下保持与正常浏览一致的卡片外观，叠加可点击的卡片操作菜单与分组菜单，所见即所得。
 */
@Composable
fun LayoutModuleScreen(
    state: AppUiState,
    vm: MainViewModel,
    moduleId: String,
    editing: Boolean,
    onOpenSettings: () -> Unit,
    onOpenTrip: (String, String) -> Unit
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
    var renameGroupId by remember { mutableStateOf<String?>(null) }
    var pickerGroupId by remember { mutableStateOf<String?>(null) }
    // 重命名卡片：记录所属分组与卡片 id（同一卡片可出现在多个分组，实例独立命名）
    var renameCardTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    val hasContent = module.groups.any { it.cards.isNotEmpty() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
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
            NoteText("长按卡片或底栏模块拖动排序；点击卡片可重命名、上移、下移或移除。")
        }
        if (module.isFixedContent) {
            if (editing) NoteText("该模块内容固定，可在底栏隐藏、排序。")
        } else if (module.groups.isEmpty()) {
            EmptyBox(if (editing) "还没有卡片组，点下方按钮添加" else "暂无内容，进入编辑模式添加卡片组")
        } else if (!editing && !hasContent) {
            EmptyBox("暂无内容，进入编辑模式添加卡片")
        } else {
            module.groups.forEachIndexed { index, group ->
                if (editing || group.cards.isNotEmpty()) {
                    LayoutGroupView(
                        group = group,
                        index = index,
                        groupCount = module.groups.size,
                        env = env,
                        editing = editing,
                        onRename = { renameGroupId = group.id },
                        onMove = { delta -> vm.saveLayout(LayoutOps.moveGroup(layout, module.id, group.id, delta)) },
                        onDelete = { vm.saveLayout(LayoutOps.removeGroup(layout, module.id, group.id)) },
                        onAddCard = { pickerGroupId = group.id },
                        onCardMove = { cardId, delta ->
                            vm.saveLayout(LayoutOps.moveCard(layout, module.id, group.id, cardId, delta))
                        },
                        onCardRemove = { cardId ->
                            vm.saveLayout(LayoutOps.removeCard(layout, module.id, group.id, cardId))
                        },
                        onCardRename = { cardId -> renameCardTarget = group.id to cardId },
                        onCardReorder = { cardId, toIndex ->
                            vm.saveLayout(LayoutOps.reorderCard(layout, module.id, group.id, cardId, toIndex))
                        }
                    )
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
            onDismiss = { pickerGroupId = null },
            onPick = { key -> vm.saveLayout(LayoutOps.addCard(layout, module.id, pickerGroup.id, key)) }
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
}

@Composable
private fun LayoutGroupView(
    group: LayoutGroup,
    index: Int,
    groupCount: Int,
    env: LayoutCardEnv,
    editing: Boolean,
    onRename: () -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
    onAddCard: () -> Unit,
    onCardMove: (String, Int) -> Unit,
    onCardRemove: (String) -> Unit,
    onCardRename: (String) -> Unit,
    onCardReorder: (String, Int) -> Unit
) {
    val c = LocalMicarColors.current
    var menu by remember { mutableStateOf(false) }
    MicarCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp) {
        if (editing) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
        if (group.cards.isEmpty()) {
            if (editing) {
                Spacer(Modifier.height(6.dp))
                NoteText("暂无卡片")
            }
        } else {
            Spacer(Modifier.height(8.dp))
            LayoutCardsGrid(
                group = group,
                env = env,
                editing = editing,
                onCardMove = onCardMove,
                onCardRemove = onCardRemove,
                onCardRename = onCardRename,
                onCardReorder = onCardReorder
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

/** 卡片选择器：按来源分组列出全部可组件化卡片；同一卡片加入其他卡片组后仍可选择 */
@Composable
private fun CardPickerDialog(group: LayoutGroup, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val c = LocalMicarColors.current
    val existing = group.cards.map { it.key }.toSet()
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
                modifier = Modifier.heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CardCatalog.grouped().forEach { (category, defs) ->
                    item(key = "header_$category") {
                        Text(
                            category,
                            style = MaterialTheme.typography.labelMedium,
                            color = c.muted,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                        )
                    }
                    items(defs, key = { it.key }) { def ->
                        val added = def.key in existing
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = !added) { onPick(def.key) }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                def.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (added) c.muted else c.text,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (added) "已添加" else when (def.size) {
                                    CardSize.Kpi, CardSize.Info -> "小卡片"
                                    CardSize.Wide -> "整行"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (added) c.muted else c.accent,
                                fontWeight = if (added) FontWeight.Normal else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成", fontWeight = FontWeight.SemiBold) }
        }
    )
}
