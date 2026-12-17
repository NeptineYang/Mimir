package com.neptine.mimir.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationCompat.MessagingStyle
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import com.neptine.mimir.MainActivity
import com.neptine.mimir.ui.i18n.tStatic
import com.neptine.mimir.ui.permission.developerOptionsIntent

/** 通知里回复配对码的 RemoteInput 键。 */
const val PRIVILEGE_REPLY_KEY = "privilege_pairing_code"

/**
 * 特权服务的配对通知。
 *
 * 为什么用通知而不是应用内对话框：HyperOS 在设置失去前台的瞬间就销毁
 * 「使用配对码配对设备」对话框，配对端口随之关闭；下拉通知栏不会。
 * 所以配对码必须在通知栏里输入——全程系统设置保持前台。
 *
 * 通知渠道与任务交接、结果共用统一的「任务通知」，不再单独占一个类别。
 */
class PrivilegeNotifier(private val context: Context) {

    private val manager: NotificationManager
        get() = context.getSystemService(NotificationManager::class.java)

    /**
     * 功能：发出一条"请输入配对码"的通知（带直接回复输入框）
     * 参数：无
     * 返回：无
     */
    fun prompt() {
        ensureNoticeChannel(context)
        manager.notify(
            NOTIFICATION_ID,
            build(title = "输入配对码".tStatic(), text = PROMPT_TEXT.tStatic(), pending = settingsPendingIntent()),
        )
    }

    /**
     * 功能：把通知更新为"正在配对"
     * 参数：无
     * 返回：无
     */
    fun progress() {
        manager.notify(
            NOTIFICATION_ID,
            build(title = "正在配对…".tStatic(), text = PROGRESS_TEXT.tStatic(), pending = settingsPendingIntent()),
        )
    }

    /**
     * 功能：把通知更新为最终结果
     * 参数：error 失败原因；null 表示成功
     * 返回：无
     */
    fun finish(error: String?) {
        val title = if (error == null) "配对成功".tStatic() else "配对失败".tStatic()
        val text = error ?: "以后打开 Mimir 会自动连接，不需要再输配对码。".tStatic()
        manager.notify(NOTIFICATION_ID, build(title = title, text = text, pending = appPendingIntent()))
    }

    /**
     * 功能：取消配对通知
     * 参数：无
     * 返回：无
     */
    fun cancel() = manager.cancel(NOTIFICATION_ID)

    /**
     * 功能：提醒用户无线调试被系统关闭（Wi-Fi 断开时系统会自动关闭）
     * 参数：无
     * 返回：无
     *
     * 不自动替用户开：应用没有 WRITE_SECURE_SETTINGS，而且系统要求 WLAN 已关联。
     * 点击回到 Mimir：应用进程活着，用户打开无线调试后环境监听才能立刻拉起壳进程；直接跳开发者选项会让应用进程不在，开关打开后没人接管。
     */
    fun wirelessOff() {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        ensureNoticeChannel(context)
        val text = "系统在 Wi-Fi 断开或重启后会关闭无线调试；点此打开 Mimir，按提示打开后会自动启动。".tStatic()
        val contentIntent = PendingIntent.getActivity(
            context,
            2,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        manager.notify(
            ALERT_NOTIFICATION_ID,
            NotificationCompat.Builder(context, NOTICE_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("特权服务需要重新打开无线调试".tStatic())
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .build(),
        )
    }

    /**
     * 功能：取消"无线调试被关闭"提醒
     * 参数：无
     * 返回：无
     */
    fun cancelWirelessOff() = manager.cancel(ALERT_NOTIFICATION_ID)

    /**
     * 功能：组装通知（含回复动作；点正文的行为由调用方决定）
     * 参数：title 标题；text 正文；pending 点正文时的跳转
     * 返回：通知对象
     */
    private fun build(title: String, text: String, pending: PendingIntent): android.app.Notification {
        val replyIntent = Intent(context, PairingReplyReceiver::class.java)
            .setAction(PairingReplyReceiver.ACTION_REPLY)

        // Android 12 起 RemoteInput 必须挂在可变 PendingIntent 上，否则系统直接丢弃输入。
        val replyPending = PendingIntent.getBroadcast(
            context,
            0,
            replyIntent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val remoteInput = RemoteInput.Builder(PRIVILEGE_REPLY_KEY)
            .setLabel("配对码".tStatic())
            .setAllowFreeFormInput(true)
            .build()

        // MIUI/HyperOS 只在"语义为回复"的动作上渲染输入框，缺了 setSemanticAction
        // 通知能发出去但展开后看不到任何输入入口。
        val replyAction = NotificationCompat.Action.Builder(
            android.R.drawable.stat_sys_download_done,
            "输入配对码".tStatic(),
            replyPending,
        )
            .addRemoteInput(remoteInput)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setAllowGeneratedReplies(true)
            .build()

        return NotificationCompat.Builder(context, NOTICE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pending)
            // MIUI 只在"非常驻 + 消息类"的通知上渲染内联回复框，两者缺一都不会出现输入入口。
            .setOngoing(false)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            // MIUI 的内联回复只对"聊天样式"的通知开放：普通通知带 RemoteInput 也不渲染输入框。
            .setStyle(
                MessagingStyle(Person.Builder().setName("Mimir").build())
                    // 消息样式的通知标题取自会话标题，不设的话展开后标题会变成应用名。
                    .setConversationTitle(title)
                    .addMessage(text, System.currentTimeMillis(), Person.Builder().setName("Mimir").build()),
            )
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(replyAction)
            .build()
    }

    /**
     * 功能：取"回到 Mimir"的点击意图
     * 参数：无
     * 返回：打开主界面的 PendingIntent
     */
    private fun appPendingIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        REQUEST_OPEN_APP,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /**
     * 功能：取"去系统开发者选项"的点击意图
     * 参数：无
     * 返回：打开开发者选项并高亮「无线调试」的 PendingIntent
     *
     * 配对还没完成时，点通知正文不能回到 Mimir：应用一回到前台，系统的取码对话框
     * 随之关闭，配对码立即失效。送到开发者选项的「无线调试」条目，用户可以马上重新取码。
     */
    private fun settingsPendingIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        REQUEST_OPEN_SETTINGS,
        developerOptionsIntent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val NOTIFICATION_ID = 4_002
        const val ALERT_NOTIFICATION_ID = 4_003

        /** 点通知正文回到 Mimir 的请求码；与跳系统设置的那个分开，两个意图才能并存。 */
        const val REQUEST_OPEN_APP = 1
        const val REQUEST_OPEN_SETTINGS = 3

        const val PROMPT_TEXT = "在系统「使用配对码配对设备」里读出 6 位数字，在下面回复即可。不用切回 Mimir。"
        const val PROGRESS_TEXT = "正在发现配对端口并握手，请稍候。"
    }
}
