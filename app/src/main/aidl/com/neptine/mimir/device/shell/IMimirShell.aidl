// 设备层特权通道（设计文档 §2.2）。
//
// 实现跑在 Shizuku UserService（shell uid）：建屏、取帧、拉起 App 需要
// CAPTURE_VIDEO_OUTPUT / START_ANY_ACTIVITY 一类 shell 级权限，只有这个进程持有。
// 该接口只做"命令转发 + 结果回传"，不含任何业务判断；风险分级与授权在 app 进程的 Guard 里。

package com.neptine.mimir.device.shell;

interface IMimirShell {

    /**
     * 创建私有虚拟屏。
     * 返回 displayId；失败抛异常。
     */
    int createDisplay(String name, int width, int height, int dpi);

    /** 销毁虚拟屏并释放取帧 surface。 */
    void destroyDisplay(int displayId);

    /**
     * 回收本服务创建、但调用方已经不再持有的虚拟屏。
     * keepDisplayId 为需要保留的屏（没有则传 -1）。
     * 返回销毁的屏数量。
     *
     * 存在意义：结果页保留计时器只活在 app 进程里，重装或进程重启后计时器丢失，
     * 副屏会作为孤儿留在系统中，反复累积到虚拟屏资源退化（真机需重启手机才能恢复）。
     */
    int reapDisplays(int keepDisplayId);

    /**
     * 抓取一帧画面，返回 WebP 编码字节；无法取帧时返回 null。
     * timeoutMs 为单次取帧超时。
     */
    @nullable byte[] captureDisplay(int displayId, int timeoutMs);

    /** 把目标 App 拉起并显示到指定副屏；包名无启动入口时返回 false。 */
    boolean launchApp(String packageName, int displayId);

    /**
     * 按系统 Intent action 在指定副屏打开页面（只读复验用）。
     * action 无法解析或启动失败时返回 false。
     */
    boolean launchAction(String action, int displayId);

    /** 移除目标包不在指定显示上的任务，用于清掉跑到主屏的那份。 */
    boolean removeTasksOutside(String packageName, int displayId);

    /**
     * 清理目标包在指定显示内/外的全部任务。
     * 用于“am start 返回 started=true 但副屏没有可见窗口”的陈旧活动迁移：先清干净再重拉。
     * 返回至少清掉一个任务为 true。
     */
    boolean clearStaleTasks(String packageName, int displayId);

    /**
     * 判断目标包是否在指定显示上存在任务。
     * 无障碍窗口索引偶发退化（副屏窗口读不出来）时，用它判断"应用到底有没有拉起来"。
     */
    boolean hasTaskOnDisplay(String packageName, int displayId);

    /**
     * 把目标包在指定显示上的根任务搬到主屏（并置顶，由用户点击通知触发）。
     * 返回搬走的系统 taskId；没有任务或移动失败返回 -1。
     */
    int moveTaskToMain(String packageName, int displayId);

    /** 把指定系统任务带到前台（结果通知点击后用）。 */
    boolean bringTaskToFront(int taskId);

    /** 向指定副屏注入一次点击。返回值只代表系统接受事件，不代表动作生效。 */
    boolean tap(int displayId, float x, float y, long pressMs);

    /** 沿给定轨迹向指定副屏注入一次滑动。 */
    boolean swipe(int displayId, in float[] xs, in float[] ys, long durationMs);

    /** 向指定副屏注入一次按键。 */
    boolean key(int displayId, int keyCode);

    /**
     * 注入一次带修饰键的按键。
     * metaState 承载 SHIFT 等修饰位，供 ASCII 文本逐字符键入使用。
     */
    boolean keyWithMeta(int displayId, int keyCode, int metaState);

    /**
     * 注入单次按键动作（action 为 KeyEvent.ACTION_DOWN/ACTION_UP）。
     * 逐字符键入需要"按下 SHIFT → 字符 → 抬起 SHIFT"这种序列，
     * 只给 keyCode+metaState 的成对注入无法表达"按住修饰键"。
     */
    boolean keyAction(int displayId, int keyCode, int metaState, int action);

    /**
     * 写入全局剪贴板。
     * 用于中文输入：SET_TEXT 与按键注入都不支持中文，先写剪贴板再注入 KEYCODE_PASTE
     * 是唯一不切输入法的通路。shell uid 不受 Android 10+ 后台剪贴板限制。
     */
    boolean setClipboardText(String text);

    /**
     * 读取指定 App 的 VIBRATE 应用操作模式（allow/ignore/default/deny/foreground）。
     * 读不到或包名不存在时返回空串。
     *
     * 为什么需要：虚拟屏只能隔离显示，不能隔离物理马达；目标 App 在副屏上滚动滚轮时
     * 触发的触感会振动整机，主屏用户能明显感觉到（§2.2 零干扰）。
     */
    String getVibrateMode(String packageName);

    /**
     * 设置指定 App 的 VIBRATE 应用操作模式；成功返回 true。
     * 任务开始前设为 ignore，结束后恢复读到的原值。
     */
    boolean setVibrateMode(String packageName, String mode);

    /** 列出有启动入口的第三方应用包名。 */
    String[] launchablePackages();

    /** 启用或停用某个输入法。 */
    boolean setImeEnabled(String imeId, boolean enabled);

    /** 把某个输入法切换为系统默认。 */
    boolean setIme(String imeId);

    /** 读取当前系统默认输入法的 id；读取失败返回空串。 */
    String currentImeId();

    /**
     * 让壳进程体面退出。
     * 用于并发拉起时的仲裁、升级换代，以及令牌失效后的清理：旧进程不退出会和新的并存，
     * 两者抢同一块虚拟屏与同一份日志。
     */
    void shutdown();

    /**
     * 移除目标包在指定显示上的任务（不动主屏那份）。
     * 任务收尾销毁副屏前调用：部分 ROM 会把已销毁内容的任务留在最近任务里，
     * 缩略图是白屏、点开回到 App 首页。返回至少清掉一个任务为 true。
     */
    boolean removeTasksOnDisplay(String packageName, int displayId);
}
