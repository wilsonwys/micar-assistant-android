package com.ldstudio.micarassistant.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ldstudio.micarassistant.core.AppIconManager
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.LayoutConfig
import com.ldstudio.micarassistant.domain.LayoutDefaults
import com.ldstudio.micarassistant.domain.LayoutModule
import com.ldstudio.micarassistant.domain.LayoutOps
import com.ldstudio.micarassistant.ui.components.LoadingBox
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import com.ldstudio.micarassistant.ui.theme.MicarTheme
import kotlinx.coroutines.delay

@Composable
fun MicarRoot(vm: MainViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val darkTheme = when (state.settings.theme) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    LaunchedEffect(Unit) {
        vm.events.collect { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(state.bootLoading, state.settings.appIcon) {
        if (!state.bootLoading) AppIconManager.apply(context, state.settings.appIcon)
    }
    MicarTheme(darkTheme = darkTheme) {
        val c = LocalMicarColors.current
        // 顶部略亮、向下沉入近黑的微渐变画布，避免大面积纯色发闷
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(c.bgTop, c.bg)))
        ) {
            when {
                state.bootLoading || !state.settingsLoaded -> Box(
                    modifier = Modifier.fillMaxSize().systemBarsPadding(),
                    contentAlignment = Alignment.Center
                ) { LoadingBox("正在启动…") }
                !state.bound && !state.hasLocalData -> LoginScreen(state = state, vm = vm)
                else -> MainScaffold(state = state, vm = vm, darkTheme = darkTheme)
            }
        }
    }
}

