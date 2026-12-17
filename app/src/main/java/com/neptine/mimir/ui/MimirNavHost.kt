package com.neptine.mimir.ui

import android.animation.ValueAnimator
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.neptine.mimir.ui.screen.AuditEventScreen
import com.neptine.mimir.ui.screen.AuditScreen
import com.neptine.mimir.ui.screen.AuditTaskScreen
import com.neptine.mimir.ui.screen.CredentialScreen
import com.neptine.mimir.ui.screen.MemoryScreen
import com.neptine.mimir.ui.screen.PairingGuideScreen
import com.neptine.mimir.ui.screen.ScheduledTaskScreen
import com.neptine.mimir.ui.screen.SettingsScreen
import com.neptine.mimir.ui.screen.TakeoverScreen
import com.neptine.mimir.ui.onboarding.Onboarding
import com.neptine.mimir.ui.screen.HistoryScreen
import com.neptine.mimir.ui.screen.TaskScreen
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirMotion

/** 任务页：输入自然语言任务并创建。 */
const val ROUTE_TASK = "task"

/** 历史页：已结束任务的记录与审计入口。 */
const val ROUTE_HISTORY = "history"

/** 配置页：权限、模型与设备能力。 */
const val ROUTE_SETTINGS = "settings"

/** 配对引导页：特权服务的配对分步说明、系统跳转与手动启动。 */
const val ROUTE_PAIRING = "pairing"

/** 记忆页：配方与策略的白盒编辑，侧边栏一级模块。 */
const val ROUTE_MEMORY = "memory"

/** 凭据页：普通登录密码的加密存储，侧边栏一级模块。 */
const val ROUTE_CREDENTIALS = "credentials"

/** 定时任务页：设定时间让 Agent 自动执行，全屏展示、不挂底栏。 */
const val ROUTE_SCHEDULED = "scheduled"

/** 路由参数名：任务标识。审计回放与接管页共用。 */
const val ARG_TASK_ID = "taskId"

/** 路由参数名：审计事件主键。 */
const val ARG_EVENT_ID = "eventId"

/** 审计首页：高危操作事件流。 */
const val ROUTE_AUDIT = "audit"

/** 审计事件详情：单条事件的证据。 */
const val ROUTE_AUDIT_EVENT = "audit/event/{$ARG_EVENT_ID}"

/** 按任务回放：完整时间轴（带可选任务参数）。 */
const val ROUTE_AUDIT_TASK = "audit/task?$ARG_TASK_ID={$ARG_TASK_ID}"

/** 接管页的注册路由（带可选参数），全屏展示、不挂底栏。 */
const val ROUTE_TAKEOVER = "takeover?$ARG_TASK_ID={$ARG_TASK_ID}"

/**
 * 功能：拼出审计事件详情的导航目标串
 * 参数：eventId 审计行主键
 * 返回：可直接交给 NavController 的路由串
 */
fun routeAuditEvent(eventId: Long): String = "audit/event/$eventId"

/**
 * 功能：拼出"按任务回放"的导航目标串
 * 参数：taskId 任务标识；为空表示进入"选择任务"态
 * 返回：可直接交给 NavController 的路由串
 */
fun routeAuditTask(taskId: String? = null): String =
    if (taskId == null) "audit/task" else "audit/task?$ARG_TASK_ID=$taskId"

/**
 * 功能：拼出接管页的导航目标串
 * 参数：taskId 任务标识；为空表示无指定任务
 * 返回：可直接交给 NavController 的路由串
 */
fun routeTakeover(taskId: String? = null): String =
    if (taskId == null) "takeover" else "takeover?$ARG_TASK_ID=$taskId"

/**
 * 功能：注册应用内导航图
 * 参数：navController 导航控制器；modifier 修饰符，由外层 Scaffold 传入内边距
 * 返回：无
 */
