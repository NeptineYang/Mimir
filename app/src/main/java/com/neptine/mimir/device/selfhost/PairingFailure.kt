package com.neptine.mimir.device.selfhost

/**
 * 配对失效的识别规则（纯逻辑，便于单测锁定）。
 *
 * 手机重启或重开无线调试后，设备可能忘掉之前的配对关系：本地还留着旧 adb 密钥，
 * 但 adbd 会在 TLS 握手阶段拒绝客户端证书。只有识别出这类失败，才能把状态从
 * 「已配对」切回「还没配对」，避免界面反复撞同一个握手错误并只显示一段 OpenSSL 原文。
 */
internal object PairingFailure {

    /**
     * 证书被拒的标记：客户端是 BoringSSL 的 TLS alert 名，服务端是校验失败结果。
     * 两者都取自真机日志。
     */
    private val CERTIFICATE_REJECTED_MARKS = listOf("CERTIFICATE_UNKNOWN", "CERTIFICATE_VERIFY_FAILED")

    /** 配对失效时给界面看的说明。 */
    const val MESSAGE = "配对已失效：手机重启或重开无线调试后不再信任本机密钥，已清除旧密钥，请重新配对"

    /**
     * 功能：判断启动失败的原因是否为"设备不再信任本机证书"
     * 参数：reason 自检失败原因（异常消息或命令输出）
     * 返回：命中证书被拒特征为 true
     */
    fun isCertificateRejected(reason: String): Boolean =
        CERTIFICATE_REJECTED_MARKS.any { reason.contains(it) }
}
