package com.ldstudio.micarassistant.ui

import android.app.Activity
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapHoriz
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.core.view.WindowCompat
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ldstudio.micarassistant.core.AppIconManager
import com.ldstudio.micarassistant.core.AppInfo
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.core.UpdateOpenRouter
import com.ldstudio.micarassistant.domain.LayoutConfig
import com.ldstudio.micarassistant.domain.LayoutDefaults
import com.ldstudio.micarassistant.domain.LayoutModule
import com.ldstudio.micarassistant.domain.LayoutOps
import com.ldstudio.micarassistant.ui.components.LoadingBox
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import com.ldstudio.micarassistant.ui.theme.MicarTheme
import kotlinx.coroutines.delay

/** 顶栏含状态栏下方内容区的高度（透明叠在大框顶部时用于对齐大框内文字） */
val MicarTopBarHeight = 58.dp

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
    // 每天首次启动 / 回到前台跨天时检查更新；点击更新通知时弹出更新框
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.onAppForegrounded()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) { vm.onAppForegrounded() }
    LaunchedEffect(Unit) {
        UpdateOpenRouter.pending.collect { info ->
            if (info != null) {
                vm.showUpdateFromNotification(info)
                UpdateOpenRouter.consume()
            }
        }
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
            state.updateDialog?.let { info ->
                UpdateDialog(
                    info = info,
                    onIgnore = { vm.ignoreUpdate(info) },
                    onSnooze = { vm.snoozeUpdate(info) },
                    onUpdate = { vm.openUpdatePage(info) },
                    onDismiss = { vm.dismissUpdateDialog() }
                )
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
    // 顶栏右侧胶囊操作条展开状态；任意其他位置点击或路由变化时收起
    var topActionsExpanded by remember { mutableStateOf(false) }
    var showCarPicker by remember { mutableStateOf(false) }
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

    // 总览页（非编辑）时顶栏透明叠在车辆大框上，内容区延伸到状态栏下方
    val heroMode = !editing && currentModule?.builtIn == LayoutDefaults.DASHBOARD
    val heroProgress = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(route, editing) {
        if (!heroMode) heroProgress.floatValue = 0f
    }
    val subtitle = if (editing) {
        "卡片跨组拖 · 卡片组跨模块移"
    } else if (state.syncState.running) {
        "正在同步…"
    } else if (!state.bound) {
        "未登录，仅查看本地数据"
    } else {
        val last = state.syncState.lastOk ?: state.dashboard?.cursor?.lastOk
        if (last != null) "最后同步 ${TimeUtil.formatSync(last)}" else "尚未同步"
    }

    val vehicles = state.dashboard?.vehicles.orEmpty()
    val currentVehicle = state.dashboard?.vehicle
    val vehicleName = currentVehicle?.displayName?.takeIf { it.isNotBlank() } ?: AppInfo.APP_NAME
    LaunchedEffect(route, editing) { topActionsExpanded = false }

    // 模块页左上角标题统一显示当前车辆名；设置等工具页保留功能标题
    val title = when {
        editing -> "编辑布局"
        currentModule != null -> vehicleName
        route == "settings" -> "设置"
        route == "records" -> "原始记录"
        route == "about" -> "关于与更新日志"
        route == "devtools" -> "开发者调试"
        route == "tariff" -> "电价设置"
        else -> "米车助手"
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            // 真正顶栏以浮层绘制在页面之上；这里仅为非总览页预留状态栏 + 顶栏高度
            if (!heroMode) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(MicarTopBarHeight)
                )
            }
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
        Box(modifier = Modifier.padding(inner).consumeWindowInsets(inner)) {
        Column(modifier = Modifier.fillMaxSize()) {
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
                            onGroupDropHover = { groupDropTarget = it },
                            onHeroProgress = { heroProgress.floatValue = it }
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
                        onGroupDropHover = { groupDropTarget = it },
                        onHeroProgress = { heroProgress.floatValue = it }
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
                        onGroupDropHover = { groupDropTarget = it },
                        onHeroProgress = { heroProgress.floatValue = it }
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
                        onGroupDropHover = { groupDropTarget = it },
                        onHeroProgress = { heroProgress.floatValue = it }
                    )
                }
                composable("settings") {
                    SettingsScreen(
                        state = state,
                        vm = vm,
                        onOpenRecords = { navController.navigate("records") },
                        onOpenAbout = { navController.navigate("about") },
                        onOpenDevTools = { navController.navigate("devtools") }
                    )
                }
                composable("devtools") {
                    DevToolsScreen(state = state, vm = vm)
                }
                composable("records") {
                    RecordsScreen(state = state, vm = vm)
                }
                composable("about") {
                    AboutScreen(
                        onShareApk = { vm.shareApk() },
                        checkingUpdate = state.updateChecking,
                        onCheckUpdate = { vm.checkUpdateManual() }
                    )
                }
                composable("tariff") {
                    TariffScreen(state = state, vm = vm)
                }
            }
        }
        }
    }
        // 展开操作条时全屏透明遮罩：点击任意其他位置自动收起（并拦截该次点击）
        if (!editing && topActionsExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { topActionsExpanded = false })
                    }
            )
        }
        // 顶栏浮层：普通页面占用预留高度，总览页透明叠在车辆大框顶部；右侧操作条展开时覆盖标题与时间
        MicarTopBar(
            title = title,
            subtitle = subtitle,
            showBack = !isTop && !editing && rawRoute != "start",
            onBack = { navController.popBackStack() },
            onSync = {
                topActionsExpanded = false
                vm.syncNow()
            },
            onTogglePrivacy = {
                topActionsExpanded = false
                vm.togglePrivacyMode()
            },
            privacyMode = state.settings.privacyMode,
            onSettings = {
                topActionsExpanded = false
                navController.navigate("settings")
            },
            darkTheme = darkTheme,
            onToggleTheme = {
                topActionsExpanded = false
                vm.setTheme(if (darkTheme) "light" else "dark")
            },
            syncRunning = state.syncState.running,
            editing = editing,
            canEdit = isTop,
            onToggleEdit = {
                topActionsExpanded = false
                toggleEdit()
            },
            onCancelEdit = { cancelEdit() },
            onResetLayout = { resetConfirm = true },
            actionsExpanded = topActionsExpanded,
            onActionsExpandedChange = { topActionsExpanded = it },
            canSwitchCar = currentModule != null && vehicles.size > 1,
            onOpenCarPicker = { showCarPicker = true },
            modifier = Modifier.align(Alignment.TopCenter),
            overlay = heroMode,
            overlayProgress = { heroProgress.floatValue }
        )
    }

    if (showCarPicker) {
        VehicleSwitchDialog(
            vehicles = vehicles,
            currentVid = currentVehicle?.vid.orEmpty(),
            onDismiss = { showCarPicker = false },
            onPick = { vid ->
                showCarPicker = false
                vm.switchCar(vid)
            }
        )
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
    onResetLayout: () -> Unit,
    actionsExpanded: Boolean,
    onActionsExpandedChange: (Boolean) -> Unit,
    canSwitchCar: Boolean,
    onOpenCarPicker: () -> Unit,
    modifier: Modifier = Modifier,
    overlay: Boolean = false,
    overlayProgress: () -> Float = { 1f }
) {
    val c = LocalMicarColors.current
    val p = if (overlay) overlayProgress().coerceIn(0f, 1f) else 1f
    val titleColor = if (overlay) lerp(Color.White, c.text, p) else c.text
    val subColor = if (overlay) lerp(Color.White.copy(alpha = 0.82f), c.muted, p) else c.muted
    val actionTint = if (overlay) lerp(Color.White, c.text2, p) else c.text2
    val privacyTint = if (overlay) {
        lerp(Color.White, if (privacyMode) c.accent else c.text2, p)
    } else if (privacyMode) c.accent else c.text2
    // 透明质感长条胶囊：半透明底 + 细描边，内部按钮无独立底色
    val pillBg = if (overlay) {
        lerp(Color.White.copy(alpha = 0.18f), c.surface.copy(alpha = 0.78f), p)
    } else {
        c.surface.copy(alpha = if (c.isDark) 0.66f else 0.78f)
    }
    val pillBorder = if (overlay) lerp(Color.White.copy(alpha = 0.26f), c.border, p) else c.border
    val chipBg = if (overlay) lerp(Color.White.copy(alpha = 0.18f), c.surface2, p) else c.surface2
    // 胶囊展开区固定为「额外按钮数 × 34dp」，只对这块左侧区域做宽度动画：
    // 右侧箭头与设置按钮保持固定，胶囊从右向左延伸、从左向右收缩，避免整体重新布局造成跳动
    val extraCount = (if (canEdit) 1 else 0) + 3
    val extraWidth = 34.dp * extraCount
    val animatedExtraWidth by animateDpAsState(
        targetValue = if (actionsExpanded && !editing) extraWidth else 0.dp,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "topActionsWidth"
    )
    val extraFraction = if (extraWidth.value > 0f) {
        (animatedExtraWidth.value / extraWidth.value).coerceIn(0f, 1f)
    } else {
        0f
    }
    // 大框顶部叠加时随滚动进度淡入页面背景色，同时调整状态栏图标深浅
    val view = LocalView.current
    DisposableEffect(overlay, overlay && p <= 0.55f, c.isDark) {
        val activity = view.context.findActivity()
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars =
                if (overlay && p <= 0.55f) false else !c.isDark
        }
        onDispose {}
    }
    // 自绘顶栏：左侧车辆名/页面标题，右侧整条透明胶囊操作区（默认仅展开箭头 + 设置）
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (overlay) Modifier.background(c.bgTop.copy(alpha = p)) else Modifier)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(MicarTopBarHeight)
                .padding(start = if (showBack) 8.dp else 18.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showBack) {
                MicarActionButton(
                    onClick = onBack,
                    contentDescription = "返回",
                    tint = titleColor,
                    background = if (overlay) {
                        lerp(Color.White.copy(alpha = 0.16f), c.surface2, p)
                    } else {
                        null
                    },
                    borderColor = if (overlay) {
                        lerp(Color.White.copy(alpha = 0.22f), c.border, p)
                    } else {
                        null
                    }
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = titleColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 86.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp
                        ),
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (canSwitchCar) {
                        Spacer(Modifier.width(6.dp))
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(chipBg)
                                .border(
                                    1.dp,
                                    if (overlay) {
                                        lerp(Color.White.copy(alpha = 0.22f), c.border, p)
                                    } else {
                                        c.border
                                    },
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable(onClickLabel = "切换车辆", onClick = onOpenCarPicker)
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SwapHoriz,
                                contentDescription = "切换车辆",
                                tint = titleColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = subColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (editing) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .height(MicarTopBarHeight)
                    .padding(end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onResetLayout, modifier = Modifier.height(34.dp)) {
                    Text("重置", style = MaterialTheme.typography.labelMedium, color = c.text2)
                }
                TextButton(onClick = onCancelEdit, modifier = Modifier.height(34.dp)) {
                    Text("取消", style = MaterialTheme.typography.labelMedium, color = c.text2)
                }
                TextButton(onClick = onToggleEdit, modifier = Modifier.height(34.dp)) {
                    Text("完成", style = MaterialTheme.typography.labelMedium, color = c.accent, fontWeight = FontWeight.SemiBold)
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .height(MicarTopBarHeight)
                    .padding(end = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 长条透明胶囊：收起时仅 [‹ 展开][设置]；展开后向左拉长显示其余操作，
                // 展开状态位于顶栏最上层，可覆盖车辆名与更新时间
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(pillBg)
                        .border(1.dp, pillBorder, RoundedCornerShape(999.dp))
                        .padding(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 左侧展开区：宽度从 0 动画到全部按钮宽度；内容右对齐紧贴箭头并随宽度向左露出
                    Box(
                        modifier = Modifier
                            .width(animatedExtraWidth)
                            .clipToBounds(),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        if (animatedExtraWidth > 0.dp) {
                        Row(
                            modifier = Modifier
                                .requiredWidth(extraWidth)
                                .graphicsLayer { alpha = extraFraction },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (canEdit) {
                                PillActionButton(
                                    onClick = {
                                        onActionsExpandedChange(false)
                                        onToggleEdit()
                                    },
                                    contentDescription = "编辑布局"
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = "编辑布局",
                                        tint = actionTint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            PillActionButton(
                                onClick = onSync,
                                contentDescription = "同步",
                                enabled = !syncRunning
                            ) {
                                if (syncRunning) {
                                    CircularProgressIndicator(
                                        color = c.accent,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(15.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.Sync,
                                        contentDescription = "同步",
                                        tint = actionTint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            PillActionButton(
                                onClick = onTogglePrivacy,
                                contentDescription = if (privacyMode) "隐私模式已开启" else "隐私模式已关闭"
                            ) {
                                Icon(
                                    imageVector = if (privacyMode) {
                                        Icons.Outlined.VisibilityOff
                                    } else {
                                        Icons.Outlined.Visibility
                                    },
                                    contentDescription = if (privacyMode) {
                                        "隐私模式已开启，点击显示完整车牌与地址"
                                    } else {
                                        "隐私模式已关闭，点击脱敏车牌与地址"
                                    },
                                    tint = privacyTint,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            PillActionButton(
                                onClick = onToggleTheme,
                                contentDescription = if (darkTheme) "切换到浅色模式" else "切换到深色模式"
                            ) {
                                Icon(
                                    imageVector = if (darkTheme) {
                                        Icons.Outlined.LightMode
                                    } else {
                                        Icons.Outlined.DarkMode
                                    },
                                    contentDescription = if (darkTheme) "切换到浅色模式" else "切换到深色模式",
                                    tint = actionTint,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        }
                    }
                    PillActionButton(
                        onClick = { onActionsExpandedChange(!actionsExpanded) },
                        contentDescription = if (actionsExpanded) "收起更多操作" else "展开更多操作"
                    ) {
                        Icon(
                            imageVector = if (actionsExpanded) {
                                Icons.Outlined.ChevronRight
                            } else {
                                Icons.Outlined.ChevronLeft
                            },
                            contentDescription = if (actionsExpanded) "收起更多操作" else "展开更多操作",
                            tint = actionTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    PillActionButton(
                        onClick = onSettings,
                        contentDescription = "设置"
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "设置",
                            tint = actionTint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

/** 顶栏胶囊内的图标按钮：无独立底色，由外层长条胶囊统一承载透明质感 */
@Composable
private fun PillActionButton(
    onClick: () -> Unit,
    contentDescription: String,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** 顶栏轻量圆形图标按钮：半透明面板底 + 无描边，图标 17dp，避免默认 48dp 按钮把顶栏撑大 */
@Composable
private fun MicarActionButton(
    onClick: () -> Unit,
    contentDescription: String,
    tint: Color = LocalMicarColors.current.text2,
    background: Color? = null,
    borderColor: Color? = null,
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
            .border(1.dp, borderColor ?: c.border, CircleShape)
            .clickable(enabled = enabled, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** 底部通栏导航（参考小米汽车 App）：贴底全宽、顶部细分割线，选中项仅高亮图标与文字，不加胶囊底色 */
@Composable
private fun MicarBottomBar(
    modules: List<LayoutModule>,
    currentRoute: String,
    onSelect: (String) -> Unit
) {
    val c = LocalMicarColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(c.surface)
            .navigationBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(c.border)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            modules.forEach { module ->
                val selected = module.route == currentRoute
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelect(module.route) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = layoutModuleIcon(module),
                        contentDescription = module.title,
                        tint = if (selected) c.accent else c.muted,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = module.title,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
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

private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx != null) {
        if (ctx is Activity) return ctx
        ctx = (ctx as? android.content.ContextWrapper)?.baseContext
    }
    return null
}