@Composable
fun MimirNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    // 首次安装先落在设置页：四步引导在那里，先让用户配好再回任务页。
    // 引导完成或跳过后写入独立偏好，下一次启动恢复从任务页开始。
    val context = LocalContext.current
    val startRoute = remember { if (Onboarding.needsGuide(context)) ROUTE_SETTINGS else ROUTE_TASK }

    NavHost(
        navController = navController,
        startDestination = startRoute,
        modifier = modifier,
        // 每次导航时现读系统动画开关，不在启动时缓存；否则用户后来把动画缩放改回 1x，
        // 应用仍会一直用 reduce-motion 的 120ms 交叉淡入，看起来像"没有转场"。
        enterTransition = { enterFor(targetState, ValueAnimator.areAnimatorsEnabled()) },
        exitTransition = { exitFor(targetState, ValueAnimator.areAnimatorsEnabled()) },
        popEnterTransition = { popEnterFor(initialState, ValueAnimator.areAnimatorsEnabled()) },
        popExitTransition = { popExitFor(initialState, ValueAnimator.areAnimatorsEnabled()) },
    ) {
        composable(ROUTE_TASK) {
            PageSurface {
                TaskScreen(
                    onOpenTakeover = { taskId -> navController.navigate(routeTakeover(taskId)) },
                    onOpenSettings = { navController.navigateToTab(MimirTab.SETTINGS) },
                    onOpenPairingGuide = { navController.navigate(ROUTE_PAIRING) { launchSingleTop = true } },
                )
            }
        }
        composable(ROUTE_HISTORY) {
            PageSurface {
                HistoryScreen(
                    onCreateTask = { navController.navigateToTab(MimirTab.TASK) },
                    onOpenAudit = { taskId -> navController.navigate(routeAuditTask(taskId)) },
                )
            }
        }
        composable(ROUTE_AUDIT) {
            PageSurface {
                AuditScreen(
                    onOpenEvent = { eventId -> navController.navigate(routeAuditEvent(eventId)) },
                    onOpenTaskReplay = { navController.navigate(routeAuditTask()) },
                )
            }
        }
        composable(
            route = ROUTE_AUDIT_EVENT,
            arguments = listOf(eventIdArgument()),
        ) {
            PageSurface {
                AuditEventScreen(
                    onBack = { navController.popBackStack() },
                    onOpenTask = { taskId -> navController.navigate(routeAuditTask(taskId)) },
                )
            }
        }
        composable(
            route = ROUTE_AUDIT_TASK,
            arguments = listOf(taskIdArgument()),
        ) {
            PageSurface {
                AuditTaskScreen(
                    onBack = { navController.popBackStack() },
                    onSelectTask = { taskId -> navController.navigate(routeAuditTask(taskId)) },
                )
            }
        }
        composable(ROUTE_SETTINGS) {
            PageSurface {
                SettingsScreen(
                    onOpenPairingGuide = { navController.navigate(ROUTE_PAIRING) { launchSingleTop = true } },
                )
            }
        }
        composable(ROUTE_PAIRING) {
            PageSurface { PairingGuideScreen(onBack = { navController.popBackStack() }) }
        }
        composable(ROUTE_MEMORY) {
            PageSurface { MemoryScreen() }
        }
        composable(ROUTE_CREDENTIALS) {
            PageSurface { CredentialScreen() }
        }
        composable(ROUTE_SCHEDULED) {
            PageSurface { ScheduledTaskScreen() }
        }
        composable(
            route = ROUTE_TAKEOVER,
            arguments = listOf(taskIdArgument()),
        ) {
            PageSurface {
                TakeoverScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}

/**
 * 功能：给每个导航目的地铺一层不透明画布
 * 参数：content 页面内容
 * 返回：无
 *
 * 页面本身没有背景时，转场中旧页的组件会从新页的透明区域或缩放边缘露出来；
 * 这层画布让淡入、横向压入和返回时新页都能完整盖住旧页，并在页面边界裁掉溢出。
 */
@Composable
private fun PageSurface(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LocalMimirColors.current.canvas)
            .clipToBounds(),
    ) {
        content()
    }
}

