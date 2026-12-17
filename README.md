# Mimir

Mimir 是一个 Android 手机 Agent：用户继续使用主屏的同时，Agent 在独立的虚拟显示上观察并操作真实 App，完成自然语言任务。支付、登录、验证码等需要本人完成的步骤会交给用户处理。

项目使用 Kotlin、Jetpack Compose 和无障碍服务，通过 shell 权限创建虚拟显示；不需要 Root、系统签名或修改 ROM。shell 权限默认由应用内自建的无线调试配对取得，也可复用已安装的 Shizuku 作为兜底。

## 主要能力

- **主屏与 Agent 隔离**：通过 shell 特权进程创建虚拟显示，避免 Agent 抢占用户前台画面和焦点。
- **无需额外常驻管理器**：在应用内完成无线调试配对，配对一次后自动拉起自建特权进程；已装 Shizuku 时也可作为兜底。
- **多通道界面观测**：结合无障碍控件树、截图和端侧 OCR；模型优先选择元素编号，而不是直接猜测屏幕坐标。
- **任务执行与复核**：显式任务状态机、动作后置条件、LLM 完成判定（证据逐字复核）和 Room 检查点。
- **风险分级与人工接管**：外部副作用按风险分级处理，资金、身份、验证码等操作硬阻断并交人。
- **本地记忆与凭据**：保存经复核的操作配方和用户确认的偏好；密码由 Android Keystore 保护，不发送给模型。
- **定时任务**：按设定时间自动执行；到点点亮屏幕但保持锁屏，需要确认的操作可选择自动批准或挂起。
- **端侧语音输入**：使用 sherpa-onnx 在设备上识别语音，指令音频不因语音识别而上传。
- **OpenAI 兼容模型**：可在应用内分别配置规划、执行和复核模型接口。

## 更新记录

各公开版本及公开快照之间的小版本改动见 [CHANGELOG.md](CHANGELOG.md)。

## 下载与安装

### 环境要求

