package com.neptine.mimir.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.neptine.mimir.data.db.dao.ActionIntentDao
import com.neptine.mimir.data.db.dao.AuditDao
import com.neptine.mimir.data.db.dao.ConfigDao
import com.neptine.mimir.data.db.dao.MemorySkillDao
import com.neptine.mimir.data.db.dao.RiskGrantDao
import com.neptine.mimir.data.db.dao.ScheduledTaskDao
import com.neptine.mimir.data.db.dao.TaskDao
import com.neptine.mimir.data.db.entity.ActionIntentEntity
import com.neptine.mimir.data.db.entity.AuditEntity
import com.neptine.mimir.data.db.entity.CapabilityEntity
import com.neptine.mimir.data.db.entity.ModelConfigEntity
import com.neptine.mimir.data.db.entity.MemorySkillEntity
import com.neptine.mimir.data.db.entity.RiskGrantEntity
import com.neptine.mimir.data.db.entity.ScheduledTaskEntity
import com.neptine.mimir.data.db.entity.TaskEntity

/**
 * 本地库（设计文档 §2.1 / §5.2）。
 *
 * 八张表：任务、写入意图、一次性授权、审计、配方、策略、模型配置、设备能力。
 * 不设独立的步进表：审计表已是每步记录的超集，两表并存会出现两个真值源。
 * 不用向量库：记忆检索按 package_name 平表索引 + 页面签名匹配即可（§2.5.6）。
 * exportSchema = false：骨架期表结构仍在变，签订稿后开启 schema 导出与迁移测试。
 *
 * v2：任务表增加计划与游标四列、写入意图表增加计划版本与步骤标识，支撑 §1.3.2 的计划推进。
 * v3：配方表增加 last_task_id，支撑 §2.5.5"只统计不同 task_id"的成功次数去重。
 * v4：任务表增加 session_json，续跑时恢复重规划/步骤驳回等执行期计数（§1.4 checkpoint）。
 * v5：审计表增加 prompt/completion token，按任务核算模型成本。
 * v6：审计表增加四段耗时，支撑 §5.4 的步耗时分解与 QoS 面板。
 * v7：配方改成四层树（App → 任务 → 页面 → 动作），新增页面与动作两张节点表；
 *     旧 `mem_procedure.steps_json` 保留为派生快照，不再作为真值。
 * v8：偏好从纯文本升级为结构化（类别/主体/值/置信度/状态/命中计数）。
 * v9：新增定时任务表；到点执行走同一条任务创建链路，不复制状态机。
 * v10：任务表新增结果总结列。
 * v11：审计表新增(risk_level, decision, ts)索引，服务审计事件流筛选与分页。
 * v12：任务表新增稳定性原因码，成功/失败/放弃/转人工统一落码；旧行为空。
 * v13：配方表新增语言无关结构签名，用于跨语言页面匹配；旧行为空。
 * v14：新增 mem_skill（记忆 v2：App × 功能域提示合集，§2.5.9）；偏好合并为一份 PREFERENCE；
 *     旧配方三表的数据清空（表结构保留，待 v15 与旧代码一并删除）。
 * v15：删除配方三表与 mem_preference，记忆只保留 mem_skill。
 */
@Database(
    entities = [
        TaskEntity::class,
        ActionIntentEntity::class,
        RiskGrantEntity::class,
        AuditEntity::class,
        MemorySkillEntity::class,
        ModelConfigEntity::class,
        CapabilityEntity::class,
        ScheduledTaskEntity::class,
    ],
    version = 15,
    exportSchema = false,
)
abstract class MimirDatabase : RoomDatabase() {

    /**
     * 功能：取得任务表访问口
     * 参数：无
     * 返回：TaskDao 实例
     */
    abstract fun taskDao(): TaskDao

    /**
     * 功能：取得写入意图表访问口
     * 参数：无
     * 返回：ActionIntentDao 实例
     */
    abstract fun actionIntentDao(): ActionIntentDao

    /**
     * 功能：取得一次性授权表访问口
     * 参数：无
     * 返回：RiskGrantDao 实例
     */
    abstract fun riskGrantDao(): RiskGrantDao

    /**
     * 功能：取得审计表访问口
     * 参数：无
     * 返回：AuditDao 实例
     */
    abstract fun auditDao(): AuditDao

    /**
     * 功能：取得记忆 v2（App × 功能域提示合集）访问口
     * 参数：无
     * 返回：MemorySkillDao 实例
     */
    abstract fun memorySkillDao(): MemorySkillDao

