package com.neptine.mimir.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.neptine.mimir.ui.component.LocalShowToast
import com.neptine.mimir.ui.component.ToastHost
import com.neptine.mimir.ui.component.rememberToastHostState
import com.neptine.mimir.ui.theme.LocalMimirColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue

/**
 * 打开侧边栏的动作。
 *
 * 用 CompositionLocal 而不是给每个页面加参数：打开抽屉是"窗口级"能力，
 * 与页面内容无关；各页各传一个 lambda 只会让签名变长，还会让页面误以为
 * 自己拥有一个导航职责。
 */
val LocalOpenDrawer = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * 功能：装配整个应用的骨架（侧边栏 + 导航图 + Toast 宿主）
 * 参数：pendingTakeover 交接通知带来的任务标识；onTakeoverHandled 跳转完成后的清理回调；
 *       onImmersiveChanged 接管页沉浸态上报（驱动系统栏明暗）
 * 返回：无
 *
 * 一级页由抽屉承载，没有底栏。接管页是沉浸式流程，关闭抽屉手势，
 * 避免用户在接管过程中被导航打断；该页自己保留顶部返回入口。
 * 画布纯白扁平，不铺颗粒：Duet 的质感靠灰阶分层与发丝线，不靠噪点。
 */
@Composable
fun MimirApp(
    pendingTakeover: State<String?>,
    onTakeoverHandled: () -> Unit,
    onImmersiveChanged: (Boolean) -> Unit = {},
) {
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val currentTab = MimirTab.entries.firstOrNull { it.matches(currentRoute) }
    val immersive = currentRoute == ROUTE_TAKEOVER
    val toastState = rememberToastHostState()

    LaunchedEffect(immersive) { onImmersiveChanged(immersive) }

    // 系统返回统一交给下面的 PredictiveBackHandler：先关掉 NavHost 自己的返回回调，
    // 否则它注册得更晚、会抢在自定义预览之前，系统仍会画那张缩小卡片。
    DisposableEffect(navController) {
        navController.enableOnBackPressed(false)
        onDispose { navController.enableOnBackPressed(true) }
    }

    // 点「我来处理」时先跳接管页；清理标识，避免返回后又被重新跳转
    val takeoverTaskId by pendingTakeover
    LaunchedEffect(takeoverTaskId) {
        val taskId = takeoverTaskId ?: return@LaunchedEffect
        drawerState.close()
        navController.navigate(routeTakeover(taskId)) { launchSingleTop = true }
        onTakeoverHandled()
    }

    CompositionLocalProvider(
        LocalOpenDrawer provides { scope.launch { drawerState.open() } },
        LocalShowToast provides { toastState.show(it) },
    ) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            // 接管页占满屏幕且有自己的返回入口，边缘手势会与画面上的注入操作抢事件
            gesturesEnabled = !immersive,
            scrimColor = Color.Black.copy(alpha = 0.24f),
            drawerContent = {
                MimirDrawerContent(
                    currentTab = currentTab,
                    onSelect = { tab ->
                        // 页面淡入（180ms）与抽屉关闭并行：抽屉收起时新页已经就位，
                        // 看到的是"抽屉揭开新页"，而不是抽屉收完再跳一下。
                        scope.launch { drawerState.close() }
                        navController.navigateToTab(tab)
                    },
                )
            },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LocalMimirColors.current.canvas),
            ) {
                MimirNavHost(
                    navController = navController,
                    modifier = Modifier.fillMaxSize(),
                )
                // 自己接管系统返回手势：Android 16 默认会把整页缩成一张卡片再揭回上一页，
                // 页面组件在缩小过程中没有被裁掉。这里用 PredictiveBackHandler 提供回调，
                // 系统不再画那张卡片；手势完成后再走 NavHost 的 pop 转场。
                // 抽屉打开时也要接管：返回只关抽屉，不能露出后面的"返回预览"。
                val drawerOpen = drawerState.isOpen
                PredictiveBackHandler(
                    enabled = drawerOpen || navController.previousBackStackEntry != null,
                ) { progress ->
                    try {
                        progress.collect { }
                        if (drawerOpen) {
                            scope.launch { drawerState.close() }
                        } else {
                            navController.popBackStack()
                        }
                    } catch (_: CancellationException) {
                        // 手势取消，不 pop / 不关抽屉
                    }
                }
                ToastHost(state = toastState)
            }
        }
    }
}

/**
 * 功能：切换到某个一级页面
 * 参数：tab 目标一级页
 * 返回：无
 *
 * popUpTo(startDestination) + saveState/restoreState 让各 tab 保留滚动位置，
 * 且返回栈不会因为反复切页而无限增长。
 */
fun NavHostController.navigateToTab(tab: MimirTab) {
    navigate(tab.targetRoute) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}