package com.neptine.mimir.device

/**
 * 应用操作（AppOps）端口（设计文档 §2.2 零干扰）。
 *
 * 目前只暴露振动一项：虚拟屏隔离不了物理马达，目标 App 在副屏上的触感会振动整机。
 * 风险判断仍留在 app 进程，这个端口只做"读模式 / 写模式"。
 */
interface AppOpsPort {

    /**
     * 功能：读取目标 App 的 VIBRATE 模式
     * 参数：packageName 目标包名
     * 返回：allow/ignore/default/deny/foreground；读不到为空串
     */
    suspend fun getVibrateMode(packageName: String): String

    /**
     * 功能：设置目标 App 的 VIBRATE 模式
     * 参数：packageName 目标包名；mode 模式
     * 返回：命令成功为 true
     */
    suspend fun setVibrateMode(packageName: String, mode: String): Boolean
}
