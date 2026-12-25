package io.defaultguard

import android.content.*
import android.content.pm.PackageManager
import android.os.*
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

// Adapted from Defaulty ShizukuManager (Apache 2.0). No automatic prompts or user-0 fallback.
interface ShellConnection {
    fun online(): Boolean
    fun granted(): Boolean
    fun connect(context: Context, block: (IGuard) -> Unit)
}

object Access : ShellConnection {
    override fun online() = runCatching { Shizuku.pingBinder() && !Shizuku.isPreV11() }.getOrDefault(false)
    override fun granted() = online() && runCatching {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED && Shizuku.getUid() == 2000
    }.getOrDefault(false)

    override fun connect(context: Context, block: (IGuard) -> Unit) {
        val ready = CountDownLatch(1)
        var service: IGuard? = null
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                service = IGuard.Stub.asInterface(binder)
                ready.countDown()
            }
            override fun onServiceDisconnected(name: ComponentName) { service = null }
        }
        val args = Shizuku.UserServiceArgs(ComponentName(context, Shell::class.java))
            .processNameSuffix("policy").daemon(false).version(1)
        Shizuku.bindUserService(args, connection)
        try {
            check(ready.await(12, TimeUnit.SECONDS)) { "Shell 连接超时" }
            block(checkNotNull(service))
        } finally {
            runCatching { Shizuku.unbindUserService(args, connection, true) }
        }
    }
}

// Runs only inside the Shizuku user service. No exported command endpoint.
class Shell : IGuard.Stub() {
    override fun destroy() = kotlin.system.exitProcess(0)
    private fun role(user: Int, set: String? = null): String {
        val operation = if (set == null) "get-role-holders" else "add-role-holder"
        val args = listOfNotNull("/system/bin/cmd", "role", operation, "--user",
            user.toString(), "android.app.role.BROWSER", set)
        val proc = ProcessBuilder(args).redirectErrorStream(true).start()
        if (!proc.waitFor(10, TimeUnit.SECONDS)) {
            proc.destroy()
            error("角色命令超时")
        }
        val output = proc.inputStream.bufferedReader().use { it.readText().trim() }
        check(proc.exitValue() == 0) { output.take(200) }
        return output
    }

    override fun applyChoice(mime: String, target: ComponentName, candidates: Array<ComponentName>,
                             match: Int, user: Int): String = runCatching {
        check(android.os.Process.myUid() == 2000 && user >= 0 && target in candidates)
        if (mime == "https") {
            if (role(user) == target.packageName) return@runCatching "UNCHANGED"
            role(user, target.packageName)
            check(role(user) == target.packageName) { "浏览器角色回读不一致" }
        } else {
            require(!mime.contains('*') && mime != Routing.generic)
            val filter = IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("content")
                addDataType(mime)
            }
            val pm = Class.forName("android.app.AppGlobals").getMethod("getPackageManager").invoke(null)
            Class.forName("android.content.pm.IPackageManager").getMethod("addPreferredActivity",
                IntentFilter::class.java, Integer.TYPE, candidates.javaClass, ComponentName::class.java,
                Integer.TYPE, java.lang.Boolean.TYPE)
                .invoke(pm, filter, match, candidates, target, user, true)
        }
        ""
    }.getOrElse { (it.cause ?: it).toString().take(220) }
}