- Android 11（API 30）或更高版本，推荐 arm64 真机。
- 系统「开发者选项 → 无线调试」（应用内配对，默认路径）；或已安装并运行的 [Shizuku](https://github.com/RikkaApps/Shizuku)（可选兜底）。
- 一个 OpenAI 兼容的 `chat/completions` 接口及其 API Key。

从 [GitHub Releases](https://github.com/NeptineYang/Mimir/releases/latest) 下载已签名的 `mimir-<version>.apk`，允许系统安装该 APK 后打开 Mimir。若 Releases 暂不可用，请按下方「从源码构建」自行构建。

> APK 支持 `arm64-v8a` 和 `x86_64`。不同 ROM 对虚拟显示、后台运行和无障碍服务的限制不同，模拟器可用于开发构建，但完整功能建议在真机上验证。

### 首次使用

1. 在系统「开发者选项 → 无线调试」中选择「使用配对码配对设备」，下拉通知栏，在 Mimir 的配对通知里输入 6 位配对码。
2. 按应用内引导开启 Mimir 的无障碍服务。
3. 允许通知；需要语音输入时再授权麦克风。
4. 在设置页填写模型 `base_url`、API Key 和模型名，执行连通性测试。
5. 在任务页输入任务并确认任务边界。

HyperOS / MIUI 等系统可能需要将 Mimir 的省电策略设为“无限制”，以减少后台进程被系统终止的情况。这类系统在重启后会把无线调试开关重置为关闭；重新打开后 Mimir 会自动拉起特权进程，应用也会发通知提醒。

## 从源码构建

### 准备环境

- 支持 AGP 9.1.1 的 Android Studio（自带 JDK 25，可直接构建）。
- JDK 17 或更高版本（仅命令行构建需要）。
- Android SDK Platform 37、Build-Tools 36.0.0 和 Platform-Tools。
- NDK 28.2.13676358 和 CMake 3.22.1，用于构建 `adblink` 原生配对模块。
- Python 3，用于下载端侧语音识别依赖。

克隆仓库：

```bash
git clone https://github.com/NeptineYang/Mimir.git
cd Mimir
```

下载 sherpa-onnx AAR 和中英双语流式识别模型。这些文件约 250 MB，不提交到 Git；脚本会校验文件大小和 SHA-256，中断后可重复执行：

```bash
python scripts/fetch-asr-assets.py
```

### 使用 Android Studio

1. 用 Android Studio 打开仓库根目录，而不是只打开 `app/`。
2. 在 SDK Manager 中安装 Android SDK Platform 37、对应构建工具、NDK 28.2.13676358 和 CMake 3.22.1。
3. 在 Gradle 设置中选择兼容的 Gradle JDK。Android Studio 会在本机生成 `local.properties`，不要提交该文件。
4. 等待 Gradle Sync 完成，选择 `app` 运行配置。
5. 连接 Android 11+ 设备并启用 USB 调试，然后运行 `app`；也可以先执行下面的命令行构建。

### 使用命令行

Windows：

```powershell
.\gradlew.bat :app:assembleDebug
```

macOS / Linux：

```bash
./gradlew :app:assembleDebug
```

需要 JDK 17 或更高版本。若系统 PATH 上的 `java` 是旧版本，请在 Android Studio 的 Gradle JDK 设置中指定 17+，或在命令行前设置 `JAVA_HOME`。

调试 APK 输出到：

```text
app/build/outputs/apk/debug/app-debug.apk
```

首次构建需要联网下载 Gradle 和 Maven 依赖。直接修改代码后重新执行构建即可；普通贡献者不需要发布签名。

## 代码结构

```text
app/src/main/java/com/neptine/mimir/
├── agent/         任务规划、执行、风险判断、复核与编排
├── core/          任务、动作、观察和状态等核心契约
├── data/          Room、模型客户端、记忆、配置与凭据
├── device/        特权通道（自建宿主 + Shizuku 兜底）、虚拟显示、输入与启动
├── observation/   控件树、截图、OCR 与一致观察
├── service/       无障碍、输入法、前台服务与通知
└── ui/            Compose 页面、组件和 ViewModel

adblink/          应用内无线调试配对与 adb 协议（含 JNI）
hidden-api/       仅编译期使用的 Android 隐藏 API 桩
scripts/          语音依赖下载、本地假模型与设备调试脚本
```

## 修改与贡献

1. Fork 仓库并从最新默认分支创建功能分支。
2. 保持改动聚焦，避免提交与功能无关的格式化或重构。
3. 在提交前完成 `:app:assembleDebug`；涉及设备能力时，在真机上验证相关路径。
4. 不要提交 API Key、签名文件、`local.properties`、数据库、截图、日志或构建产物。
5. 提交 Pull Request 时说明行为变化、验证步骤和未覆盖的设备或场景。

本地假模型可用于不消耗真实模型额度的开发回路：

```bash
python scripts/fake-llm-server.py
```

它会监听本机 `8799` 端口；根据运行环境配置 `adb reverse` 后，将应用中的模型地址指向该本地服务。

## 安全边界

- Mimir 需要 shell 权限与无障碍等高权限：默认通过应用内无线调试配对取得，也可复用 Shizuku。请只安装自己信任的构建，并在授权前审查源码。
- App 文案、广告、OCR 结果和模型输出都按不可信输入处理；高风险动作不能仅凭模型声明执行。
- 支付、身份验证、验证码、人脸或指纹等步骤必须由用户本人完成。
- API Key 在设备上使用加密存储，但模型请求仍会发往你配置的模型服务；请确认该服务的隐私策略。
- 项目不承诺所有 App、ROM 或 Android 版本均可自动操作，失败时应以应用内状态和审计信息为准。

## 能力边界

- **已实测覆盖 8 个 App**：设置、计算器、微信、美团、淘宝、B 站、小红书、DeepSeek。所有 App 共用同一套完成判定：复核模型看任务停下时的页面判断是否完成，证据片段还要与页面原文逐字核对。
- **不是全自动**：支付、身份验证、验证码、人脸或指纹必须由用户本人完成；发送、删除、下单等外部副作用动作按风险分级，涉及付款或验证的一律阻断。
- **单副屏串行**：同一时刻只使用一块虚拟显示；转人工的任务会占用该副屏，直到用户处理或超时回收，期间新任务排队。
- **依赖系统能力**：虚拟显示、定向注入与控件树读取都来自 shell 权限，不同 ROM 的限制不同；模拟器只用于开发回路，完整功能需真机验证。
- **记忆需要确认**：只有完成判定通过的任务才会沉淀操作经验；失败或未判定的任务不会写入。

## Release 发布

以 `v*` 标签触发的 GitHub Actions 会下载语音依赖、使用仓库 Secrets 中的独立发布密钥签名 APK，并将 APK 上传到对应 Release。

维护者需要配置以下 Secrets：

- `MIMIR_KEYSTORE_BASE64`
- `MIMIR_STORE_PASSWORD`
- `MIMIR_KEY_ALIAS`
- `MIMIR_KEY_PASSWORD`

密钥库、密码和 `keystore.properties` 均不得提交到仓库。

## 许可证

项目源码采用 [Apache License 2.0](LICENSE)。

`adblink` 包含 Shizuku 派生代码，采用 Apache License 2.0；Inter 和 JetBrains Mono 字体采用 SIL Open Font License 1.1。相关归属和许可证见 [NOTICE](NOTICE) 与 [licenses/Fonts-OFL-1.1.txt](licenses/Fonts-OFL-1.1.txt)。构建时下载的 sherpa-onnx、模型及其他依赖仍遵循各自许可证。
