package com.neptine.mimir.service.floating

import android.content.Context
import android.content.SharedPreferences

/**
 * 悬浮球开关偏好。
 *
 * 用独立 SharedPreferences 而不是数据库：它只描述这台设备上要不要显示悬浮球，
 * 与任务、审计、记忆无关；设置页与无障碍服务共用同一份值。
 * 两个开关：enabled 是总开关（默认开启），global 决定 Mimir 关闭后是否仍保留悬浮球（默认关闭）。
 */
object FloatingBubblePrefs {

    /** 偏好文件名。 */
    private const val PREFS = "mimir_floating"

    /** 开关键：悬浮球总开关，默认 true。 */
    private const val KEY_ENABLED = "enabled"

    /** 全局开关键：Mimir 关闭后是否仍保留悬浮球，默认 false（跟随 Mimir 进程）。 */
    private const val KEY_GLOBAL = "global"

    /**
     * 功能：读取悬浮球总开关
     * 参数：context 任意上下文
     * 返回：开启为 true；没有记录时默认 true
     */
    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, true)

    /**
     * 功能：保存悬浮球总开关
     * 参数：context 任意上下文；enabled 是否开启
     * 返回：无
     */
    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    /**
     * 功能：读取是否开启全局悬浮球
     * 参数：context 任意上下文
     * 返回：全局开启为 true；没有记录时默认 false（跟随 Mimir）
     */
    fun isGlobal(context: Context): Boolean =
        prefs(context).getBoolean(KEY_GLOBAL, false)

    /**
     * 功能：保存全局悬浮球开关
     * 参数：context 任意上下文；global 是否全局保留
     * 返回：无
     */
    fun setGlobal(context: Context, global: Boolean) {
        prefs(context).edit().putBoolean(KEY_GLOBAL, global).apply()
    }

    /**
     * 功能：取悬浮球专用偏好文件
     * 参数：context 任意上下文
     * 返回：SharedPreferences 实例
     */
    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
