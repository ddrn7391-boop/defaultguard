# Windows 本地编译

1. 安装 Git、支持 AGP 8.11.1 的 Android Studio（Narwhal 2025.1.1 或更新兼容版）及 JDK 21。SDK Manager 安装 Android 16 Platform 36、Build Tools 35.0.0、Platform Tools。接受所需 SDK 许可。
2. 在 PowerShell 中执行

```powershell
git clone --branch feature/v0.2-recovery https://github.com/ddrn7391-boop/defaultguard.git
Set-Location defaultguard
```

3. Studio 选择 Open，打开含 settings.gradle.kts 的根目录。Settings → Build Tools → Gradle 中选 JDK 21 和 Wrapper。首次同步需要联网下载依赖。命令行使用同一 JAVA_HOME，SDK 路径由 Studio 的 local.properties 或 ANDROID_HOME 提供。
4. 选择 app 模块 debug，Build 菜单生成 APK。也可以执行

```powershell
.\gradlew.bat --version
.\gradlew.bat :app:assembleDebug
.\gradlew.bat testDebugUnitTest lintDebug :app:assembleDebugAndroidTest
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

输出在 app/build/outputs/apk/debug/app-debug.apk。需要同一签名才能覆盖升级并保留数据。遇到签名不匹配先导出规则，切勿直接清除数据。

## 可选设备测试

在 Device Manager 创建 API 36 Google APIs x86_64 AVD，启用 Windows 虚拟化。确保 adb devices 只有该模拟器，以下测试会安装竞争处理器并运行测试程序，只用空白测试环境。

```powershell
.\gradlew.bat :fixture:assembleDebug
adb install -r fixture\build\outputs\apk\first\debug\fixture-first-debug.apk
adb install -r fixture\build\outputs\apk\second\debug\fixture-second-debug.apk
.\gradlew.bat :app:connectedDebugAndroidTest
```

Linux 同等步骤见 scripts/device.sh。Shell 探针仅供一次性 CI 模拟器，禁止在个人手机运行。测试 XML 在 app/build/test-results，Lint 在 app/build/reports。
