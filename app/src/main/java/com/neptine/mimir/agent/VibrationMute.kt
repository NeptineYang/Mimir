package com.neptine.mimir.agent

import android.content.Context
import android.util.Log
import com.neptine.mimir.device.DeviceTransport
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 任务期静音目标 App 的振动（设计文档 §2.2 零干扰）。
 *
 * 虚拟屏只能隔离显示，隔离不了物理马达：目标 App 在副屏上的触感（日历滚轮刻度、
 * 按钮反馈）会振动整机，主屏用户同样能感觉到。这里在任务开始时把目标 App 的
 * VIBRATE 应用操作置为 ignore，任务结束恢复读到的原值。
 *
 * 恢复记录先落盘再改系统设置：进程在任务中途被杀时，下一次启动或下一个任务
 * 会先按记录恢复，避免用户的 App 被永久静音。
 */
@Singleton
class VibrationMute @Inject constructor(
    @ApplicationContext context: Context,
    private val transport: DeviceTransport,
) {

    /** 恢复记录：与进程同寿命；值很小，用 SharedPreferences 即可。 */
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 串行化静音与恢复：避免两个任务的清理顺序把记录覆盖掉。 */
    private val mutex = Mutex()

    /**
     * 功能：静音目标 App 的振动
     * 参数：packageName 目标包名
     * 返回：本次确实改成了 ignore 为 true；包名为空、读不到原值、原本已静音为 false
     */
    suspend fun mute(packageName: String): Boolean = mutex.withLock {
        if (packageName.isBlank()) return false
        // 先恢复上一轮遗留记录：同一时刻只有一个任务占用副屏，旧记录一定是过期的
        restoreLocked()

        val original = runCatching { transport.appOps.getVibrateMode(packageName) }
            .getOrElse {
                Log.w(TAG, "读取振动模式失败 pkg=$packageName：${it.message}")
                return false
            }
        if (original.isEmpty()) {
            Log.w(TAG, "读不到振动模式，跳过静音 pkg=$packageName")
            return false
        }
        if (original == MODE_IGNORE) {
            Log.d(TAG, "目标 App 原本已静音 pkg=$packageName")
            return false
        }

        // 先落盘再改设置：顺序反了的话，"设置成功但进程立刻被杀"会丢掉恢复依据
        prefs.edit()
            .putString(KEY_PACKAGE, packageName)
            .putString(KEY_MODE, original)
            .commit()
        val muted = runCatching { transport.appOps.setVibrateMode(packageName, MODE_IGNORE) }
            .getOrElse {
                Log.w(TAG, "设置振动静音失败 pkg=$packageName：${it.message}")
                false
            }
        if (!muted) {
            clearRecord()
            return false
        }
        Log.i(TAG, "任务期静音振动 pkg=$packageName 原模式=$original")
        return true
    }

    /**
     * 功能：把遗留的振动模式恢复回原值
     * 参数：无
     * 返回：恢复成功或无记录为 true；特权服务不可用为 false（记录保留，下次再试）
     */
    suspend fun restore(): Boolean = mutex.withLock { restoreLocked() }

    /**
     * 功能：按落盘记录恢复振动模式
     * 参数：无
     * 返回：恢复成功或无记录为 true；失败为 false
     */
    private suspend fun restoreLocked(): Boolean {
        val packageName = prefs.getString(KEY_PACKAGE, null)
        val mode = prefs.getString(KEY_MODE, null)
        if (packageName.isNullOrBlank() || mode.isNullOrBlank()) {
            clearRecord()
            return true
        }
        val restored = runCatching { transport.appOps.setVibrateMode(packageName, mode) }
            .getOrElse {
                Log.w(TAG, "恢复振动模式失败 pkg=$packageName mode=$mode：${it.message}")
                false
            }
        if (!restored) return false
        Log.i(TAG, "已恢复振动模式 pkg=$packageName mode=$mode")
        clearRecord()
        return true
    }

    /**
     * 功能：清掉恢复记录
     * 参数：无
     * 返回：无
     */
    private fun clearRecord() {
        prefs.edit().remove(KEY_PACKAGE).remove(KEY_MODE).commit()
    }

    private companion object {
        const val TAG = "MimirVibrate"

        /** 恢复记录文件；只存一个"当前被静音"的包名与它的原模式。 */
        const val PREFS_NAME = "mimir_vibration_mute"

        const val KEY_PACKAGE = "package"
        const val KEY_MODE = "mode"

        /** AppOps 的静音模式。 */
        const val MODE_IGNORE = "ignore"
    }
}