    /**
     * 功能：取得配置与设备能力表访问口
     * 参数：无
     * 返回：ConfigDao 实例
     */
    abstract fun configDao(): ConfigDao

    /**
     * 功能：取得定时任务表访问口
     * 参数：无
     * 返回：ScheduledTaskDao 实例
     */
    abstract fun scheduledTaskDao(): ScheduledTaskDao

    companion object {

        /**
         * 1 → 2 迁移：补计划与游标字段。
         *
         * 全部用 ADD COLUMN + DEFAULT 完成：旧行保留，任务列表与审计不丢。
         * 列默认值必须与实体上的 `@ColumnInfo(defaultValue = ...)` 一致，
         * 否则 Room 的迁移后校验会报 "Migration didn't properly handle"。
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {

            /**
             * 功能：执行迁移
             * 参数：db 目标版本的数据库连接
             * 返回：无
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN plan_json TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE tasks ADD COLUMN plan_version INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN plan_subtask_index INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN plan_step_index INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE action_intent ADD COLUMN plan_version INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE action_intent ADD COLUMN plan_step_id TEXT")
            }
        }

        /**
         * 2 → 3 迁移：配方表补 last_task_id。
         *
         * 可空列，不需要 DEFAULT；旧行读出 null，按"还没被任何任务计入过"处理。
         */
        val MIGRATION_2_3: Migration = object : Migration(2, 3) {

            /**
             * 功能：执行迁移
             * 参数：db 目标版本的数据库连接
             * 返回：无
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE mem_procedure ADD COLUMN last_task_id TEXT")
            }
        }

        /**
         * 3 → 4 迁移：任务表补执行期会话计数。
         *
         * 旧行读出空串，按"没有用掉任何重规划/自愈余量"处理；正在跑的任务续跑时
         * 会从默认计数重新开始，这与升级前进程被杀的行为一致。
         */
        /**
         * 4 → 5 迁移：审计表补模型 token 用量。
         *
         * 两列都带 DEFAULT 0：旧行读出 0，含义是"没有记录过用量"，不是"没花 token"。
         * 从这一版起每次模型调用都会记实测值，便于按任务核算成本。
         */
        val MIGRATION_4_5: Migration = object : Migration(4, 5) {

            /**
             * 功能：执行迁移
             * 参数：db 目标版本的数据库连接
             * 返回：无
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE audit ADD COLUMN prompt_tokens INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE audit ADD COLUMN completion_tokens INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * 5 → 6 迁移：审计表补四段耗时。
         *
         * 四列都带 DEFAULT 0：旧行读出 0，含义是"这一版之前没有计时"，不是"零耗时"。
         * 统计时只用 total_ms > 0 的行，避免把旧记录算成极快的步。
         */
        val MIGRATION_5_6: Migration = object : Migration(5, 6) {

            /**
             * 功能：执行迁移
             * 参数：db 目标版本的数据库连接
             * 返回：无
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE audit ADD COLUMN observe_ms INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE audit ADD COLUMN decide_ms INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE audit ADD COLUMN act_ms INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE audit ADD COLUMN total_ms INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * 6 → 7 迁移：把配方从扁平步骤升级成页面/动作两层节点树。
         *
         * `mem_procedure.steps_json` 保留：继续作为"树派生出来的扁平快照"写入，供旧导出格式兼容；
         * 读取、编辑与执行只认节点表，避免两个真值源。
         *
         * 分组规则与写入侧共用 [ProcedureTree]：迁移里另写一套 SQL 分组，迟早会出现两种口径。
         */
        val MIGRATION_6_7: Migration = object : Migration(6, 7) {

            /**
             * 功能：执行迁移
             * 参数：db 目标版本的数据库连接
             * 返回：无
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `mem_procedure_page` (" +
                        "`id` TEXT NOT NULL, `procedure_id` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                        "`page_path` TEXT, `signature_json` TEXT NOT NULL DEFAULT '', " +
                        "`sort_order` INTEGER NOT NULL DEFAULT 0, `created_at` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_mem_procedure_page_procedure_id` " +
                        "ON `mem_procedure_page` (`procedure_id`)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `mem_procedure_action` (" +
                        "`id` TEXT NOT NULL, `procedure_id` TEXT NOT NULL, `page_id` TEXT NOT NULL, " +
                        "`action_kind` TEXT NOT NULL, `title` TEXT NOT NULL, `anchor_json` TEXT, " +
                        "`slots_json` TEXT NOT NULL DEFAULT '', `sort_order` INTEGER NOT NULL DEFAULT 0, " +
                        "PRIMARY KEY(`id`))",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_mem_procedure_action_procedure_id` " +
                        "ON `mem_procedure_action` (`procedure_id`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_mem_procedure_action_page_id` " +
                        "ON `mem_procedure_action` (`page_id`)",
                )
                // 不再回填四层树：v15 会直接删除这三张表，回填只是白做功；
                // 而且旧编解码（ProcedureCodec）已随记忆 v2 一起移除。
            }
        }

        /**
         * 7 → 8 迁移：偏好升级为结构化。
         *
         * 全部列带默认值：旧行的 `category=GENERAL`、`value=content`、`confidence=1.0`、
         * `status=ACTIVE`，语义等价于"用户手写的一般经验"，不丢任何一条。
         */
        val MIGRATION_7_8: Migration = object : Migration(7, 8) {

            /**
             * 功能：执行迁移
             * 参数：db 目标版本的数据库连接
             * 返回：无
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE mem_preference ADD COLUMN category TEXT NOT NULL DEFAULT 'GENERAL'")
                db.execSQL("ALTER TABLE mem_preference ADD COLUMN subject TEXT")
                db.execSQL("ALTER TABLE mem_preference ADD COLUMN value TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE mem_preference ADD COLUMN confidence REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE mem_preference ADD COLUMN status TEXT NOT NULL DEFAULT 'ACTIVE'")
                db.execSQL("ALTER TABLE mem_preference ADD COLUMN hit_count INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE mem_preference ADD COLUMN last_used_at INTEGER NOT NULL DEFAULT 0")
                // 旧文本策略没有结构化值：正文即值，保证按值去重/匹配至少有一份可用数据
                db.execSQL("UPDATE mem_preference SET value = content WHERE value = ''")
            }
        }

        /**
         * 8 → 9 迁移：新增定时任务表。
         *
         * 新表没有旧数据要搬；一次性任务触发后由调度器置 `enabled=0`，不做物理删除，
         * 保留"上次执行结果"给用户看。
         */
        val MIGRATION_8_9: Migration = object : Migration(8, 9) {

            /**
             * 功能：执行迁移
             * 参数：db 目标版本的数据库连接
             * 返回：无
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `scheduled_task` (" +
                        "`id` TEXT NOT NULL, `title` TEXT NOT NULL, `input_text` TEXT NOT NULL, " +
                        "`hour` INTEGER NOT NULL, `minute` INTEGER NOT NULL, `repeat_kind` TEXT NOT NULL, " +
                        "`repeat_days` TEXT NOT NULL DEFAULT '', `enabled` INTEGER NOT NULL, " +
                        "`allow_l2a` INTEGER NOT NULL, `trigger_at` INTEGER NOT NULL, " +
                        "`last_run_at` INTEGER NOT NULL DEFAULT 0, `last_task_id` TEXT, " +
                        "`last_state` TEXT, `created_at` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            /**
             * 功能：执行迁移
             * 参数：db 目标版本的数据库连接
             * 返回：无
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN session_json TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * 9 → 10 迁移：任务表新增结果总结列（v0.3.4）。
         *
         * 可空且不加 DEFAULT：旧任务没有总结，读取时为 null，界面按"无总结"处理；
         * 加 DEFAULT '' 会让 Room 的 schema 校验与实体声明不一致。
         */
        val MIGRATION_9_10: Migration = object : Migration(9, 10) {
            /**
             * 功能：执行迁移
             * 参数：db 目标版本的数据库连接
             * 返回：无
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN summary TEXT")
            }
        }

        /**
         * 10 → 11 迁移：审计事件流索引（v0.3.6）。
         *
         * 索引名必须与 Room 按实体 indices 生成的默认名逐字一致，
         * 否则迁移后校验会报 "Migration didn't properly handle"。
         */
        val MIGRATION_10_11: Migration = object : Migration(10, 11) {
            /**
             * 功能：执行迁移
             * 参数：db 目标版本的数据库连接
             * 返回：无
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_audit_risk_level_decision_ts` " +
                        "ON `audit` (`risk_level`, `decision`, `ts`)",
                )
            }
        }

        /**
         * 11 → 12 迁移：任务表补稳定性原因码（v0.3.15）。
         *
         * 可空列，不需要 DEFAULT；旧任务读出 null，表示升级前没有记录原因码，
         * 不参与按码统计。
         */
        val MIGRATION_11_12: Migration = object : Migration(11, 12) {
            /**
             * 功能：执行迁移
             * 参数：db 目标版本的数据库连接
             * 返回：无
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN reason_code TEXT")
            }
        }

        /**
         * 12 → 13 迁移：配方表补语言无关结构签名（v0.3.16）。
         *
         * 非空列必须给 DEFAULT，且要与实体上的 defaultValue 逐字一致；旧行读出空串，
         * 表示升级前没有记录结构证据，跨语言匹配会跳过它们。
         */
        val MIGRATION_12_13: Migration = object : Migration(12, 13) {
            /**
             * 功能：执行迁移
             * 参数：db 目标版本的数据库连接
             * 返回：无
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE mem_procedure ADD COLUMN structure_signature_json " +
                        "TEXT NOT NULL DEFAULT ''",
                )
            }
        }

        /**
         * 13 → 14 迁移：记忆 v2 建表、偏好合并、旧配方数据清空（设计文档 §2.5.9）。
         *
         * 建表 SQL 必须与 [MemorySkillEntity] 的 defaultValue 逐字一致，否则 Room 的 schema 校验会失败；
         * 索引名沿用 Room 的生成规则（index_<表>_<列...>）。
         * 偏好合并为一条 (package_name='*', capability='PREFERENCE')，多条用换行拼接；
         * 没有 ACTIVE 偏好时不插入，避免产生空正文的伪记忆。
         * 旧配方三表只清数据、不 DROP：旧实体与 DAO 仍在，DROP 会让 Room 校验与旧代码同时失效；
         * 表结构与代码的删除留到 v15。
         */
        val MIGRATION_13_14: Migration = object : Migration(13, 14) {
            /**
             * 功能：执行迁移
             * 参数：db 目标版本的数据库连接
             * 返回：无
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `mem_skill` (" +
                        "`id` TEXT NOT NULL, " +
                        "`package_name` TEXT NOT NULL, " +
                        "`capability` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`body` TEXT NOT NULL, " +
                        "`triggers` TEXT NOT NULL DEFAULT '', " +
                        "`status` TEXT NOT NULL DEFAULT 'ACTIVE', " +
                        "`injected_count` INTEGER NOT NULL DEFAULT 0, " +
                        "`misfired_count` INTEGER NOT NULL DEFAULT 0, " +
                        "`confidence` REAL NOT NULL DEFAULT 1.0, " +
                        "`app_version_code` INTEGER NOT NULL DEFAULT 0, " +
                        "`last_verified_at` INTEGER NOT NULL DEFAULT 0, " +
                        "`created_at` INTEGER NOT NULL, " +
                        "`updated_at` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))",
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_mem_skill_package_name_capability` " +
                        "ON `mem_skill` (`package_name`, `capability`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_mem_skill_status` ON `mem_skill` (`status`)",
                )
                val now = System.currentTimeMillis()
                db.execSQL(
                    "INSERT INTO mem_skill (id, package_name, capability, title, body, triggers, status, " +
                        "injected_count, misfired_count, confidence, app_version_code, last_verified_at, " +
                        "created_at, updated_at) " +
                        "SELECT 'preference-global', '*', 'PREFERENCE', '全局偏好', " +
                        "COALESCE(group_concat(title || '：' || content, char(10)), ''), " +
                        "'', 'ACTIVE', 0, 0, 1.0, 0, 0, $now, $now " +
                        "FROM mem_preference WHERE status = 'ACTIVE' HAVING COUNT(*) > 0",
                )
                db.execSQL("DELETE FROM mem_procedure_action")
                db.execSQL("DELETE FROM mem_procedure_page")
                db.execSQL("DELETE FROM mem_procedure")
            }
        }

        /**
         * 14 → 15 迁移：删除旧配方体系（设计文档 §2.5.9）。
         *
         * v14 只清数据不删表，是为了让旧代码与新表共存一版；P3 已把旧实体与 DAO 全部移除，
         * 这里连同表一起删掉。记忆只剩 mem_skill 一张表。
         */
        val MIGRATION_14_15: Migration = object : Migration(14, 15) {
            /**
             * 功能：执行迁移
             * 参数：db 目标版本的数据库连接
             * 返回：无
             */
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS mem_procedure_action")
                db.execSQL("DROP TABLE IF EXISTS mem_procedure_page")
                db.execSQL("DROP TABLE IF EXISTS mem_procedure")
                db.execSQL("DROP TABLE IF EXISTS mem_preference")
            }
        }
    }
}
