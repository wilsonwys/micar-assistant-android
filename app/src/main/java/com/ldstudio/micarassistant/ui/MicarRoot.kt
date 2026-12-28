package com.ldstudio.micarassistant.ui

import android.widget.Toast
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
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ldstudio.micarassistant.core.AppIconManager
import com.ldstudio.micarassistant.core.SyncPhases
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.ui.components.LoadingBox
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import com.ldstudio.micarassistant.ui.theme.MicarTheme
import kotlinx.coroutines.delay

private data class TabItem(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val tabs = listOf(
    TabItem("dashboard", "总览", Icons.Outlined.Dashboard),
    TabItem("status", "车况", Icons.Outlined.Speed),
    TabItem("trips", "行程", Icons.Outlined.DirectionsCar),
    TabItem("efficiency", "统计", Icons.Outlined.Insights),
    TabItem("charging", "充电", Icons.Outlined.Bolt)
)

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
                state.bootLoading -> Box(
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
    val route = backStack?.destination?.route ?: "dashboard"
    val isTop = tabs.any { it.route == route }
    val c = LocalMicarColors.current
    val syncClock = rememberSyncClock(state.syncState.running)

    val title = when (route) {
        "dashboard" -> "总览"
        "trips" -> "行程与足迹"
        "charging" -> "充电"
        "efficiency" -> "统计"
        "status" -> "车况"
        "settings" -> "设置"
        "records" -> "原始记录"
        "about" -> "关于与更新日志"
        "tariff" -> "电价设置"
        else -> "米车助手"
    }

    Scaffold(
        containerColor = c.bg,
        topBar = {
            MicarTopBar(
                title = title,
                subtitle = if (state.syncState.running) {
                    val p = state.syncState.progress
                    "第 ${p.phaseNumber}/${p.phaseCount} 阶段 · ${SyncPhases.label(state.syncState.phase)} · ${(p.overall * 100).toInt()}%"
                } else if (!state.bound) {
                    "未登录，仅查看本地数据"
                } else {
                    val last = state.syncState.lastOk ?: state.dashboard?.cursor?.lastOk
                    if (last != null) "最后同步 ${TimeUtil.formatSync(last)}" else "尚未同步"
                },
                showBack = !isTop,
                onBack = { navController.popBackStack() },
                onSync = { vm.syncNow() },
                onTogglePrivacy = { vm.togglePrivacyMode() },
                privacyMode = state.settings.privacyMode,
                onSettings = { navController.navigate("settings") },
                syncRunning = state.syncState.running
            )
        },
        bottomBar = {
            if (isTop) {
                NavigationBar(containerColor = c.surface, tonalElevation = 0.dp) {
                    tabs.forEach { tab ->
                        val selected = route == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (!selected) {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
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
        NavHost(
            navController = navController,
            startDestination = "dashboard",
            // 输入法弹出时收缩内容区，避免靠下的输入框被键盘遮挡（各页面可滚动查看）
            modifier = Modifier.weight(1f).imePadding()
        ) {
            composable("dashboard") {
                DashboardScreen(
                    state = state,
                    vm = vm,
                    onOpenSettings = { navController.navigate("settings") }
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
                EfficiencyScreen(
                    state = state,
                    vm = vm,
                    onOpenTrip = { tripId, date ->
                        vm.focusTrip(tripId, date)
                        navController.navigate("trips") {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            composable("status") {
                StatusScreen(state = state, vm = vm)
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
    syncRunning: Boolean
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
    )
}
