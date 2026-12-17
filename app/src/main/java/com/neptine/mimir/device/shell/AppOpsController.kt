package com.neptine.mimir.device.shell

import android.util.Log
import java.util.concurrent.TimeUnit

/**
 * 应用操作（AppOps）读写（设计文档 §2.2 零干扰）。
 *
 * 虚拟屏只能隔离显示，隔离不了物理马达：目标 App 在副屏上的触感（滚轮刻度、按钮反馈）
 * 会让整机振动，主屏用户同样能感觉到。任务期间把目标 App 的 VIBRATE 置为 ignore，
 * 结束再恢复，是唯一不改变系统全局触感设置的做法。
 *
 * 走 `appops` 命令行而不是反射 AppOpsManager：本进程是 shell uid，命令行本身就是
 * shell 的官方入口；“读原值 → 写 ignore → 恢复”三步用同一种输出格式最不容易漂移。
 */
internal class AppOpsController {

    /**
     * 功能：读取指定 App 的 VIBRATE 模式
     * 参数：packageName 目标包名
     * 返回：allow/ignore/default/deny/foreground；读不到或包名不存在时为空串
     */
    fun getVibrateMode(packageName: String): String {
        if (packageName.isBlank()) return ""
        val result = runCommand(listOf(APP_OPS, GET, packageName, VIBRATE_OP))
        if (result.exitCode != 0) return ""
        // 输出形如 "VIBRATE: default; time=+9m11s ago; duration=+61ms"
        val line = result.output.lineSequence().firstOrNull { it.startsWith("$VIBRATE_OP:") } ?: return ""
        val mode = line.substringAfter(':').substringBefore(';').trim()
        return if (mode in VALID_MODES) mode else ""
    }

    /**
     * 功能：设置指定 App 的 VIBRATE 模式
     * 参数：packageName 目标包名；mode allow/ignore/default/deny/foreground
     * 返回：命令成功退出为 true
     */
    fun setVibrateMode(packageName: String, mode: String): Boolean {
        if (packageName.isBlank() || mode !in VALID_MODES) return false
        val result = runCommand(listOf(APP_OPS, SET, packageName, VIBRATE_OP, mode))
        if (result.exitCode != 0) {
            Log.w(TAG, "设置 VIBRATE=$mode 失败 pkg=$packageName 输出=${result.output.take(200)}")
        }
        return result.exitCode == 0
    }

    /**
     * 功能：执行一条 appops 命令并收集输出
     * 参数：args 命令参数（不含可执行文件）
     * 返回：退出码与合并后的标准输出/错误输出
     */
    private fun runCommand(args: List<String>): CommandResult = runCatching {
        val process = ProcessBuilder(args).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        if (!process.waitFor(COMMAND_TIMEOUT_SEC, TimeUnit.SECONDS)) {
            process.destroy()
            return@runCatching CommandResult(-1, "命令超时：${args.joinToString(" ")}")
        }
        CommandResult(process.exitValue(), output)
    }.getOrElse {
        Log.w(TAG, "appops 命令执行失败：${args.joinToString(" ")}", it)
        CommandResult(-1, it.message.orEmpty())
    }

    /** 命令结果：退出码 + 合并输出。 */
    private data class CommandResult(val exitCode: Int, val output: String)

    private companion object {
        const val TAG = "MimirAppOps"

        /** 系统自带命令；shell uid 可直接执行。 */
        const val APP_OPS = "appops"

        const val GET = "get"
        const val SET = "set"

        /** 振动应用操作的名称。 */
        const val VIBRATE_OP = "VIBRATE"

        /** appops 认识的模式；写错会被命令拒绝，这里先挡一层。 */
        val VALID_MODES = setOf("allow", "ignore", "default", "deny", "foreground")

        /** 单条命令的超时；appops 正常在几十毫秒内返回。 */
        const val COMMAND_TIMEOUT_SEC = 5L
    }
}
