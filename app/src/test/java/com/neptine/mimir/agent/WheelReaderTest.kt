package com.neptine.mimir.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 数值滚轮解析与最短差值（0.4.14）。
 *
 * 解析只接受"单一数字 + 时/分/秒"或纯数字：日期滚轮和完整时间摘要包含多个数字，
 * 误读会把「12月10日」读成 12 或 10，导致滚到完全错误的位置。
 */
class WheelReaderTest {

    /** 带单位的滚轮值按单位给出进位范围。 */
    @Test
    fun parsesUnitValuesWithRange() {
        assertEquals(WheelReader.Reading(15, 24), WheelReader.parse("15时"))
        assertEquals(WheelReader.Reading(30, 60), WheelReader.parse("30分"))
        assertEquals(WheelReader.Reading(0, 60), WheelReader.parse("00分"))
        assertEquals(WheelReader.Reading(5, 60), WheelReader.parse("5秒"))
    }

    /** 纯数字滚轮没有进位范围。 */
    @Test
    fun parsesBareNumberWithoutRange() {
        assertEquals(WheelReader.Reading(26, null), WheelReader.parse("26"))
    }

    /** 日期滚轮与完整时间摘要含多个数字，必须拒绝解析。 */
    @Test
    fun rejectsMultiNumberText() {
        assertNull(WheelReader.parse("12月10日 周四"))
        assertNull(WheelReader.parse("2026年12月10日周四 15:30"))
        assertNull(WheelReader.parse("农历冬月初一"))
        assertNull(WheelReader.parse(""))
    }

    /** 分钟轮跨 0 点时走最短路径。 */
    @Test
    fun minuteDeltaUsesShortestPath() {
        assertEquals(20, WheelReader.shortestDelta(50, 10, 60))
        assertEquals(-20, WheelReader.shortestDelta(10, 50, 60))
        assertEquals(-26, WheelReader.shortestDelta(26, 0, 60))
        assertEquals(0, WheelReader.shortestDelta(0, 0, 60))
    }

    /** 小时轮 15→00 向上 9 格比向下 15 格更短。 */
    @Test
    fun hourDeltaWrapsAround() {
        assertEquals(9, WheelReader.shortestDelta(15, 0, 24))
        assertEquals(-9, WheelReader.shortestDelta(0, 15, 24))
    }

    /** 无范围时直接取线性差值。 */
    @Test
    fun bareNumberUsesLinearDelta() {
        assertEquals(10, WheelReader.shortestDelta(10, 20, null))
        assertEquals(-5, WheelReader.shortestDelta(20, 15, null))
    }
}
