package com.ldstudio.micarassistant.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.ldstudio.micarassistant.core.SyncPhases
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.LayoutConfig
import com.ldstudio.micarassistant.domain.LayoutDefaults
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
        Surface(modifier = Modifier.fillMaxSize(), color = c.bg) {
            when {
                state.bootLoading || !state.settingsLoaded -> Box(
                    modifier = Modifier.fillMaxSize().systemBarsPadding(),
                    contentAlignment = Alignment.Center
                ) { LoadingBox("正在启动…") }
                !state.bound && !state.hasLocalData -> LoginScreen(state = state, vm = vm)
                else -> MainScaffold(state = state, vm = vm)
            }
        }
    }
}

@Composable
private fun MainScaffold(state: AppUiState, vm: MainViewModel) {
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
    val syncClock = rememberSyncClock(state.syncState.running)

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
            LayoutDefaults.STATUS -> "车况"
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
        containerColor = c.bg,
        topBar = {
            MicarTopBar(
                title = title,
                subtitle = if (editing) {
                    "卡片跨组拖 · 卡片组跨模块移"
                } else if (state.syncState.running) {
                    val p = state.syncState.progress
                    "第 ${p.phaseNumber}/${p.phaseCount} 阶段 · ${SyncPhases.label(state.syncState.phase)} · ${(p.overall * 100).toInt()}%"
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
                NavigationBar(containerColor = c.surface, tonalElevation = 0.dp) {
                    visibleModules.forEach { module ->
                        val selected = route == module.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateModule(module.route) },
                            icon = {
                                Icon(
                                    layoutModuleIcon(module),
                                    contentDescription = module.title
                                )
                            },
                            label = {
                                Text(
                                    module.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = c.accent,
                                selectedTextColor = c.accent,
                                indicatorColor = c.accentSoft,
                                unselectedIconColor = c.muted,
                                unselectedTextColor = c.muted
                            )
                        )
                    }
                }
            }
        }
    ) { inner ->
        Column(modifier = Modifier.padding(inner).consumeWindowInsets(inner)) {
            if (state.syncState.running) {
                SyncProgressBanner(
                    sync = state.syncState,
                    now = syncClock,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                )
            }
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
                composable("status") {
                    LayoutModuleScreen(
                        state = state,
                        vm = vm,
                        moduleId = LayoutDefaults.STATUS,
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

@OptIn(ExperimentalMaterial3Api::class)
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
    syncRunning: Boolean,
    editing: Boolean,
    canEdit: Boolean,
    onToggleEdit: () -> Unit,
    onCancelEdit: () -> Unit,
    onResetLayout: () -> Unit
) {
    val c = LocalMicarColors.current
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = c.bg,
            titleContentColor = c.text,
            navigationIconContentColor = c.text,
            actionIconContentColor = c.text2
        ),
        navigationIcon = {
            if (showBack) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
            }
        },
        title = {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        actions = {
            if (editing) {
                TextButton(onClick = onResetLayout) {
                    Text("重置", color = c.text2)
                }
                TextButton(onClick = onCancelEdit) {
                    Text("取消", color = c.text2)
                }
                TextButton(onClick = onToggleEdit) {
                    Text("完成", color = c.accent, fontWeight = FontWeight.SemiBold)
                }
            } else {
                if (canEdit) {
                    IconButton(onClick = onToggleEdit) {
                        Icon(Icons.Outlined.Edit, contentDescription = "编辑布局")
                    }
                }
                IconButton(onClick = onSync, enabled = !syncRunning) {
                    if (syncRunning) {
                        CircularProgressIndicator(
                            color = c.accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.padding(6.dp)
                        )
                    } else {
                        Icon(Icons.Outlined.Sync, contentDescription = "同步")
                    }
                }
                // 同步与设置之间：隐私按钮，闭眼=隐私模式（脱敏车牌/地址），睁眼=公开（显示完整信息）
                IconButton(onClick = onTogglePrivacy) {
                    Icon(
                        imageVector = if (privacyMode) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (privacyMode) {
                            "隐私模式已开启，点击显示完整车牌与地址"
                        } else {
                            "隐私模式已关闭，点击脱敏车牌与地址"
                        },
                        tint = if (privacyMode) c.accent else c.text2
                    )
                }
                IconButton(onClick = onSettings) {
                    Icon(Icons.Outlined.Settings, contentDescription = "设置")
                }
            }
        }
    )
}
