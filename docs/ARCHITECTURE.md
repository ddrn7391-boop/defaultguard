# 结构与数据流

* app 使用 Kotlin、Compose Material 3、AndroidViewModel。Dashboard 在 IO 线程刷新，返回应用只重新读取，确认规则后或主动检查时才触发恢复。设备信息通过 Rom 接口分离，当前 Xiaomi、Oppo、Standard 仅标识厂商和展示系统构建号。
* Rules 的 Catalog 保存 32 种要求格式、视频兜底、浏览器、图片及音乐。Routing 优先已知扩展名，再按唯一 MIME，最后匹配视频通配规则。文件名与类型冲突时优先名字，不嗅探字节。未知名、冲突或未绑定不会随便交给第一个候选。
* Store 以 SharedPreferences 持久化小型 JSON、状态、退避与约 16000 字符的本地滚动日志。当前最多 150 条，导入上限 128000 字节。无云同步。使用单进程存储以便分发入口和任务读取相同快照，Shell 服务不读偏好。重装、清数据无法保留。
* Router 在首次启用分发规则后注册，最后一条停用后回到禁用。仅接受带 grant 的 content VIEW，查询名称，重建明确组件和 ClipData，不沿用原 extras、写或持久授权。拒绝自身组件和三秒内相同 URI 的连续回跳。
* Guard 读取可见候选并核对具体 Activity，浏览器按包。CheckJob 六小时周期，系统可以延后。单次检查互斥，写入前重新检查规则与候选。失败按 1、2、4 小时最短间隔退避，第四次暂停。目标暂不可见时保留规则并跳过。权限检测不发起授权。
* Shell 通过 AIDL Shizuku UserService 执行受限首选写入或浏览器命令。普通首选只针对 content、DEFAULT、VIEW、具体 MIME。反射 IPC 在系统不允许时失败关闭，不尝试绕过限制。回读通过应用侧 PackageManager 完成。日志时间是观察时刻，来源未知。
* fixture 的 first 和 second 两种变体提供竞争处理器及临时文件发送端。JUnit、Robolectric、设备测试和一次性 CI Shell 探针分层，详见测试报告。

## 事件与时序

GuardApp 在进程存活时动态订阅系统包安装、移除和组件变化。Changes 也接收开机、应用自身更新事件。有启用规则才调度任务 37，至少延迟一分钟合并事件。任务 36 独立保留六小时周期，最后一条关闭后取消两者。被系统限制、进程不存在、广播未到达或用户强停时不保证及时性。浏览器在 Shell 中先检查角色，不一致才写入，命令成功后核对持有者和外部解析。
