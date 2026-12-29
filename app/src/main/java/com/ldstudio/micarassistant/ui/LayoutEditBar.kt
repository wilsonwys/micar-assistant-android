package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.domain.LayoutConfig
import com.ldstudio.micarassistant.domain.LayoutDefaults
import com.ldstudio.micarassistant.domain.LayoutModule
import com.ldstudio.micarassistant.domain.ModuleIcons
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors

fun moduleIcon(key: String): ImageVector = when (key) {
    "dashboard" -> Icons.Outlined.Dashboard
    "status" -> Icons.Outlined.Speed
    "car" -> Icons.Outlined.DirectionsCar
    "bolt" -> Icons.Outlined.Bolt
    "insights" -> Icons.Outlined.Insights
    "star" -> Icons.Outlined.Star
    "favorite" -> Icons.Outlined.FavoriteBorder
    "home" -> Icons.Outlined.Home
    "place" -> Icons.Outlined.Place
    "receipt" -> Icons.Outlined.ReceiptLong
    "flag" -> Icons.Outlined.Flag
    else -> Icons.Outlined.Widgets
}

fun layoutModuleIcon(module: LayoutModule): ImageVector {
    val key = if (module.builtIn.isNotBlank()) LayoutDefaults.iconOf(module.builtIn) else ModuleIcons.normalize(module.icon)
    return moduleIcon(key)
}

/** 编辑模式下的底栏：模块切换、新建、隐藏/显示、排序、重命名与删除（内置模块不可删除） */
@Composable
fun LayoutEditBar(
    layout: LayoutConfig,
    currentModuleId: String,
    onSelectModule: (LayoutModule) -> Unit,
    onAddModule: (String, String) -> Unit,
    onToggleVisible: (LayoutModule) -> Unit,
    onMoveModule: (LayoutModule, Int) -> Unit,
    onRenameModule: (LayoutModule, String) -> Unit,
    onDeleteModule: (LayoutModule) -> Unit
) {
    val c = LocalMicarColors.current
    var showAdd by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<LayoutModule?>(null) }
    var deleteTarget by remember { mutableStateOf<LayoutModule?>(null) }
    val current = layout.modules.firstOrNull { it.id == currentModuleId }

    Surface(color = c.surface, tonalElevation = 0.dp, shadowElevation = 8.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                layout.modules.forEach { m ->
                    val selected = m.id == currentModuleId
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) c.accentSoft else c.surface2)
                            .border(1.dp, if (selected) c.accent else c.border, RoundedCornerShape(999.dp))
                            .clickable { onSelectModule(m) }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            layoutModuleIcon(m),
                            contentDescription = null,
                            tint = if (selected) c.accent else c.text2,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            m.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (m.visible) c.text else c.muted,
                            maxLines = 1
                        )
                        if (!m.visible) {
                            Spacer(Modifier.width(3.dp))
                            Icon(
                                Icons.Outlined.VisibilityOff,
                                contentDescription = "已隐藏",
                                tint = c.muted,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.accent)
                        .clickable { showAdd = true }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, tint = c.accentInk, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("新建模块", style = MaterialTheme.typography.labelMedium, color = c.accentInk)
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    current?.title ?: "未选择模块",
                    style = MaterialTheme.typography.labelMedium,
                    color = c.text2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (current != null) {
                    val index = layout.modules.indexOfFirst { it.id == current.id }
                    IconButton(onClick = { onToggleVisible(current) }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            if (current.visible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                            contentDescription = if (current.visible) "隐藏模块" else "显示模块",
                            tint = if (current.visible) c.text2 else c.muted,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = { onMoveModule(current, -1) },
                        enabled = index > 0,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "模块上移", modifier = Modifier.size(22.dp))
                    }
                    IconButton(
                        onClick = { onMoveModule(current, 1) },
                        enabled = index < layout.modules.size - 1,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "模块下移", modifier = Modifier.size(22.dp))
                    }
                    if (current.isCustom) {
                        IconButton(onClick = { renameTarget = current }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Outlined.Edit, contentDescription = "重命名模块", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { deleteTarget = current }, modifier = Modifier.size(36.dp)) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = "删除模块",
                                tint = c.danger,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddModuleDialog(
            onDismiss = { showAdd = false },
            onConfirm = { title, icon ->
                onAddModule(title, icon)
                showAdd = false
            }
        )
    }
    renameTarget?.let { target ->
        val latest = layout.modules.firstOrNull { it.id == target.id } ?: target
        LayoutTextInputDialog(
            title = "重命名模块",
            initial = latest.title,
            label = "模块标题",
            onDismiss = { renameTarget = null },
            onConfirm = { value ->
                onRenameModule(latest, value)
                renameTarget = null
            }
        )
    }
    deleteTarget?.let { target ->
        val latest = layout.modules.firstOrNull { it.id == target.id } ?: target
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = c.surface,
            title = { Text("删除自定义模块") },
            text = { Text("删除「${latest.title}」？模块内的卡片组配置将一并删除，不影响卡片库。") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteModule(latest)
                    deleteTarget = null
                }) { Text("删除", color = c.danger) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun AddModuleDialog(onDismiss: () -> Unit, onConfirm: (String, String) -> Unit) {
    val c = LocalMicarColors.current
    var title by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf(ModuleIcons.DEFAULT) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = { Text("新建模块") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("模块标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("底栏图标", style = MaterialTheme.typography.labelSmall, color = c.muted)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ModuleIcons.KEYS.forEach { key ->
                        val sel = key == icon
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (sel) c.accentSoft else c.surface2)
                                .border(1.dp, if (sel) c.accent else c.border, RoundedCornerShape(12.dp))
                                .clickable { icon = key },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                moduleIcon(key),
                                contentDescription = key,
                                tint = if (sel) c.accent else c.text2,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(title.trim().ifBlank { "自定义模块" }, icon) },
                enabled = title.isNotBlank()
            ) { Text("创建", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
internal fun LayoutTextInputDialog(
    title: String,
    initial: String,
    label: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val c = LocalMicarColors.current
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank()
            ) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
