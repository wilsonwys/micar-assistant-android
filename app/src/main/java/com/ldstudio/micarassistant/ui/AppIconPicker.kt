package com.ldstudio.micarassistant.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ldstudio.micarassistant.R
import com.ldstudio.micarassistant.core.AppIconManager
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.SectionTitle
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 应用图标选择：一行两个方框（图标1 / 图标2），确认后切换并重启应用 */
@Composable
fun AppIconSection(vm: MainViewModel, current: String) {
    val c = LocalMicarColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<String?>(null) }

    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle("应用图标", meta = "确认后重启生效")
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IconTile(
                label = "图标1",
                selected = current == AppIconManager.NEW,
                modifier = Modifier.weight(1f),
                onClick = { pending = AppIconManager.NEW }
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_new_preview),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            IconTile(
                label = "图标2",
                selected = current == AppIconManager.OLD,
                modifier = Modifier.weight(1f),
                onClick = { pending = AppIconManager.OLD }
            ) {
                OldIconArt()
            }
        }
        Spacer(Modifier.height(8.dp))
        NoteText("图标1 / 图标2 切换桌面与应用抽屉图标，确认后重启生效。")
    }

    val target = pending
    if (target != null) {
        AlertDialog(
            onDismissRequest = { pending = null },
            containerColor = c.surface,
            title = { Text("切换应用图标", color = c.text) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val shape = RoundedCornerShape(20.dp)
                    Box(
                        modifier = Modifier
                            .size(88.dp)
                            .clip(shape)
                            .border(BorderStroke(1.dp, c.border), shape)
                    ) {
                        if (target == AppIconManager.NEW) {
                            Image(
                                painter = painterResource(R.drawable.ic_launcher_new_preview),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            OldIconArt()
                        }
                    }
                    Text(
                        if (target == AppIconManager.NEW) {
                            "将启用图标1，确认后重启应用生效。"
                        } else {
                            "将启用图标2，确认后重启应用生效。"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.text2,
                        textAlign = TextAlign.Center
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                vm.saveAppIcon(target)
                                AppIconManager.apply(context, target)
                            }
                        }
                        AppIconManager.restart(context)
                    }
                }) { Text("确认并重启", color = c.accent) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text("取消", color = c.muted) }
            }
        )
    }
}

@Composable
private fun OldIconArt() {
    val c = LocalMicarColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.accent),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(58.dp)
        )
    }
}

@Composable
private fun IconTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val c = LocalMicarColors.current
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .border(BorderStroke(if (selected) 2.dp else 1.dp, if (selected) c.accent else c.border), shape)
        ) {
            content()
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(20.dp)
                        .clip(RoundedCornerShape(50))
                        .background(c.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = c.accentInk, modifier = Modifier.size(13.dp))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) c.accent else c.text2,
            textAlign = TextAlign.Center
        )
    }
}
