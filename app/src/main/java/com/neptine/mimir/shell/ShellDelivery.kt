package com.neptine.mimir.shell

import android.content.Context
import android.os.Bundle
import android.os.IBinder
import android.os.Process
import android.util.Log
import com.neptine.mimir.device.shell.IMimirShell
import com.neptine.mimir.device.shell.ShellJanitor
import com.neptine.mimir.device.shell.ShellContext
import com.neptine.mimir.device.shell.ShellProtocol
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import rikka.hidden.compat.ActivityManagerApis

/**
 * 把壳进程的 binder 交给 app 进程。
 *
 * 传递方式与 Shizuku 一致：壳进程没有 ContentResolver 之外的通道能带上 IBinder，
 * 因此走 app 的 ContentProvider `call()`，把 binder 放进 Bundle 里递过去。
 * 安全边界由 provider 的 `android:permission="INTERACT_ACROSS_USERS_FULL"` 与
 * 令牌校验共同保证（见 BridgeProvider）。
 */
class ShellDelivery(private val opts: ShellArgs) {

    /** 是否已有一条重交付线程在跑，避免 app 进程抖动时线程越开越多。 */
    private val reattaching = AtomicBoolean(false)

    /**
     * 功能：启动交付流程（阻塞重试若干次后返回，调用方随后进入 Looper 循环）
     * 参数：service 壳进程的服务实现
     * 返回：交付成功为 true；失败为 false
     */
    fun start(service: IMimirShell.Stub): Boolean {
        // 上一代壳在 app 进程更换后会变成孤儿（binder 断了但进程还在），
        // 它会一直占着一块虚拟屏。新壳一启动就把同名兄弟清掉。
        ShellJanitor.killSiblings()

        val context = runCatching { ShellContext.create() }.getOrElse { error ->
            Log.e(TAG, "建 Context 失败，放弃交付：${error.message}")
            return false
        }
        val authority = "${opts.pkg}${ShellProtocol.AUTHORITY_SUFFIX}"

        repeat(ATTEMPTS) { attempt ->
            val result = attach(context, authority, service)
            if (result.accepted) {
                Log.i(TAG, "attach 成功（第 ${attempt + 1} 次）")
                watchLifeline(context, authority, service, result.lifeline)
                return true
            }
            Thread.sleep(RETRY_GAP_MS)
        }
        Log.w(TAG, "attach 未成功：app 可能不在前台或 provider 不可达")
        return false
    }

    /**
     * 功能：执行一次交付
     * 参数：context 壳进程上下文；authority 目标 provider；service 服务实现
     * 返回：交付结果（是否接受、app 生命线、拒绝原因）
     */
    private fun attach(context: Context, authority: String, service: IMimirShell.Stub): AttachResult {
        val extras = Bundle().apply {
            putBinder(ShellProtocol.KEY_BINDER, service.asBinder())
            putString(ShellProtocol.KEY_TOKEN, opts.token)
            putInt(ShellProtocol.KEY_PROTOCOL, opts.protocol)
            putString(ShellProtocol.KEY_APK, opts.apk)
            putInt(ShellProtocol.KEY_PID, Process.myPid())
            putLong(ShellProtocol.KEY_STARTED, opts.startedAt)
        }
        return runCatching {
            val reply = callProvider(context, authority, extras)
            val accepted = reply?.getBoolean(ShellProtocol.KEY_ACCEPTED) == true
            val reject = reply?.getString(ShellProtocol.KEY_REJECT)
            if (!accepted) {
                Log.w(TAG, "attach 被拒：$reject")
            }
            AttachResult(
                accepted = accepted,
                lifeline = reply?.getBinder(ShellProtocol.KEY_LIFELINE),
                reject = reject,
            )
        }.getOrElse { error ->
            // 反射调用会把真正原因包在 InvocationTargetException 里，必须取 cause 才有用。
            val cause = (error as? java.lang.reflect.InvocationTargetException)?.targetException ?: error
            Log.w(TAG, "attach 异常：${cause.javaClass.simpleName} ${cause.message}")
            AttachResult(accepted = false, lifeline = null, reject = "exception")
        }
    }

    /**
     * 功能：监听 app 进程生命线；app 进程死亡后进入重交付等待
     * 参数：context 壳进程上下文；authority 目标 provider；service 服务实现；lifeline app 生命线
     * 返回：无
     *
     * 这是无 Wi-Fi 场景的关键：壳进程本身还活着时，app 进程被系统回收后
     * 不需要再走一次 adb 就能把 binder 重新递回去。
     */
    private fun watchLifeline(
        context: Context,
        authority: String,
        service: IMimirShell.Stub,
        lifeline: IBinder?,
    ) {
        if (lifeline == null) {
            Log.w(TAG, "回执没有 lifeline，跳过 app 进程重交付监听")
            return
        }
        val recipient = object : IBinder.DeathRecipient {
            override fun binderDied() {
                Log.i(TAG, "app 进程已断开，等待重交付")
                startReattach(context, authority, service)
            }
        }
        val linked = runCatching { lifeline.linkToDeath(recipient, 0) }.isSuccess
        if (!linked) {
            Log.w(TAG, "lifeline linkToDeath 失败，直接进入重交付等待")
            startReattach(context, authority, service)
        }
    }