/**
 * 功能：构造可选的任务标识路由参数
 * 参数：无
 * 返回：可空、默认值为 null 的导航参数声明
 */
private fun taskIdArgument() = navArgument(ARG_TASK_ID) {
    type = NavType.StringType
    nullable = true
    defaultValue = null
}

/**
 * 功能：构造审计事件主键路由参数
 * 参数：无
 * 返回：Long 型、必填的导航参数声明
 */
private fun eventIdArgument() = navArgument(ARG_EVENT_ID) {
    type = NavType.LongType
}

/**
 * 功能：判断路由是否为二级页
 * 参数：route 导航目的地注册路由或已匹配路由
 * 返回：审计事件详情、按任务回放或配对引导页为 true
 *
 * 同时兼容注册模式串（audit/task?taskId={taskId}）与实际路由串（audit/task）。
 */
private fun String?.isSubPageRoute(): Boolean =
    this == ROUTE_AUDIT_EVENT ||
        this == ROUTE_AUDIT_TASK ||
        this == ROUTE_PAIRING ||
        this?.startsWith("audit/event/") == true ||
        this?.startsWith("audit/task") == true

/**
 * 功能：判断路由是否为接管页
 * 参数：route 导航目的地注册路由或已匹配路由
 * 返回：接管页为 true
 */
private fun String?.isTakeoverRoute(): Boolean = this?.startsWith("takeover") == true

/**
 * 功能：进入目标页时使用的转场
 * 参数：target 目标页；motionEnabled 系统是否允许动画
 * 返回：进入转场；关闭动画时统一为短交叉淡入
 */
private fun enterFor(target: NavBackStackEntry, motionEnabled: Boolean): EnterTransition {
    if (!motionEnabled) return fadeIn(tween(MimirMotion.reducedMs))
    return when {
        target.destination.route.isTakeoverRoute() -> takeoverEnter()
        target.destination.route.isSubPageRoute() -> pageEnter()
        else -> tabEnter()
    }
}

/**
 * 功能：离开当前页时使用的转场
 * 参数：target 目标页（用于判断新页层级）；motionEnabled 系统是否允许动画
 * 返回：退出转场；关闭动画时统一为短交叉淡出
 */
private fun exitFor(target: NavBackStackEntry, motionEnabled: Boolean): ExitTransition {
    if (!motionEnabled) return fadeOut(tween(MimirMotion.reducedMs))
    return when {
        target.destination.route.isTakeoverRoute() -> parentExit()
        target.destination.route.isSubPageRoute() -> parentPushExit()
        else -> tabExit()
    }
}

/**
 * 功能：返回时目标页的进入转场
 * 参数：initial 当前被弹出的页；motionEnabled 系统是否允许动画
 * 返回：父页回归或同级 tab 淡入
 */
private fun popEnterFor(initial: NavBackStackEntry, motionEnabled: Boolean): EnterTransition {
    if (!motionEnabled) return fadeIn(tween(MimirMotion.reducedMs))
    return if (initial.destination.route.isSubPageRoute()) parentPopEnter() else tabEnter()
}

/**
 * 功能：返回时当前页的退出转场
 * 参数：initial 当前被弹出的页；motionEnabled 系统是否允许动画
 * 返回：二级页/接管页的退出，或 tab 淡出
 */
private fun popExitFor(initial: NavBackStackEntry, motionEnabled: Boolean): ExitTransition {
    if (!motionEnabled) return fadeOut(tween(MimirMotion.reducedMs))
    return when {
        initial.destination.route.isTakeoverRoute() -> takeoverPopExit()
        initial.destination.route.isSubPageRoute() -> pagePopExit()
        else -> tabExit()
    }
}

