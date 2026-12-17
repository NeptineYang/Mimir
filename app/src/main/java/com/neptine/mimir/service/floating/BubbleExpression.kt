package com.neptine.mimir.service.floating

import androidx.annotation.DrawableRes
import com.neptine.mimir.R

/**
 * 悬浮球表情与圆形素材的映射。
 *
 * 悬浮球素材为透明底圆形图标，
 * 底板一致、只有脸部表情不同，适合在任意应用界面常驻显示。
 */
enum class BubbleExpression(@DrawableRes val resId: Int) {
    /** 空闲。 */
    Idle(R.drawable.mimir_bubble_idle),

    /** 按住收音中。 */
    Listening(R.drawable.mimir_bubble_listening),

    /** 模型准备、识别中或等待发送。 */
    Thinking(R.drawable.mimir_bubble_thinking),

    /** 任务执行中。 */
    Working(R.drawable.mimir_bubble_working),

    /** 任务完成后的短暂表情。 */
    Happy(R.drawable.mimir_bubble_happy),

    /** 有任务需要人工处理。 */
    NeedHuman(R.drawable.mimir_bubble_need_human),

    /** 识别出错或任务失败后的短暂表情。 */
    Failed(R.drawable.mimir_bubble_failed),
}
