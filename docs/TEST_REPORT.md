# 云端测试报告

## 0.2 真实 Shizuku 测试

[运行 52951485550](https://github.com/ddrn7391-boop/defaultguard/actions/runs/52951485550) 在独立 Android 16 Google APIs x86_64 模拟器上校验官方 Shizuku 13.6.0 APK 的 SHA-256，仅对测试环境安装并授予 API_V23 权限，以 ADB Shell 启动服务。未向仓库提交 APK。普通设备测试阶段跳过专用 realShizuku 用例，随后脚本独立运行该用例，日志显示 OK (1 test)。

真实连接测试使用生产 Access.connect、Shizuku UserService、系统 PackageManager 和应用侧回读。连续两轮清除测试包首选，PDF、MP4、MKV、ZIP、TXT、AVI、DOCX 均重新解析到指定组件。测试直接调用检查，不涉及真实用户授权弹窗、待机、开机和两品牌真机。CI 专用脚本不得直接用于日常手机。

## 0.1 历史验证 a65811a

[GitHub Actions 第 8 次运行](https://github.com/ddrn7391-boop/defaultguard/actions/runs/51757608043) 成功。编译、Lint、9 项 JUnit、3 项 Robolectric、4 项 Android 16 设备测试及独立 Shell 断言均通过。后续仅补文档和证据。

RecoveryTest 在一次性模拟器里调用生产 Guard.checkAll，使用实际 PackageManager、实际 UID 2000 和相同的 Shell 写入类。PDF、TXT、DOCX、ZIP、MP4、MKV、AVI 两次清除后均回读到 A。每轮再检查一次，无重复写入。模拟授权失效和关闭规则后无新增写入。四种 MIME 及浏览器另做独立命令回读断言，详见下方基线和[证据](EMULATOR_EVIDENCE.txt)。

**没有验证完整的无人值守链路。** 测试由代码主动触发检查，使用 UiAutomation 传输代替 Shizuku 绑定。断言针对系统解析，未用真实播放器解码全部视频。无法据此推断厂商系统能在待机中按时恢复，也没有真机授权或重启证据。

## 环境与失败记录

* Codex Linux x86_64，2 vCPU、8 GiB 内存。预装 JRE 缺 javac，补装 Corretto JDK 21、Android 命令行工具、Platform 36 rev 2、Build Tools 35.0.0、platform-tools、Emulator 37.3.10、Google APIs x86_64 API 36 r07，Wrapper 8.13。
* 无 /dev/kvm，emulator -accel-check 返回 3 和 KVM requires a CPU that supports vmx or svm。创建 guard AVD，首次报 Not enough space to create userdata partition (4400.15 MB available, 7372.80 MB needed)，缩小配置后模拟器仍恢复 6 GiB 分区。使用稀疏 ext4 映像，-accel off 默认报 Software CPU emulation is not supported。按模拟器提示设置 ANDROID_I_WANT_MY_TCG=yes 后进入冷启动，约 15 分钟后 adb devices 仍为 emulator-5554 offline，停止该实例。改用 GitHub Actions KVM。
* 本机首次长构建期间加入新测试发送端，已生成 app-debug.apk，fixture 的旧配置找不到 FileProvider，随后使用包含 AndroidX Core 的完整配置回归。未上传 APK。
* CI 首轮旧 SDK tools 包失效，第二次未找到 sdkmanager，已改用 runner 的完整 SDK 路径。第 4 次构建与 JVM 测试成功，Lint 发现 readNBytes 需要 API 33，改用有界缓冲读取。
* [第 5 次运行](https://github.com/ddrn7391-boop/defaultguard/actions/runs/51755935626) 在 9da21be 成功完成 assembleDebug、testDebugUnitTest、lintDebug、:app:assembleDebugAndroidTest。在真实 Android 16 模拟器启动 3 项 instrumentation 测试，2 通过。显式目标解析和两跳 URI 授权读取样本成功。竞争测试在最后的网页项失败，只返回 com.android.chrome，文件与视频枚举先前断言已通过。随后对 HTTPS 枚举加 MATCH_ALL。

* [第 6 次运行](https://github.com/ddrn7391-boop/defaultguard/actions/runs/51756620837) 构建后 Robolectric 在 MavenArtifactFetcher 获取运行镜像时遇到 HTTP IOException，9 个纯 JVM 测试正常。已显式指定 Maven Central、缓存并重试一次。设备测试独立执行，工作流最终仍要求 JVM 测试通过。

## 覆盖范围

| 需求编号 | 测试证据及边界 |
|---|---|
| 1–4 | 32 种扩展名的映射、目标替换由 JUnit 测试。设备端查询竞争处理器，未逐一播放所有编码或打开真实 Office 文档 |
| 5–6 | 缺失、通用与冲突 MIME 做规则单测，设备端用 application/octet-stream 发送 sample.txt，经分发器传给第二应用并读取首字节 |
| 7–10 | 两个同时安装的独立应用。逐次新装、升级、禁用、卸载及重装签名变化未做完整设备验证 |
| 11–13 | 模拟器清除测试包首选并恢复，浏览器在测试包间切换，未重置个人设备的全部偏好 |
| 14–20 | 本地配置重新加载有 Robolectric 覆盖。重启、杀进程、待机、省电、后台限制、Shizuku 停止和撤权尚未实测 |
| 21–23 | 读取成功、禁止 file URI 与自跳、重复 MIME 冲突已有测试。真实丢失授权和跨多个应用回跳未完整验证 |
| 24–25 | 单测覆盖开关与目标替换，设备回归验证关闭后无新增写入，未验证写入中途取消的系统竞态 |
| 26–29 | 合成发送端及显式组件有测试，厂商入口、域名接管和分发器自身关联被清除后的实际恢复需实机 |
| 30 | 退避时间和四次上限为单测，未长时间运行 JobScheduler |

## 复现

执行 ./gradlew assembleDebug testDebugUnitTest lintDebug :app:assembleDebugAndroidTest，空白 API 36 AVD 上执行 bash scripts/device.sh。Windows 见 [BUILD](BUILD.md)。Shell 探针只允许一次性 CI 环境，手动触发 Android 工作流即可。两品牌按 [小米](XIAOMI_TEST.md) 和 [OPPO](OPPO_TEST.md) 逐项记录。设备测试成功不证明任何特定厂商权限。

## 已通过的基线 de0a951

[Actions 第 7 次运行](https://github.com/ddrn7391-boop/defaultguard/actions/runs/51756877677) 成功。[结果摘录](EMULATOR_EVIDENCE.txt)

| 层级 | 结果 |
|---|---|
| 编译 | assembleDebug、:app:assembleDebugAndroidTest 成功，lintDebug 通过，未声明零警告 |
| JUnit | 9/9 通过 |
| Robolectric | API 36，3/3 通过。仅属模拟框架 |
| Android 16 模拟器 | Google APIs x86_64，3/3 通过。文件、视频、浏览器 A/B 候选可见，显式目标与两跳临时读取验证通过 |
| 原生 Shell | UID 2000，真实系统服务，结果见下表。仅使用测试目标和模拟 URI |
| 小米 HyperOS 真机 | 尚未验证 |
| OPPO ColorOS 真机 | 尚未验证 |
| 仅源码分析 | DPM 持久策略、厂商私有关联及定制跳转原因 |
| 当前方案无法实现 | 永久阻止清除、截取任意显式或应用内打开、无服务时自动写系统首选 |
| 尚未验证 | Shizuku 授权和 UserService 连接、开机自启、长期任务调度、省电模式及非主用户 |

| 测试类型 | 原状态 | 首次写后 | 清除或替换后 | 再写回读 |
|---|---|---|---|---|
| application/pdf | ResolverActivity | A | ResolverActivity | A |
| text/plain | ResolverActivity | A | ResolverActivity | A |
| video/mp4 | ResolverActivity | A | ResolverActivity | A |
| video/x-matroska | ResolverActivity | A | ResolverActivity | A |
| BROWSER | Chrome，测试改为 B | A | B | A |

A 为 io.fixture.first，B 为 io.fixture.second。测试在临时模拟器中通过 adb shell app_process 调用与产品相同的 Shell.applyChoice，真实清除后重新解析或读取角色。该基线由脚本触发每次调用，未经过 Shizuku 连接。仅浏览器角色通过，不代表所有网页入口都会打开该浏览器。

## Codex 本机回归补充

本机长构建过程中更新了测试接口，一轮出现旧版 Guard.checkAll 参数不符，固定代码后重新执行，app 与 fixture 的 assembleDebug、:app:assembleDebugAndroidTest 成功，JUnit 9 与 Robolectric 3 的 XML 均为零失败。旧 Gradle 进程先后出现 Out of space in CodeCache for adapters 和 Could not initialize class com.android.tools.lint.client.api.PrettyPaths。单独用新 JVM、512 MiB ReservedCodeCacheSize、--no-daemon --max-workers 2 运行 lintDebug 成功，报告 0 错误 16 警告，含非公开 API 反射、默认图标、依赖版本及 KTX 建议。GitHub 从干净签出执行成功，不需要把本机 JVM 参数写入项目。