/**
 * 功能：一级页进入——纯 fade-through，同级页面不缩放
 * 参数：无
 * 返回：进入转场
 *
 * 之前用 0.98 的 scaleIn，页面本身没有不透明背景，缩小期间会露出上一页的组件；
 * 一级页改成纯淡入后不再有"缩到屏幕中心"的观感。
 */
private fun tabEnter(): EnterTransition =
    fadeIn(tween(MimirMotion.tabEnterMs, easing = MimirMotion.standard))

/**
 * 功能：一级页退出——只淡出，避免整页缩小露出白边
 * 参数：无
 * 返回：退出转场
 */
private fun tabExit(): ExitTransition =
    fadeOut(tween(MimirMotion.tabExitMs, easing = MimirMotion.standard))

/**
 * 功能：二级页压入——从左侧移动 1/4 屏并淡入
 * 参数：无
 * 返回：进入转场
 */
private fun pageEnter(): EnterTransition =
    slideInHorizontally(
        animationSpec = tween(MimirMotion.pageMs, easing = MimirMotion.emphasizedDecelerate),
        initialOffsetX = { -it / 4 },
    ) + fadeIn(tween(MimirMotion.pageMs, easing = MimirMotion.standard))

/**
 * 功能：父页被压入时的退场——向右轻移 1/12 屏并淡出
 * 参数：无
 * 返回：退出转场
 */
private fun parentPushExit(): ExitTransition =
    slideOutHorizontally(
        animationSpec = tween(MimirMotion.pageMs, easing = MimirMotion.emphasizedDecelerate),
        targetOffsetX = { it / 12 },
    ) + fadeOut(tween(MimirMotion.pageMs, easing = MimirMotion.standard))

/**
 * 功能：二级页返回——向左退出，略快于压入
 * 参数：无
 * 返回：退出转场
 */
private fun pagePopExit(): ExitTransition =
    slideOutHorizontally(
        animationSpec = tween(MimirMotion.pagePopMs, easing = MimirMotion.emphasizedAccelerate),
        targetOffsetX = { -it / 4 },
    ) + fadeOut(tween(MimirMotion.pagePopMs, easing = MimirMotion.standard))

/**
 * 功能：父页回归——从右侧移动 1/4 屏回位并淡入
 * 参数：无
 * 返回：进入转场
 */
private fun parentPopEnter(): EnterTransition =
    slideInHorizontally(
        animationSpec = tween(MimirMotion.pagePopMs, easing = MimirMotion.emphasizedDecelerate),
        initialOffsetX = { it / 4 },
    ) + fadeIn(tween(MimirMotion.pagePopMs, easing = MimirMotion.standard))

/**
 * 功能：接管页进入——从底部升起 1/5 屏并淡入
 * 参数：无
 * 返回：进入转场
 */
private fun takeoverEnter(): EnterTransition =
    slideInVertically(
        animationSpec = tween(MimirMotion.takeoverMs, easing = MimirMotion.emphasizedDecelerate),
        initialOffsetY = { it / 5 },
    ) + fadeIn(tween(MimirMotion.takeoverMs, easing = MimirMotion.standard))

/**
 * 功能：接管页退出——向底部落下并淡出
 * 参数：无
 * 返回：退出转场
 */
private fun takeoverPopExit(): ExitTransition =
    slideOutVertically(
        animationSpec = tween(MimirMotion.takeoverPopMs, easing = MimirMotion.emphasizedAccelerate),
        targetOffsetY = { it / 5 },
    ) + fadeOut(tween(MimirMotion.takeoverPopMs, easing = MimirMotion.standard))

/**
 * 功能：进入接管页时父页的退场——淡出并轻微缩小，让深色面接管
 * 参数：无
 * 返回：退出转场
 */
private fun parentExit(): ExitTransition =
    fadeOut(tween(MimirMotion.pagePopMs, easing = MimirMotion.standard)) +
        scaleOut(
            animationSpec = tween(MimirMotion.pagePopMs, easing = MimirMotion.emphasizedAccelerate),
            targetScale = 0.98f,
        )
