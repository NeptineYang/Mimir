package com.neptine.mimir.device.selfhost

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 配对失效识别规则（0.4.27）。
 *
 * 手机重启或重开无线调试后设备可能忘记配对关系：本地还有旧密钥，adbd 却在 TLS 握手时
 * 拒绝证书。这里锁住"证书被拒"的识别边界，避免把普通自检失败误判成配对失效。
 */
class PairingFailureTest {

    /** 客户端侧 BoringSSL 报的 TLS alert 名要能识别（真机原文形态）。 */
    @Test
    fun sslAlertCertificateUnknownIsPairingInvalid() {
        val reason = "Read error: ssl=0xb400007503619618: Failure in SSL library, usually a protocol error\n" +
            "error:10000416:SSL routines:OPENSSL_internal:SSLV3_ALERT_CERTIFICATE_UNKNOWN " +
            "(/usr/local/google/home/prb/src/boringssl/ssl/tls_record.cc:594 0x1:0x00000001)"
        assertTrue(PairingFailure.isCertificateRejected(reason))
    }

    /** adbd 侧校验失败的标记同样识别。 */
    @Test
    fun verifyFailedMarkIsPairingInvalid() {
        assertTrue(PairingFailure.isCertificateRejected("Handshake failed in SSL_accept/SSL_connect [CERTIFICATE_VERIFY_FAILED]"))
    }

    /** 其它自检失败（空输出、命令报错）不能误判成配对失效。 */
    @Test
    fun otherSelfTestFailuresAreNotPairingInvalid() {
        assertFalse(PairingFailure.isCertificateRejected(""))
        assertFalse(PairingFailure.isCertificateRejected("adb: not found"))
        assertFalse(PairingFailure.isCertificateRejected("MIMIR_SHELL_SELFTEST_FAILED"))
    }
}
