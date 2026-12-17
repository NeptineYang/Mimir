package com.neptine.mimir.device

import android.content.Context
import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import com.neptine.mimir.core.contract.DisplaySpec
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

/**
 * 建屏参数提供者（设计文档 §2.2.1）。
 *
 * 曾经把副屏写死为 1080×2400@440：它只对 1080p / 440dpi 的演示机成立。
 * - 模拟器 `Medium_Phone_API_37` 主屏是 420dpi，副屏比主屏大 5%；
 * - 用户在系统设置里改过「显示大小」时，主屏真实密度也不是 440。
 *
 * App 在副屏上按这套参数完成测量后，会把显示配置缓存进进程；交接把任务搬到主屏后
 * 若没有重新读取配置，就会表现为"字号/间距和以前不一样"，强停 App 才恢复
 *（2026-12-11 用户反馈）。建屏时直接使用主屏的真实参数，缓存值与主屏一致，
 * 这类差异就不会再出现。
 */
@Singleton
class MainDisplaySpecProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    /**
     * 功能：读取主屏当前的真实建屏参数
     * 参数：无
     * 返回：与主屏一致的竖屏建屏参数；读取失败时退回 [DisplaySpec] 默认值
     *
     * 尺寸取主屏真实像素（包含系统对 `wm size` 的覆盖），密度取主屏真实密度；
     * 手机可能以横屏姿态创建，统一按短边为宽、长边为高返回竖屏参数——
     * Mimir 固定竖屏，副屏跟着横屏会把目标 App 的布局带偏。
     */
    fun current(): DisplaySpec {
        val fallback = DisplaySpec()
        val spec = runCatching {
            val manager = context.getSystemService(DisplayManager::class.java)
            val display = manager?.getDisplay(Display.DEFAULT_DISPLAY) ?: return@runCatching null
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            display.getRealMetrics(metrics)
            val rawWidth = metrics.widthPixels.takeIf { it > 0 } ?: display.width
            val rawHeight = metrics.heightPixels.takeIf { it > 0 } ?: display.height
            if (rawWidth <= 0 || rawHeight <= 0) return@runCatching null
            DisplaySpec(
                width = min(rawWidth, rawHeight),
                height = max(rawWidth, rawHeight),
                dpi = metrics.densityDpi.takeIf { it > 0 }
                    ?: context.resources.configuration.densityDpi,
            )
        }.getOrNull() ?: fallback
        Log.d(TAG, "建屏参数：${spec.width}x${spec.height}@${spec.dpi}")
        return spec
    }

    private companion object {
        /** 建屏参数日志标签；排查"副屏与主屏 UI 不一致"时先看这一行。 */
        const val TAG = "MimirDisplay"
    }
}
