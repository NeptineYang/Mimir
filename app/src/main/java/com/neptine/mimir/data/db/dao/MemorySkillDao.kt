package com.neptine.mimir.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.neptine.mimir.data.db.entity.MemorySkillEntity
import kotlinx.coroutines.flow.Flow

/**
 * 记忆 v2（App × 功能域提示合集）的访问口（设计文档 §2.5.9）。
 *
 * 写入语义是「按唯一键重写整份」：调用方先按 (package_name, capability) 查，
 * 不存在才 insert，存在则 update 覆盖 body 与元数据，不做追加。
 */
@Dao
interface MemorySkillDao {

    /**
     * 功能：观察全部记忆，按更新时间倒序
     * 参数：无
     * 返回：记忆列表的 Flow，任何写入都会触发重新发射
     */
    @Query("SELECT * FROM mem_skill ORDER BY updated_at DESC, id ASC")
    fun observeAll(): Flow<List<MemorySkillEntity>>

    /**
     * 功能：按唯一键查一份记忆
     * 参数：packageName 包名（全局偏好为 `*`）；capability 功能域
     * 返回：命中时返回实体，否则 null
     */
    @Query("SELECT * FROM mem_skill WHERE package_name = :packageName AND capability = :capability LIMIT 1")
    suspend fun getByKey(packageName: String, capability: String): MemorySkillEntity?

    /**
     * 功能：取某个 App 下可用于注入的记忆
     * 参数：packageName 包名
     * 返回：该包下 ACTIVE 状态的记忆，按置信度与更新时间倒序
     */
    @Query(
        "SELECT * FROM mem_skill WHERE package_name = :packageName AND status = 'ACTIVE' " +
            "ORDER BY confidence DESC, updated_at DESC",
    )
    suspend fun activeForPackage(packageName: String): List<MemorySkillEntity>

    /**
     * 功能：插入一份新记忆
     * 参数：entity 待插入实体
     * 返回：无；唯一键冲突时抛出约束异常，调用方应先查后写
     */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: MemorySkillEntity)

    /**
     * 功能：覆盖更新一份已存在的记忆
     * 参数：entity 带完整字段的实体，主键必须已存在
     * 返回：无
     */
    @Update
    suspend fun update(entity: MemorySkillEntity)

    /**
     * 功能：改写正文与验证时间
     * 参数：id 记忆标识；body 新正文；updatedAt 更新时间；lastVerifiedAt 本次验证时间
     * 返回：受影响行数
     */
    @Query("UPDATE mem_skill SET body = :body, updated_at = :updatedAt, last_verified_at = :lastVerifiedAt WHERE id = :id")
    suspend fun rewriteBody(id: String, body: String, updatedAt: Long, lastVerifiedAt: Long): Int

    /**
     * 功能：切换启停状态
     * 参数：id 记忆标识；status 目标状态（ACTIVE / DISABLED）
     * 返回：受影响行数
     */
    @Query("UPDATE mem_skill SET status = :status, updated_at = :updatedAt WHERE id = :id")
    suspend fun setStatus(id: String, status: String, updatedAt: Long): Int

    /**
     * 功能：删除一份记忆
     * 参数：id 记忆标识
     * 返回：受影响行数
     */
    @Query("DELETE FROM mem_skill WHERE id = :id")
    suspend fun deleteById(id: String): Int

    /**
     * 功能：累加注入次数
     * 参数：id 记忆标识
     * 返回：无
     */
    @Query("UPDATE mem_skill SET injected_count = injected_count + 1 WHERE id = :id")
    suspend fun incrementInjected(id: String)

    /**
     * 功能：回写"使用成功"——更新验证时间并小幅提升置信度
     * 参数：packageName 包名；capability 功能域；ts 本次验证时间；delta 置信度增量
     * 返回：受影响行数；记忆不存在时为 0
     *
     * 只在任务成功且确实注入过该 skill 时调用；置信度用 MIN 封顶到 1.0。
     */
    @Query(
        "UPDATE mem_skill SET last_verified_at = :ts, updated_at = :ts, " +
            "confidence = MIN(1.0, confidence + :delta) " +
            "WHERE package_name = :packageName AND capability = :capability",
    )
    suspend fun markVerified(packageName: String, capability: String, ts: Long, delta: Double): Int

    /**
     * 功能：累加误用次数
     * 参数：id 记忆标识
     * 返回：无
     */
    @Query("UPDATE mem_skill SET misfired_count = misfired_count + 1, updated_at = :updatedAt WHERE id = :id")
    suspend fun incrementMisfired(id: String, updatedAt: Long)

    /**
     * 功能：按唯一键累加误用次数
     * 参数：packageName 包名；capability 功能域；updatedAt 更新时间
     * 返回：受影响行数
     *
     * 误用发生在执行中途，此时只有包名与功能域（审计里记的也是这个），不一定有 id。
     */
    @Query(
        "UPDATE mem_skill SET misfired_count = misfired_count + 1, updated_at = :updatedAt " +
            "WHERE package_name = :packageName AND capability = :capability",
    )
    suspend fun incrementMisfiredByKey(packageName: String, capability: String, updatedAt: Long): Int

    /**
     * 功能：把误用次数归零并恢复生效
     * 参数：packageName 包名；capability 功能域；updatedAt 更新时间
     * 返回：受影响行数
     *
     * 用户手动恢复时调用：误用计数是自动停用的依据，恢复后必须清零，
     * 否则再错一次会立刻被停用。
     */
    @Query(
        "UPDATE mem_skill SET misfired_count = 0, status = 'ACTIVE', updated_at = :updatedAt " +
            "WHERE package_name = :packageName AND capability = :capability",
    )
    suspend fun resetMisfired(packageName: String, capability: String, updatedAt: Long): Int

    /**
     * 功能：统计某状态下的记忆数量
     * 参数：status 状态名
     * 返回：行数
     */
    @Query("SELECT COUNT(*) FROM mem_skill WHERE status = :status")
    suspend fun countByStatus(status: String): Int

    /**
     * 功能：按归属 App 聚合记忆数量
     * 参数：无
     * 返回：每个包的记忆总数、ACTIVE 数与最近创建时间
     *
     * 设置页的能力矩阵用这份数据展示"这个 App 已经积累了多少经验"。
     */
    @Query(
        "SELECT package_name AS packageName, COUNT(*) AS total, " +
            "SUM(CASE WHEN status = 'ACTIVE' THEN 1 ELSE 0 END) AS active, " +
            "MAX(created_at) AS lastCreatedAt FROM mem_skill GROUP BY package_name",
    )
    suspend fun packageStats(): List<SkillPackageStats>
}

/**
 * 按包聚合的记忆统计（与设置页能力矩阵对应）。
 */
data class SkillPackageStats(
    /** 包名。 */
    val packageName: String,
    /** 该包记忆总数。 */
    val total: Int,
    /** 其中生效的数量。 */
    val active: Int,
    /** 最近创建时间（毫秒）。 */
    val lastCreatedAt: Long,
)
