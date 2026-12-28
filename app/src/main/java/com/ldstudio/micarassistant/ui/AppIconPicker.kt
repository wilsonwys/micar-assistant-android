package com.ldstudio.micarassistant.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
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

private data class PendingIcon(val key: String, val bitmap: Bitmap?)

/** 应用图标选择：一行三个方框（新图标 / 老图标 / ＋自定义），确认后切换并重启应用 */
@Composable
fun AppIconSection(vm: MainViewModel, current: String) {
    val c = LocalMicarColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<PendingIcon?>(null) }
    var savedCustom by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(Unit) {
        savedCustom = withContext(Dispatchers.IO) {
            val file = AppIconManager.customIconFile(context)
            if (file.exists()) runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() else null
        }
    }

    val pickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bitmap = AppIconManager.loadIconBitmap(context, uri)
        if (bitmap != null) {
            pending = PendingIcon(AppIconManager.CUSTOM, bitmap)
        } else {
            Toast.makeText(context, "图片读取失败，请换一张", Toast.LENGTH_SHORT).show()
        }
    }

    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle("应用图标", meta = "确认后重启生效")
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IconTile(
                label = "新图标",
                selected = current == AppIconManager.NEW,
                modifier = Modifier.weight(1f),
                onClick = { pending = PendingIcon(AppIconManager.NEW, null) }
            ) {
                Image(
                    painter = painterResource(R.mipmap.ic_launcher_new),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            IconTile(
                label = "老图标",
                selected = current == AppIconManager.OLD,
                modifier = Modifier.weight(1f),
                onClick = { pending = PendingIcon(AppIconManager.OLD, null) }
            ) {
                OldIconArt()
            }
            IconTile(
                label = "自定义",
                selected = current == AppIconManager.CUSTOM,
                modifier = Modifier.weight(1f),
                onClick = { pickLauncher.launch("image/*") }
            ) {
                val custom = savedCustom
                if (custom != null) {
                    Image(
                        bitmap = custom.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(24.dp)
                            .background(c.accent, RoundedCornerShape(bottomStart = 10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, tint = c.accentInk, modifier = Modifier.size(15.dp))
                    }
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Add, contentDescription = null, tint = c.muted, modifier = Modifier.size(30.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        NoteText("「新图标 / 老图标」切换桌面与应用抽屉图标；点「＋」可从相册选择图片作为自定义图标（居中裁切为正方形，以带该图标的桌面快捷方式呈现）。确认后重启应用生效。")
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
                        when (target.key) {
                            AppIconManager.NEW -> Image(
                                painter = painterResource(R.mipmap.ic_launcher_new),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            AppIconManager.OLD -> OldIconArt()
                            else -> target.bitmap?.let {
                                Image(
                                    bitmap = it.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                    Text(
                        when (target.key) {
                            AppIconManager.NEW -> "将启用流线光带新图标，确认后重启应用生效。"
                            AppIconManager.OLD -> "将恢复此前的老图标，确认后重启应用生效。"
                            else -> "自定义图片将生成带该图标的桌面快捷方式；受 Android 系统限制，应用抽屉图标仍沿用新图标。确认后重启应用生效。"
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
                        val pinnedOk = withContext(Dispatchers.IO) {
                            runCatching {
                                if (target.key == AppIconManager.CUSTOM && target.bitmap != null) {
                                    val file = AppIconManager.customIconFile(context)
                                    file.outputStream().use { out ->
                                        target.bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                                    }
                                    AppIconManager.pinCustomIcon(context, target.bitmap)
                                } else {
                                    true
                                }.also {
                                    vm.saveAppIcon(target.key)
                                    AppIconManager.apply(context, target.key)
                                }
                            }.getOrElse { false }
                        }
                        if (target.key == AppIconManager.CUSTOM) savedCustom = target.bitmap
                        if (!pinnedOk) {
                            Toast.makeText(context, "桌面不支持自动添加快捷方式，可在桌面长按手动添加", Toast.LENGTH_LONG).show()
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
