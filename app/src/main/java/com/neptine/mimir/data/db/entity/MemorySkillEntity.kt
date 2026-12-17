package com.neptine.mimir.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 记忆 v2 的唯一实体：按「App × 功能域」分片的提示合集（设计文档 §2.5.9）。
 *
 * 与旧配方（mem_procedure）的区别：
 * - body 是自然语言说明，人可读可改；不存动作序列、坐标与元素编号。
 * - 唯一键是 package_name + capability：同一 App 的同一功能域只有一份，更新即重写。
 * - 全局偏好用 package_name = "*"、capability = "PREFERENCE" 表示。
 */
@Entity(
    tableName = "mem_skill",
    indices = [
        Index(value = ["package_name", "capability"], unique = true),
        Index(value = ["status"]),
    ],
)
data class MemorySkillEntity(
    /** 记忆唯一标识。 */
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    /** 归属 App 包名；全局偏好固定为 `*`。 */
    @ColumnInfo(name = "package_name")
    val packageName: String,

    /** 功能域，如「外卖」「团购」「搜索」；全局偏好固定为 `PREFERENCE`。 */
    @ColumnInfo(name = "capability")
    val capability: String,

    /** 人读标题，如「美团 · 点外卖」。 */
    @ColumnInfo(name = "title")
    val title: String,

    /** 自然语言说明（入口 / 关键步骤 / 注意 / 失效迹象），不存动作与坐标。 */
    @ColumnInfo(name = "body")
    val body: String,

    /** 检索用关键词，逗号分隔；为空时只按标题与功能域匹配。 */
    @ColumnInfo(name = "triggers", defaultValue = "''")
    val triggers: String = "",

    /** 状态：ACTIVE / DISABLED。误用达到阈值后由写入方置 DISABLED。 */
    @ColumnInfo(name = "status", defaultValue = "'ACTIVE'")
    val status: String = "ACTIVE",

    /** 被注入 prompt 的次数。 */
    @ColumnInfo(name = "injected_count", defaultValue = "0")
    val injectedCount: Int = 0,

    /** 被判定为「用了它导致点错」的次数。 */
    @ColumnInfo(name = "misfired_count", defaultValue = "0")
    val misfiredCount: Int = 0,

    /** 置信度；手写 1.0，自动提炼初值 0.6，App 版本变化后乘 0.8。 */
    @ColumnInfo(name = "confidence", defaultValue = "1.0")
    val confidence: Double = 1.0,

    /** 写入时的 App 版本号；仅用于降权与提示，不自动删除。 */
    @ColumnInfo(name = "app_version_code", defaultValue = "0")
    val appVersionCode: Long = 0,

    /** 最近一次被任务验证的时间（毫秒）。 */
    @ColumnInfo(name = "last_verified_at", defaultValue = "0")
    val lastVerifiedAt: Long = 0,

    /** 创建时间戳（毫秒）。 */
    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    /** 最后更新时间戳（毫秒）。 */
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
