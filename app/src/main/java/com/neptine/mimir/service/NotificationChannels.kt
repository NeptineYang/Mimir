package com.neptine.mimir.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.neptine.mimir.ui.i18n.tStatic

/**
 * 全应用统一的任务通知渠道（设计文档 §4.3）。
 *
 * 交接、结果、特权服务提醒全部走这一条：旧实现按"交接 / 结果 / 特权 / 特权提醒 / 后台"
 * 拆成五条渠道，小米等 ROM 的通知设置里会出现一长串类别；不同 ROM 对渠道级开关的
 * 支持也不一致，应用无法稳定读取"悬浮通知"这类渠道级状态。
 * 现在只保留两条：本渠道负责所有用户可见通知，`mimir_agent` 只负责前台服务保活。
 */
const val NOTICE_CHANNEL_ID = "mimir_notice_v1"

/**
 * 功能：建立统一的任务通知渠道，并清掉旧分类
 * 参数：context 应用上下文
 * 返回：无
 *
 * 渠道创建后重要性不可修改，所以用新 id 重建：HIGH 保证交接与结果能弹横幅；
 * 静音、短振动、锁屏可见。旧渠道删除后，系统通知设置里只留下「任务通知」与「后台运行」。
 */
fun ensureNoticeChannel(context: Context) {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    val channel = NotificationChannel(
        NOTICE_CHANNEL_ID,
        "任务通知".tStatic(),
        NotificationManager.IMPORTANCE_HIGH,
    ).apply {
        description = "任务交接、完成报告与特权服务提醒；会以横幅弹出。".tStatic()
        setSound(null, null)
        enableVibration(true)
        vibrationPattern = longArrayOf(0, 120, 120, 120)
        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
    }
    manager.createNotificationChannel(channel)
    LEGACY_NOTICE_CHANNEL_IDS.forEach { manager.deleteNotificationChannel(it) }
}

/** 统一前按用途拆开的旧渠道；只用于删除，避免通知设置里留下永不使用的类别。 */
private val LEGACY_NOTICE_CHANNEL_IDS = listOf(
    "mimir_handoff",
    "mimir_handoff_v2",
    "mimir_result",
    "mimir_result_v2",
    "mimir_privilege_v1",
    "mimir_privilege_alert_v1",
)