@Composable
private fun MainScaffold(state: AppUiState, vm: MainViewModel, darkTheme: Boolean) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val routePattern = backStack?.destination?.route ?: "start"
    val rawRoute = if (routePattern == "module/{moduleId}") {
        "module/" + (backStack?.arguments?.getString("moduleId") ?: "")
    } else routePattern
    val layout = state.settings.layout
    val visibleModules = layout.modules.filter { it.visible }
    val firstVisibleRoute = (visibleModules.firstOrNull() ?: layout.modules.firstOrNull())?.route ?: "dashboard"
    // 启动根路由 "start" 直接渲染第一个可见模块，支持自定义模块作为首屏且保留返回栈根
    val route = if (rawRoute == "start") firstVisibleRoute else rawRoute
    val currentModule = layout.modules.firstOrNull { it.route == route }
    val isTop = currentModule != null
    var editing by rememberSaveable { mutableStateOf(false) }
    // 进入编辑模式时的布局快照：点「取消」时恢复，丢弃本次编辑的全部改动
    var editSnapshot by remember { mutableStateOf<LayoutConfig?>(null) }
    var resetConfirm by remember { mutableStateOf(false) }
    // 编辑模式下模块按钮的窗口坐标，以及拖动卡片组时悬停的目标模块
    val editBarChipBounds = remember { mutableMapOf<String, Rect>() }
    var groupDropTarget by remember { mutableStateOf<String?>(null) }
    val c = LocalMicarColors.current

    fun navigateModule(target: String) {
        if (target == route) return
        navController.navigate(target) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val openTrip: (String, String) -> Unit = { tripId, date ->
        vm.focusTrip(tripId, date)
        navigateModule("trips")
    }

    fun cancelEdit() {
        val snapshot = editSnapshot
        editSnapshot = null
        editing = false
        groupDropTarget = null
        if (snapshot != null) vm.saveLayout(snapshot)
    }

    fun toggleEdit() {
        if (!editing && rawRoute == "start") {
            // 进入编辑模式时把根路由上的首屏模块落到真实路由，避免排序/隐藏模块时编辑页跟着跳动
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
            }
        }
        editSnapshot = if (editing) null else layout
        editing = !editing
        groupDropTarget = null
    }

    BackHandler(enabled = editing) { cancelEdit() }

    // 退出编辑模式后若当前模块被隐藏/删除（含导入备份后自定义模块消失），跳回第一个可见模块
    LaunchedEffect(editing, route, layout) {
        if (!editing && (isTop || rawRoute.startsWith("module/"))) {
            val m = layout.modules.firstOrNull { it.route == route }
            if (m == null || !m.visible) navigateModule(firstVisibleRoute)
        }
    }

    val title = when {
        editing -> "编辑布局"
        currentModule != null -> when (currentModule.builtIn) {
            LayoutDefaults.DASHBOARD -> "总览"
            LayoutDefaults.TRIPS -> "行程与足迹"
            LayoutDefaults.EFFICIENCY -> "统计"
            LayoutDefaults.CHARGING -> "充电"
            else -> currentModule.title
        }
        route == "settings" -> "设置"
        route == "records" -> "原始记录"
        route == "about" -> "关于与更新日志"
        route == "tariff" -> "电价设置"
        else -> "米车助手"
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            MicarTopBar(
                title = title,
                subtitle = if (editing) {
                    "卡片跨组拖 · 卡片组跨模块移"
                } else if (state.syncState.running) {
                    "正在同步…"
                } else if (!state.bound) {
                    "未登录，仅查看本地数据"
                } else {
                    val last = state.syncState.lastOk ?: state.dashboard?.cursor?.lastOk
                    if (last != null) "最后同步 ${TimeUtil.formatSync(last)}" else "尚未同步"
                },
                showBack = !isTop && !editing && rawRoute != "start",
                onBack = { navController.popBackStack() },
                onSync = { vm.syncNow() },
                onTogglePrivacy = { vm.togglePrivacyMode() },
                privacyMode = state.settings.privacyMode,
                onSettings = { navController.navigate("settings") },
                darkTheme = darkTheme,
                onToggleTheme = { vm.setTheme(if (darkTheme) "light" else "dark") },
                syncRunning = state.syncState.running,
                editing = editing,
                canEdit = isTop,
                onToggleEdit = { toggleEdit() },
                onCancelEdit = { cancelEdit() },
                onResetLayout = { resetConfirm = true }
            )
        },
        bottomBar = {
            if (editing) {
                LayoutEditBar(
                    layout = layout,
                    currentModuleId = currentModule?.id ?: "",
                    chipBounds = editBarChipBounds,
                    dropTargetId = groupDropTarget,
                    onSelectModule = { m -> navigateModule(m.route) },
                    onAddModule = { title, icon ->
                        val id = LayoutOps.newCustomModuleId(layout)
                        vm.saveLayout(LayoutOps.addCustomModule(layout, title, icon, id))
                        navigateModule("module/$id")
                    },
                    onToggleVisible = { m ->
                        if (m.visible && layout.modules.count { it.visible } <= 1) {
                            vm.notify("至少保留一个显示的模块")
                        } else {
                            vm.saveLayout(LayoutOps.setModuleVisible(layout, m.id, !m.visible))
                        }
                    },
                    onMoveModule = { m, delta ->
                        vm.saveLayout(LayoutOps.moveModule(layout, m.id, delta))
                    },
                    onReorderModule = { m, toIndex ->
                        vm.saveLayout(LayoutOps.reorderModule(layout, m.id, toIndex))
                    },
                    onRenameModule = { m, title ->
                        vm.saveLayout(LayoutOps.renameModule(layout, m.id, title))
                    },
                    onDeleteModule = { m ->
                        val next = layout.modules.firstOrNull { it.id != m.id && it.visible }?.route
                            ?: layout.modules.firstOrNull { it.id != m.id }?.route
                            ?: LayoutDefaults.DASHBOARD
                        vm.saveLayout(LayoutOps.removeModule(layout, m.id))
                        if (currentModule?.id == m.id) navigateModule(next)
                    }
                )
            } else if (isTop) {
                MicarBottomBar(
                    modules = visibleModules,
                    currentRoute = route,
                    onSelect = { navigateModule(it) }
                )
            }
        }
    ) { inner ->
        Column(modifier = Modifier.padding(inner).consumeWindowInsets(inner)) {
            if (editing && currentModule?.isFixedContent == true) {
                Text(
                    "该模块内容固定，仅支持隐藏与排序",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                )
            }
            NavHost(
                navController = navController,
                startDestination = "start",
                // 输入法弹出时收缩内容区，避免靠下的输入框被键盘遮挡（各页面可滚动查看）
                modifier = Modifier.weight(1f).imePadding()
            ) {
                // 启动根路由直接渲染第一个可见模块（支持自定义模块作为首屏）
                composable("start") {
                    val first = state.settings.layout.modules.filter { it.visible }.firstOrNull()
                        ?: state.settings.layout.modules.firstOrNull()
                    when (first?.builtIn) {
                        LayoutDefaults.TRIPS -> TripsScreen(state = state, vm = vm)
                        LayoutDefaults.CHARGING -> ChargingScreen(
                            state = state,
                            vm = vm,
                            onOpenTariff = { navController.navigate("tariff") }
                        )
                        else -> LayoutModuleScreen(
                            state = state,
                            vm = vm,
                            moduleId = first?.id ?: LayoutDefaults.DASHBOARD,
                            editing = editing,
                            onOpenSettings = { navController.navigate("settings") },
                            onOpenTrip = openTrip,
                            chipBounds = editBarChipBounds,
                            onGroupDropHover = { groupDropTarget = it }
                        )
                    }
                }
                composable("dashboard") {
                    LayoutModuleScreen(
                        state = state,
                        vm = vm,
                        moduleId = LayoutDefaults.DASHBOARD,
                        editing = editing,
                        onOpenSettings = { navController.navigate("settings") },
                        onOpenTrip = openTrip,
                        chipBounds = editBarChipBounds,
                        onGroupDropHover = { groupDropTarget = it }
                    )
                }
                composable("trips") {
                    TripsScreen(state = state, vm = vm)
                }
                composable("charging") {
                    ChargingScreen(
                        state = state,
                        vm = vm,
                        onOpenTariff = { navController.navigate("tariff") }
                    )
                }
                composable("efficiency") {
                    LayoutModuleScreen(
                        state = state,
                        vm = vm,
                        moduleId = LayoutDefaults.EFFICIENCY,
                        editing = editing,
                        onOpenSettings = { navController.navigate("settings") },
                        onOpenTrip = openTrip,
                        chipBounds = editBarChipBounds,
                        onGroupDropHover = { groupDropTarget = it }
                    )
                }
                composable(
                    route = "module/{moduleId}",
                    arguments = listOf(navArgument("moduleId") { type = NavType.StringType })
                ) { entry ->
                    val id = entry.arguments?.getString("moduleId").orEmpty()
                    LayoutModuleScreen(
                        state = state,
                        vm = vm,
                        moduleId = id,
                        editing = editing,
                        onOpenSettings = { navController.navigate("settings") },
                        onOpenTrip = openTrip,
                        chipBounds = editBarChipBounds,
                        onGroupDropHover = { groupDropTarget = it }
                    )
                }
                composable("settings") {
                    SettingsScreen(
                        state = state,
                        vm = vm,
                        onOpenRecords = { navController.navigate("records") },
                        onOpenAbout = { navController.navigate("about") }
                    )
                }
                composable("records") {
                    RecordsScreen(state = state, vm = vm)
                }
                composable("about") {
                    AboutScreen(onShareApk = { vm.shareApk() })
                }
                composable("tariff") {
                    TariffScreen(state = state, vm = vm)
                }
            }
        }
    }

    if (resetConfirm) {
        AlertDialog(
            onDismissRequest = { resetConfirm = false },
            containerColor = c.surface,
            title = { Text("恢复默认布局") },
            text = { Text("将恢复默认底栏模块与卡片排列，自定义模块和卡片组配置会被清空。") },
            confirmButton = {
                TextButton(onClick = {
                    resetConfirm = false
                    vm.resetLayout()
                    editSnapshot = null
                    editing = false
                    navController.navigate(LayoutDefaults.DASHBOARD) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }) { Text("恢复", color = c.danger) }
            },
            dismissButton = { TextButton(onClick = { resetConfirm = false }) { Text("取消") } }
        )
    }
}

