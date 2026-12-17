package com.neptine.mimir.device.shizuku

import com.neptine.mimir.device.AppOpsPort
import com.neptine.mimir.device.shell.ShellSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 应用操作端口的通用实现（设计文档 §2.2）。
 *
 * 两套宿主（自建壳进程与 Shizuku）都经同一条 AIDL 到 shell uid，
 * 因此这里不需要区分宿主；所有调用都是同步 binder，统一切到 IO 线程。
 */
class ShizukuAppOpsPort(private val shell: ShellSession) : AppOpsPort {

    /**
     * 功能：读取目标 App 的 VIBRATE 模式
     * 参数：packageName 目标包名
     * 返回：allow/ignore/default/deny/foreground；读不到为空串
     */
    override suspend fun getVibrateMode(packageName: String): String = withContext(Dispatchers.IO) {
        shell.require().getVibrateMode(packageName)
    }

    /**
     * 功能：设置目标 App 的 VIBRATE 模式
     * 参数：packageName 目标包名；mode 模式
     * 返回：命令成功为 true
     */
    override suspend fun setVibrateMode(packageName: String, mode: String): Boolean =
        withContext(Dispatchers.IO) {
            shell.require().setVibrateMode(packageName, mode)
        }
}