    /**
     * 功能：启动一条重交付线程（已有线程在跑时不重复启动）
     * 参数：context 壳进程上下文；authority 目标 provider；service 服务实现
     * 返回：无
     */
    private fun startReattach(context: Context, authority: String, service: IMimirShell.Stub) {
        if (!reattaching.compareAndSet(false, true)) return
        Thread({ reattachLoop(context, authority, service) }, "mimir-reattach").apply {
            isDaemon = true
            start()
        }
    }

    /**
     * 功能：等待 app 主进程重新出现，然后重新交付 binder
     * 参数：context 壳进程上下文；authority 目标 provider；service 服务实现
     * 返回：无；成功接管后线程退出
     *
     * 只等 app 进程自己出现，不主动把 app 拉起来：后者会被 HyperOS 的后台策略
     * 反复杀掉再拉起，既不省电也容易被判定成异常。用户打开 Mimir 时再接管。
     */
    private fun reattachLoop(context: Context, authority: String, service: IMimirShell.Stub) {
        while (true) {
            if (appProcessRunning(opts.pkg)) {
                val result = attach(context, authority, service)
                if (result.accepted) {
                    Log.i(TAG, "重交付成功")
                    reattaching.set(false)
                    watchLifeline(context, authority, service, result.lifeline)
                    return
                }
                if (result.reject in TERMINAL_REJECTS) {
                    Log.w(TAG, "重交付被拒（${result.reject}），进程退出")
                    Process.killProcess(Process.myPid())
                    return
                }
            }
            Thread.sleep(REATTACH_GAP_MS)
        }
    }

    /**
     * 功能：判断 app 主进程是否在运行
     * 参数：pkg 应用包名
     * 返回：在运行（进程名与包名完全一致）为 true
     *
     * 用 /proc 而不是 AMS：壳进程是裸 app_process，没有 app 记录；shell uid
     * 读 /proc/<pid>/cmdline 的权限是够的（与 ShellJanitor 同一套做法）。
     */
    private fun appProcessRunning(pkg: String): Boolean {
        if (pkg.isEmpty()) return false
        val entries = File("/proc").listFiles() ?: return false
        for (entry in entries) {
            if (entry.name.toIntOrNull() == null) continue
            val cmdline = runCatching { File(entry, "cmdline").readText() }.getOrNull() ?: continue
            if (cmdline.substringBefore('\u0000') == pkg) return true
        }
        return false
    }

    /** 一次交付的结果。 */
    private data class AttachResult(
        val accepted: Boolean,
        val lifeline: IBinder?,
        val reject: String?,
    )

    /**
     * 功能：把载荷送到 app 的 provider，拿回执
     * 参数：context 壳进程上下文；authority 目标 provider；extras 载荷
     * 返回：回执 Bundle
     *
     * 不能用 ContentResolver：裸 app_process 在 AMS 里没有 app 记录，
     * `getContentProvider` 会抛 "Unable to find app for caller"。只能走
     * `getContentProviderExternal`（Shizuku 用同一条路），再直接调 IContentProvider。
     */
    private fun callProvider(context: Context, authority: String, extras: Bundle): Bundle? {
        val provider = ActivityManagerApis.getContentProviderExternal(authority, 0, null, authority)
            ?: error("拿不到 provider：$authority")

        // 不同系统版本的 IContentProvider#call 重载不同：Android 12+ 是
        // call(AttributionSource, String, String, Bundle)，更早是 call(String, ...)。
        // 运行时按参数类型挑，避免把版本判断写死。
        // 实测 Android 16 上 IContentProvider 同时有两套 call：
        //   (AttributionSource, String authority, String method, String arg, Bundle)
        //   (String callingPkg, String method, String arg, Bundle)
        // 优先用前者（系统正在走的路）。第二个参数是 authority，传错会被
        // ContentProviderProxy 以 "The authority null does not match …" 拒掉。
        val methods = provider.javaClass.methods.filter { it.name == "call" }
        val attributionCall = methods.firstOrNull {
            it.parameterTypes.firstOrNull()?.name == "android.content.AttributionSource"
        }
        if (attributionCall != null) {
            val args = arrayOfNulls<Any?>(attributionCall.parameterTypes.size)
            args[0] = context.attributionSource
            args[1] = authority
            args[attributionCall.parameterTypes.size - 3] = ShellProtocol.METHOD_ATTACH
            args[attributionCall.parameterTypes.size - 2] = null
            args[attributionCall.parameterTypes.size - 1] = extras
            return attributionCall.invoke(provider, *args) as? Bundle
        }
        return provider.call(context.packageName, ShellProtocol.METHOD_ATTACH, null, extras)
    }

    private companion object {
        const val TAG = "MimirDelivery"

        /** 交付重试次数与间隔：app 可能刚好在重建，留出约 2 秒窗口。 */
        const val ATTEMPTS = 5
        const val RETRY_GAP_MS = 400L

        /** 重交付轮询间隔：只查 /proc，没有 binder 往返，3 秒成本可以忽略。 */
        const val REATTACH_GAP_MS = 3_000L

        /**
         * 重交付遇到这些拒绝时不再重试：令牌变了、协议/APK 过期、或已有新壳接管，
         * 继续留着只会占资源或与新一代抢屏。
         */
        val TERMINAL_REJECTS = setOf("token", "proto", "apk", "duplicate")
    }
}
