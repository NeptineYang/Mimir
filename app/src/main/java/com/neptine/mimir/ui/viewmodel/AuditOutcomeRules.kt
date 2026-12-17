package com.neptine.mimir.ui.viewmodel

/**
 * 审计行的结果口径（只服务展示与「仅失败」筛选）。
 *
 * 旧实现用 `outcome != "SUCCESS"` 判失败，但 Agent 从来不写 `SUCCESS`：
 * 成功写的是 `CONFIRMED` / `STEP_DONE` / `DONE` / `PLAN_DONE`，于是审计页把每一行都标成
 * 「失败」，连"已确认"的事件也带红叉。这里改成显式失败清单——
 * 只有真正表示"没做成 / 被拦下 / 需要人"的结论才算失败。
 */
object AuditOutcomeRules {

    /** 算失败的动作结论；不在表里的结果按已处理展示。 */
    val FAILURES: List<String> = listOf(
        // 动作层
        "NO_EFFECT", "OUTCOME_UNKNOWN", "INVALID_TARGET", "BLIND_TAP", "DUPLICATE_TEXT", "STALE",
        // 循环与预算
        "STUCK", "STEP_TIMEOUT", "STEP_DONE_WEAK_REJECTED", "FINISH_REJECTED",
        "REPLAN_LIMIT", "REPLAN_GAVE_UP", "OVERLAY_LOOP",
        // 环境与页面
        "LAUNCH_FAILED", "MAIN_SCREEN_CONFLICT", "DISPLAY_MISMATCH", "APP_GONE",
        "UNRESOLVED_WRITE", "MODEL_PARSE", "MISMATCH", "PLAN_FALLBACK", "VISION_ONLY",
        // 记忆
        "MEMORY_SKILL_MISFIRED", "MEMORY_SKILL_DISABLED",
    )

    /** 交给本人继续的结论：不是失败，展示为「已交接」。 */
    val HANDOVERS: List<String> = listOf(
        "PAYMENT_HANDOVER", "HUMAN_VERIFICATION", "HANDOFF_MAIN_OPENED",
    )

    /**
     * 功能：判断结论是否算失败
     * 参数：outcome 审计行的动作结论（可空）
     * 返回：在失败清单里为 true
     */
    fun isFailure(outcome: String?): Boolean = outcome != null && outcome in FAILURES

    /**
     * 功能：判断结论是否属于"交给本人继续"
     * 参数：outcome 审计行的动作结论（可空）
     * 返回：在交接清单里为 true
     */
    fun isHandover(outcome: String?): Boolean = outcome != null && outcome in HANDOVERS
}
