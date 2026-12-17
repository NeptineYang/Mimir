package com.neptine.mimir.agent

/**
 * 数值滚轮的读取与差值计算（0.4.14）。
 *
 * 小米时间滚轮对无障碍暴露的值形如「15时」「30分」，单位决定进位范围。
 * 这里只做纯计算：解析当前值、按最短路径算方向与步数；真正的甩动与回读在
 * [WheelAdjuster] 里，便于单测覆盖。
 */
internal object WheelReader {

    /** 一轮的读数：数值 + 进位范围（时 24 / 分秒 60；裸数字无范围）。 */
    internal data class Reading(val number: Int, val range: Int?)

    /** 带单位的滚轮值；单位必须在表里，避免把「12月10日」这类多数字文本误读成滚轮。 */
    private val UNIT_PATTERN = Regex("""(\d{1,2})\s*(时|分|秒)""")

    /** 不带单位的纯数字值（部分自定义滚轮只报数字）。 */
    private val BARE_PATTERN = Regex("""^\d{1,2}$""")

    /** 数字组；用来拒绝多数字文本。 */
    private val NUMBER_PATTERN = Regex("""\d+""")

    /** 单位到进位范围。 */
    private val RANGES = mapOf("时" to 24, "分" to 60, "秒" to 60)

    /**
     * 功能：从滚轮文案里解析当前读数
     * 参数：label 元素文本或无障碍描述，如「15时」「30分」
     * 返回：读数；不是单一数值滚轮时为 null
     */
    fun parse(label: String): Reading? {
        val text = label.trim()
        if (text.isEmpty()) return null
        // 多数字文本（日期、完整时间摘要）不是滚轮值，硬读会把「12月10日」读成 12 或 10
        if (NUMBER_PATTERN.findAll(text).count() > 1) return null

        UNIT_PATTERN.find(text)?.let { match ->
            val number = match.groupValues[1].toIntOrNull() ?: return null
            val range = RANGES[match.groupValues[2]] ?: return null
            return Reading(number, range)
        }
        if (BARE_PATTERN.matches(text)) {
            return text.toIntOrNull()?.let { Reading(it, null) }
        }
        return null
    }

    /**
     * 功能：计算从当前值到目标值的最短差值
     * 参数：from 当前值；to 目标值；range 进位范围（null 表示不循环）
     * 返回：正数向上滑，负数向下滑；0 表示已到位
     */
    fun shortestDelta(from: Int, to: Int, range: Int?): Int {
        if (range == null || range <= 0) return to - from
        var delta = (to - from) % range
        if (delta > range / 2) delta -= range
        if (delta < -range / 2) delta += range
        return delta
    }
}