@Composable
private fun MicarTopBar(
    title: String,
    subtitle: String,
    showBack: Boolean,
    onBack: () -> Unit,
    onSync: () -> Unit,
    onTogglePrivacy: () -> Unit,
    privacyMode: Boolean,
    onSettings: () -> Unit,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    syncRunning: Boolean,
    editing: Boolean,
    canEdit: Boolean,
    onToggleEdit: () -> Unit,
    onCancelEdit: () -> Unit,
    onResetLayout: () -> Unit
) {
    val c = LocalMicarColors.current
    // 自绘顶栏：大标题 + 轻量圆形图标按钮，比默认 TopAppBar 更紧凑
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(58.dp)
            .padding(start = if (showBack) 10.dp else 18.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showBack) {
            MicarActionButton(onClick = onBack, contentDescription = "返回", tint = c.text) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = c.text, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(4.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp
                ),
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (editing) {
            TextButton(onClick = onResetLayout, modifier = Modifier.height(34.dp)) {
                Text("重置", style = MaterialTheme.typography.labelMedium, color = c.text2)
            }
            TextButton(onClick = onCancelEdit, modifier = Modifier.height(34.dp)) {
                Text("取消", style = MaterialTheme.typography.labelMedium, color = c.text2)
            }
            TextButton(onClick = onToggleEdit, modifier = Modifier.height(34.dp)) {
                Text("完成", style = MaterialTheme.typography.labelMedium, color = c.accent, fontWeight = FontWeight.SemiBold)
            }
        } else {
            if (canEdit) {
                MicarActionButton(onClick = onToggleEdit, contentDescription = "编辑布局") {
                    Icon(Icons.Outlined.Edit, contentDescription = "编辑布局", tint = c.text2, modifier = Modifier.size(17.dp))
                }
            }
            MicarActionButton(onClick = onSync, contentDescription = "同步", enabled = !syncRunning) {
                if (syncRunning) {
                    CircularProgressIndicator(color = c.accent, strokeWidth = 2.dp, modifier = Modifier.size(15.dp))
                } else {
                    Icon(Icons.Outlined.Sync, contentDescription = "同步", tint = c.text2, modifier = Modifier.size(17.dp))
                }
            }
            // 同步与设置之间：隐私按钮，闭眼=隐私模式（脱敏车牌/地址），睁眼=公开（显示完整信息）
            MicarActionButton(
                onClick = onTogglePrivacy,
                contentDescription = if (privacyMode) "隐私模式已开启" else "隐私模式已关闭",
                tint = if (privacyMode) c.accent else c.text2,
                background = if (privacyMode) c.accentSoft else c.surface2
            ) {
                Icon(
                    imageVector = if (privacyMode) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = if (privacyMode) {
                        "隐私模式已开启，点击显示完整车牌与地址"
                    } else {
                        "隐私模式已关闭，点击脱敏车牌与地址"
                    },
                    tint = if (privacyMode) c.accent else c.text2,
                    modifier = Modifier.size(17.dp)
                )
            }
            // 深浅色快捷切换：浅色显示月亮（切深色），深色显示太阳（切浅色）
            MicarActionButton(
                onClick = onToggleTheme,
                contentDescription = if (darkTheme) "切换到浅色模式" else "切换到深色模式"
            ) {
                Icon(
                    imageVector = if (darkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                    contentDescription = if (darkTheme) "切换到浅色模式" else "切换到深色模式",
                    tint = c.text2,
                    modifier = Modifier.size(17.dp)
                )
            }
            MicarActionButton(onClick = onSettings, contentDescription = "设置") {
                Icon(Icons.Outlined.Settings, contentDescription = "设置", tint = c.text2, modifier = Modifier.size(17.dp))
            }
        }
    }
}

/** 顶栏轻量圆形图标按钮：半透明面板底 + 无描边，图标 17dp，避免默认 48dp 按钮把顶栏撑大 */
@Composable
private fun MicarActionButton(
    onClick: () -> Unit,
    contentDescription: String,
    tint: Color = LocalMicarColors.current.text2,
    background: Color? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val c = LocalMicarColors.current
    val bg = background ?: if (c.isDark) c.surface2 else c.surface
    Box(
        modifier = Modifier
            .padding(start = 6.dp)
            .size(34.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, c.border, CircleShape)
            .clickable(enabled = enabled, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** 底部悬浮胶囊导航：等比 4 项，选中项图标落入浅色胶囊、文字提亮，整体高度比默认底栏更矮 */
@Composable
private fun MicarBottomBar(
    modules: List<LayoutModule>,
    currentRoute: String,
    onSelect: (String) -> Unit
) {
    val c = LocalMicarColors.current
    val shape = RoundedCornerShape(29.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 4.dp, bottom = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .shadow(
                    elevation = if (c.isDark) 16.dp else 12.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = if (c.isDark) Color.Black.copy(alpha = 0.6f) else Color(0x33101828),
                    spotColor = if (c.isDark) Color.Black.copy(alpha = 0.8f) else Color(0x33101828)
                )
                .clip(shape)
                .background(c.surface.copy(alpha = 0.96f))
                .border(1.dp, c.border, shape)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            modules.forEach { module ->
                val selected = module.route == currentRoute
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { onSelect(module.route) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(26.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (selected) c.accentSoft else Color.Transparent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = layoutModuleIcon(module),
                            contentDescription = module.title,
                            tint = if (selected) c.accent else c.muted,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = module.title,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (selected) c.accent else c.muted,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
