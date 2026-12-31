# 结构与数据流

* app 使用 Kotlin、Compose Material 3、AndroidViewModel。Dashboard 在 IO 线程刷新，返回应用只重新读取，确认规则、授权、继续守护或主动检查时可触发恢复。设备信息通过 Rom 接口分离，当前 Xiaomi、Oppo、Standard 仅标识厂商和展示系统构建号。
* Rules 的 Catalog 保存 32 种要求格式、视频兜底、浏览器、图片及音乐。Routing 优先最长扩展名，再按唯一 MIME 及别名，最后匹配视频通配规则。文件名与类型冲突时优先名字，不嗅探字节。未知名、冲突或未绑定不会随便交给第一个候选。
* Store 以 SharedPreferences 持久化小型 JSON、状态、退避与约 16000 字符的本地滚动日志。当前最多 150 条，导入上限 128000 字节。无云同步。使用单进程存储以便分发入口和任务读取相同快照，Shell 服务不读偏好。重装、清数据无法保留。
* Router 在首次启用分发规则后注册，最后一条停用后回到禁用。仅接受带 grant 的 content VIEW，查询名称，重建明确组件和 ClipData，不沿用原 extras、写或持久授权。拒绝自身组件和三秒内相同 URI 的连续回跳。
* Guard 读取可见候选并核对具体 Activity，浏览器按包。CheckJob 使用所选周期，系统可以延后。单次检查互斥，写入前重新检查规则与候选。失败按 1、2、4 小时最短间隔退避，第四次暂停。目标暂不可见时保留规则并跳过。权限检测不发起授权。
* Shell 通过 AIDL Shizuku UserService 执行受限首选写入或浏览器命令。普通首选只针对 content、DEFAULT、VIEW、具体 MIME。反射 IPC 在系统不允许时失败关闭，不尝试绕过限制。回读通过应用侧 PackageManager 完成。日志时间是观察时刻，来源未知。
* fixture 的 first 和 second 两种变体提供竞争处理器及临时文件发送端。JUnit、Robolectric、设备测试和一次性 CI Shell 探针分层，详见测试报告。

## 事件与时序

GuardApp 在进程存活时动态监听包安装、移除、组件与首选变化。Android 16 的 BroadcastHelper.sendPreferredActivityChangedBroadcast 使用受保护的 ACTION_PREFERRED_ACTIVITY_CHANGED，厂商可能不发或延迟。Changes 还接收开机及自身更新。Shizuku 断开时记录离线，在已授权服务重新连接时请求复查。触发事件时合并为任务 37，至少延迟 30 秒。具体执行时间由系统决定。

任务 36 采用持久 JobScheduler，智能模式默认间隔 60 分钟。探针证实写入成功后，重新调度为 15 分钟，在两小时窗口结束后的检查恢复 60 分钟。省电、均衡、积极为固定周期。关闭所有规则或暂停时取消两个任务。Mutex 串行化检查，按 jobId 保存各自可取消的协程。暂停标记在取规则及提交 IPC 前复核，已发出的单次写入可能完成。

Store 只保留最近一次不同配置的旧规则 JSON，未写入导出文件。恢复与导入共用预览、校验、保存和重新调度流程。分发器仅对已交给自己的请求处理别名，具有相同规范类型且名称不确定的多条规则拒绝猜测。浏览器在 Shell 内核对角色后决定是否重写。
