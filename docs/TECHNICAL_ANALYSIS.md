# Android 16 可行性与决策

## 上游审计

三个公开仓库均通过 GitHub 查询及浅克隆，读取 README、许可和以下实现。Issues 是现场线索，不能替代复现。

* [Defaulty 5a09dce](https://github.com/tanvirr007/defaulty-app/tree/5a09dce) Apache-2.0。domain/model/MediaHandlerType 用 video/*、PDF 等粗粒度 VIEW，data/system/ShizukuManager 使用 newProcess、cmd role 和清除包首选项。清除会连带其他关联，角色命令不提供文件写入。Issues 搜索未返回问题。选择独立工程，移植授权判断、角色命令构造及 Wrapper，避免引入 Root、链接管理和固定 user 0 等假设。
* [Fxxk-MiBrowser 2f61acc](https://github.com/DuhMatt/Fxxk-MiBrowser/tree/2f61acc) MIT。MainHook、IntentInterceptor 在调用进程截取启动，检查小米包或组件再重建 Web 请求。Issues 有 HyperOS 4 小爱识屏跳转异常报告。解释了角色没变仍走预装浏览器的可能原因。免框架版本无法截取此路径。
* [LinkSheet 4005ded](https://github.com/LinkSheet/LinkSheet/tree/4005ded) LinkSheet Public License 1.0，字符串另有 GPLv3 文件。BottomSheetActivity 把新旧 Intent 转安全输入交 ViewModel.resolveAsync，区分 LaunchIntent 与跨资料路径。Issues 有返回循环与目标拒收报告。只参考设计，重建最小请求并限制回跳。

## 权限对照

依据 [Android 16 r1 frameworks/base](https://android.googlesource.com/platform/frameworks/base/+/android-16.0.0_r1/)，以下是源代码推断。

途径 | 文件和视频 | 浏览器 | 重启及代价
---|---|---|---
普通应用 | 查询可见候选和模拟解析，接管已交给自己的 VIEW | 探测普通网页，RoleManager 请求自身角色需系统同意 | 本地配置保留，无强制写权限
一次 ADB | WRITE_SECURE_SETTINGS 不满足首选权限，pm 有 clear-package-preferred-activities，无对应通用 MIME set 子命令 | shell 可尝试 cmd role，单次修改没有后续守护 | 即便设置授权保留也无帮助
Shizuku Shell | 实验性 addPreferredActivity，普通首选仍可能失效 | cmd role add-role-holder | 需要服务在线和授权，非 Root 通常重启后重新启动服务
DPM | addPersistentPreferredActivity 可按过滤器分配，优先于普通首选 | 过滤器不能证明角色变化 | 限管控范围，个人机通常不具备配置条件。未执行、未集成
Root | 不采用 | 不采用 | 不要求

core/res/AndroidManifest.xml 将 SET_PREFERRED_APPLICATIONS 定为 signature|installer|verifier。packages/Shell/AndroidManifest.xml 请求它和 MANAGE_ROLE_HOLDERS，声明不保证 ROM 实授。services/core/java/com/android/server/pm/PreferredActivityHelper.java 校验身份，replace 拒绝 type。core/java/android/content/pm/IPackageManager.aidl 的 add 带 removeExisting，只替换相同过滤器。ComputerEngine.findPreferredActivityBody 先查 persistent，再比较 match 与 sameSet，候选变化可能导致失效。DevicePolicyManagerService.addPersistentPreferredActivity 要求 profile owner、设备所有者等或特权策略调用者。重置普通偏好和清除管理策略是两种操作。不可据此承诺抵抗厂商重置。

## 诊断路径

A 记录同一探针变化并在授权后重写回读。B 显式包绕开解析，需调用方改用隐式打开。C 新装或更新后刷新候选集再写。D IntentFilter.matchData 按 scheme、type 等匹配，content 路径不一定含后缀，通配类型可能带来歧义。E 内置播放需先选外部打开。F 文件管理器私有规则需在该管理器清除或改选分发器。B/E/F 均无法靠重写首选解决。

系统与第三方文件管理器、下载列表、下载管理器、微信、QQ、相册和外置盘逐一对照同一文件的系统解析和实际目标。SAF 的 OPEN_DOCUMENT/GET_CONTENT 是选择数据，只有后续 VIEW 属于本项目。file URI 受 FileUriExposedException 和存储隔离限制，不转发。缺失 MIME 或通用类型可能根本到不了本应用。仅查询 DISPLAY_NAME，不读取内容。包可见性及厂商解析器可能使探针结果与真实请求不同。没有可靠覆盖所有入口的公开变化回调，普通首选变化广播不等于可持续接收的角色、厂商私有关联事件。使用前台刷新、持久 JobScheduler 和重试上限。Doze、强停和厂商后台限制会推迟执行。

参考 [RoleManager](https://developer.android.com/reference/android/app/role/RoleManager)、[DPM](https://developer.android.com/reference/android/app/admin/DevicePolicyManager)、[包可见性](https://developer.android.com/training/package-visibility)、[Shizuku](https://github.com/RikkaApps/Shizuku-API)。

## 角色命令与候选查询

[RoleShellCommand.java](https://android.googlesource.com/platform/packages/modules/Permission/+/android-16.0.0_r1/service/java/com/android/role/RoleShellCommand.java) 的 get-role-holders 调用 getRoleHoldersAsUser，add-role-holder 等待回调。角色一致而解析不同意味着继续写角色没有依据。Shell 仅在不一致时添加，然后分别检查角色和网页解析。未授权时界面展示解析。普通查询在 Android 16 模拟器上曾只得到 Chrome，故只在 HTTPS 候选枚举加 MATCH_ALL，保持默认探针不变。
